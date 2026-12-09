// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static com.twopiexpressions.diaglog.inspection.InspectionFixture.message;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagRecordKind;
import java.io.IOException;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Exercises immutable normalized events across codecs and inspection formats.
 */
final class EventFormatTest {
    /**
     * Diagnostic recording identity.
     */
    private static final String RUNTIME = "codec-test";

    /**
     * Creates the fixture for JUnit.
     */
    EventFormatTest() {
    }

    @ParameterizedTest
    @ValueSource(strings = { "null", "{", "[]" })
    void rejectsInputWithoutOneCompleteEvent(final String input) {
        assertThrows(IOException.class, () -> DiagEventCodec.readJsonLine(input), "each line must contain one event");
    }

    @ParameterizedTest
    @CsvSource({
        "formatVersion,9,unsupported DiagLog event format",
        "sourceLine,-1,outside their valid ranges",
        "sequence,0,outside their valid ranges",
        "emissionSequence,0,outside their valid ranges",
        "threadId,-1,outside their valid ranges",
        "threadId,0,outside their valid ranges",
        "outerScopeSequence,-1,outerScopeSequence must not be negative",
        "runtimeId,'\"  \"',runtimeId must not be blank",
    })
    void rejectsInvalidWireCoordinates(final String field, final String value, final String diagnostic) {
        final String valid = DiagEventCodec.writeJsonLine(message(1, "wire"));
        final Pattern property = Pattern.compile("\"" + field + "\":(?:-?[0-9]+|\"[^\"]*\")");
        final String malformed = property.matcher(valid).replaceFirst(Matcher.quoteReplacement(
            "\"" + field + "\":" + value
        ));
        final IOException failure = assertThrows(IOException.class, () -> DiagEventCodec.readJsonLine(malformed));
        assertTrue(failure.getMessage().contains(diagnostic), "the codec must report the failed contract");
    }

    @ParameterizedTest
    @EnumSource(DiagRenderer.Format.class)
    void rendersEveryFormatWithTheRecordedFailure(final DiagRenderer.Format format) {
        final String rendered = DiagRenderer.render(List.of(failureEvent()), format, /* fullContext= */ false);
        assertTrue(rendered.endsWith("\n"), "nonempty documents end in a newline");
        assertTrue(rendered.contains("root detail"), "the root failure's message should survive");
        assertTrue(rendered.contains("nested.Code.run(Code.java:5)"), "the captured frame should survive");
        assertTrue(rendered.contains("NestedFailure"), "the causal chain should survive");
        assertTrue(rendered.contains("SuppressedFailure"), "suppressed failures should survive");
        assertTrue(rendered.contains("diaglog.OmittedFailure"), "truncated branches should remain visible");
        if (format == DiagRenderer.Format.MARKDOWN) {
            assertTrue(rendered.contains("Caused by"), "Markdown distinguishes the causal branch");
            assertTrue(rendered.contains("Suppressed"), "Markdown should label suppressed branches");
            assertFalse(rendered.contains("<important>"), "human-facing failure text should escape angle brackets");
        }
    }

    @ParameterizedTest
    @EnumSource(value = DiagRenderer.Format.class, names = { "JSON_LINES", "JSON" })
    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops") // Each link must be a distinct immutable failure.
    void reportsWhenJsonCannotEncodeAnOverdeepFailure(final DiagRenderer.Format format) {
        DiagFailure cause = new DiagFailure("TerminalFailure", null, List.of(), null, List.of());
        // A reconstructed failure supplied directly to the codec can be deeper than the runtime capture limit.
        for (int depth = 0; depth < 1100; depth++) {
            cause = new DiagFailure("IntermediateFailure", null, List.of(), cause, List.of());
        }
        final DiagEvent event = richEvent(Map.of(), List.of(), cause);
        final IllegalArgumentException failure = assertThrows(
            IllegalArgumentException.class,
            () -> DiagRenderer.render(List.of(event), format, /* fullContext= */ false),
            "the serializer must reject an unsupported document"
        );
        assertTrue(failure.getMessage().contains("represented"), "the codec should explain its failed operation");
        assertNotNull(failure.getCause(), "the serialization failure should remain attached");
    }

    @Test
    void reportsBlankFailureTypeAtTheWireBoundary() {
        final String encoded = DiagEventCodec.writeJsonLine(failureEvent());
        final IOException failure = assertThrows(
            IOException.class, () -> DiagEventCodec.readJsonLine(encoded.replace("NestedFailure", " "))
        );
        assertTrue(failure.getMessage().contains("type must not be blank"), "nested failure types must be explicit");
    }

    @Test
    void nativeIngestionPreservesWideNumericValues() throws IOException {
        final BigInteger integer = new BigInteger("123456789012345678901234567890");
        final BigDecimal decimal = new BigDecimal("123456789.123456789123456789");
        final DiagEvent event = richEvent(Map.of("integer", integer, "decimal", decimal), List.of(), null);
        final DiagEvent decoded = DiagEventCodec.readJsonLine(DiagEventCodec.writeJsonLine(event));
        assertEquals(integer, decoded.getContextAdditions().get("integer").toNativeValue(), "wide integral value");
        assertEquals(decimal, decoded.getContextAdditions().get("decimal").toNativeValue(), "exact decimal value");
    }

    @Test
    void acceptsAndBudgetsNestedValuesAndFailureTrees() {
        final DiagEvent plain = richEvent(Map.of(), List.of(), null);
        final DiagEvent rich = richEvent(
            Map.of(
                "container",
                    List.of(Map.of(
                        "label",   "payload",
                        "count",   new BigInteger("100000000000000000000"),
                        "price",   new BigDecimal("0.100000001"),
                        "enabled", true
                    ))
            ),
            List.of("no longer present"),
            failureEvent().getFailure()
        );
        final long richSize = DiagEventSize.estimate(rich);
        assertTrue(richSize > DiagEventSize.estimate(plain), "nested additions, removals and failures cost space");
        final long fit = richSize + 128L + DiagEventSize.textBytes(RUNTIME);
        final List<DiagEvent> delivered = new ArrayList<>();
        final DiagReorderer constrained = new DiagReorderer(Duration.ZERO, fit - 1, delivered::add);
        assertThrows(DiagInspectionException.class, () -> constrained.accept(rich), "complete retained size applies");
        assertTrue(delivered.isEmpty(), "an over-budget row must not reach the destination");
        assertEquals(List.of(rich), DiagReorderer.reorder(List.of(rich), Duration.ZERO, fit), "exact fit");
    }

    @Test
    void normalizesRealRecordsAndPreservesFailuresInTheNativeSink() throws IOException {
        final List<DiagEvent> normalized = new ArrayList<>();
        final StringWriter destination = new StringWriter();
        final IllegalArgumentException rejected = new IllegalArgumentException("denied");
        try (JsonLinesDiagSink sink = new JsonLinesDiagSink(destination, RUNTIME, /* closeWriter= */ false)) {
            final DiagLogger log = DiagLogManager.create(
                DiagLoggingConfiguration.defaults(),
                record -> {
                    normalized.add(DiagEvent.from(record, RUNTIME, normalized.size() + 1L));
                    sink.write(record);
                }
            ).logger(getClass());
            log.info("accepted");
            log.error(rejected, "refused");
        }
        final DiagEvent error = normalized.getLast();
        final DiagFailure failure = error.getFailure();
        assertNotNull(failure, "a direct normalization must capture the throwable");
        assertEquals("denied", failure.getMessage(), "failure detail survives the native projection");
        assertEquals(2, error.getEmissionSequence(), "the physical coordinate is supplied by the sink");
        assertEquals(
            normalized.stream().map(DiagEventCodec::writeJsonLine).toList(),
            destination.toString().lines().toList(),
            "single-record normalization and ordinary sink output carry the same evidence"
        );
    }

    /**
     * @return a native failure with a cause, a suppressed branch, and a captured frame
     */
    private static DiagEvent failureEvent() {
        final DiagFailure nested = new DiagFailure(
            "NestedFailure", null, List.of("nested.Code.run(Code.java:5)"), null, List.of()
        );
        final DiagFailure omitted = new DiagFailure(
            "diaglog.OmittedFailure", "truncated diagnostics", List.of(), null, List.of()
        );
        final DiagFailure suppressed = new DiagFailure("SuppressedFailure", "secondary", List.of(), omitted, List.of());
        final DiagFailure root = new DiagFailure(
            "RootFailure", "root detail <important>", List.of(), nested, List.of(suppressed)
        );
        return richEvent(Map.of(), List.of(), root);
    }

    /**
     * Builds a normalized event whose variable-sized contents are selected by the caller.
     *
     * @param additions captured context
     * @param removals removed context keys
     * @param failure optional immutable failure
     *
     * @return event with stable coordinates
     */
    private static DiagEvent richEvent(
        final Map<String, ?> additions, final List<String> removals, @Nullable final DiagFailure failure
    ) {
        return new DiagEvent(
            DiagEvent.CURRENT_FORMAT,
            "source.jsonl",
            1,
            RUNTIME,
            Instant.EPOCH,
            1,
            1,
            "example.Codec",
            DiagLevel.ERROR,
            DiagRecordKind.MESSAGE,
            1,
            "worker",
            0,
            0,
            0,
            additions,
            removals,
            null,
            "encoded",
            failure
        );
    }
}
