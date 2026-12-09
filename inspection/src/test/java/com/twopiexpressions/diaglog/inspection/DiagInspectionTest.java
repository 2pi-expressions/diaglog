// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagLevelCriteria;
import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.DiagValue;
import java.io.IOException;
import java.io.StringWriter;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Exercises ordering, strict JSON round trips, context replay, and typed queries together.
 */
final class DiagInspectionTest {
    /**
     * Creates one test instance for JUnit.
     */
    DiagInspectionTest() {
        // JUnit owns the package-visible lifecycle.
    }

    /**
     * Restores deferred events in runtime order and lets the first scope inherit the request context.
     *
     * @throws IOException when JSON decoding unexpectedly fails
     */
    @Test
    void restoresOrderAndQueriesEffectiveContext() throws IOException {
        final DiagEvent request = event(
            1, 1, 0, 1, 1, 0, DiagRecordKind.SCOPE_OPENED, Map.of("request", "r1"), "open"
        );
        final DiagEvent message = event(
            3, 2, 2, 1, 2, 1, DiagRecordKind.MESSAGE, Map.of(), "failed to classify sheep"
        );
        final DiagEvent scope = event(
            2, 3, 1, 1, 2, 1, DiagRecordKind.SCOPE_OPENED, Map.of("entity", "Dolly"), "classify"
        );

        final List<DiagEvent> ordered = DiagReorderer.reorder(
            List.of(request, message, scope), Duration.ofMinutes(5), 1_000_000
        );
        assertEquals(
            List.of(1L, 2L, 3L),
            ordered.stream().map(DiagEvent::getSequence).toList(),
            "deferred physical delivery should restore original runtime sequence"
        );

        final String encoded = DiagEventCodec.writeJsonLine(message);
        assertEquals(
            message.getSequence(),
            DiagEventCodec.readJsonLine(encoded).getSequence(),
            "native JSON Lines should preserve original sequence"
        );

        final DiagQuery query = new DiagQuery(
            null,
            null,
            DiagLevelCriteria.ERROR,
            null,
            Pattern.compile("sheep"),
            Map.of(
                "entity", "Dolly", "request", "r1"
            )
        );
        assertEquals(List.of(message), query.select(ordered), "query should select the context-qualified message");
        assertTrue(
            DiagRenderer.render(ordered, DiagRenderer.Format.MARKDOWN, /* fullContext= */ true).contains("Dolly"),
            "Markdown should include reconstructed effective context"
        );
    }

    /**
     * Rejects an event whose destination has already passed the configured watermark.
     */
    @Test
    void rejectsTooLateEvent() {
        final List<DiagEvent> output = new ArrayList<>();
        final DiagReorderer reorderer = new DiagReorderer(Duration.ofSeconds(1), 1_000_000, output::add);
        reorderer.accept(event(1, 1, 10, 0, 0, 0, DiagRecordKind.MESSAGE, Map.of(), "newer"));
        reorderer.accept(event(2, 2, 12, 0, 0, 0, DiagRecordKind.MESSAGE, Map.of(), "newest"));
        assertThrows(
            DiagInspectionException.class,
            () -> reorderer.accept(event(3, 3, 8, 0, 0, 0, DiagRecordKind.MESSAGE, Map.of(), "late")),
            "event behind the delivered watermark should fail"
        );
    }

    /**
     * Rejects duplicate identities that were both buffered before the first one could be written.
     */
    @Test
    void rejectsDuplicateBufferedSequence() {
        final List<DiagEvent> output = new ArrayList<>();
        final DiagReorderer reorderer = new DiagReorderer(Duration.ofMinutes(5), 1_000_000, output::add);
        final DiagEvent first = event(1, 1, 0, 0, 0, 0, DiagRecordKind.MESSAGE, Map.of(), "original");
        reorderer.accept(first);
        reorderer.accept(event(1, 2, 0, 0, 0, 0, DiagRecordKind.MESSAGE, Map.of(), "duplicate"));
        final DiagInspectionException failure = assertThrows(
            DiagInspectionException.class, reorderer::finish, "two physical records may not share one original identity"
        );
        assertTrue(failure.getMessage().contains("sequence 1 was emitted"), "the duplicate's sequence is reported");
        assertEquals(List.of(first), output, "only the first occurrence may be written");
    }

    /**
     * Distinguishes an invalid bound from an input that exceeds a valid memory budget.
     */
    @Test
    void rejectsInsufficientReorderBudgetWithoutWritingTheEvent() {
        final List<DiagEvent> output = new ArrayList<>();
        assertThrows(
            IllegalArgumentException.class,
            () -> new DiagReorderer(Duration.ofSeconds(-1), 1024, output::add),
            "a lateness bound cannot be negative"
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> new DiagReorderer(Duration.ZERO, 0, output::add),
            "a memory budget must be positive"
        );
        final DiagReorderer reorderer = new DiagReorderer(Duration.ZERO, 1, output::add);
        final DiagEvent oversized = event(1, 1, 0, 0, 0, 0, DiagRecordKind.MESSAGE, Map.of(), "over budget");
        final DiagInspectionException failure = assertThrows(
            DiagInspectionException.class, () -> reorderer.accept(oversized), "a small valid budget can reject input"
        );
        assertTrue(failure.getMessage().contains("increase --memory-budget"), "the rejection identifies the remedy");
        reorderer.finish();
        assertEquals(List.of(), output, "a refused event must not appear even when the reorderer drains");
    }

    /**
     * Uses one-sided markers and prevents marker matches from crossing request lifetimes.
     */
    @Test
    void selectsOneSidedMarkersWithinTheirLifetime() {
        final String begin = "begin";
        final DiagEvent before = event(1, 1, 0, 0, 0, 0, DiagRecordKind.MESSAGE, Map.of(), "item earliest");
        final DiagEvent opening = event(2, 2, 1, 0, 0, 0, DiagRecordKind.MESSAGE, Map.of(), begin);
        final DiagEvent another = event(4, 3, 2, 4, 4, 0, DiagRecordKind.SCOPE_OPENED, Map.of(), "request start");
        final DiagEvent otherRequest = event(5, 4, 3, 4, 4, 0, DiagRecordKind.MESSAGE, Map.of(), "item other request");
        final DiagEvent inside = event(6, 5, 4, 0, 0, 0, DiagRecordKind.MESSAGE, Map.of(), "item between");
        final DiagEvent closing = event(7, 6, 5, 0, 0, 0, DiagRecordKind.MESSAGE, Map.of(), "end");
        final DiagEvent after = event(8, 7, 6, 0, 0, 0, DiagRecordKind.MESSAGE, Map.of(), "item latest");
        final List<DiagEvent> ordered = List.of(before, opening, another, otherRequest, inside, closing, after);
        final DiagQuery query = new DiagQuery(
            null, null, DiagLevelCriteria.ALL, null, Pattern.compile("^item "), Map.of()
        );
        assertEquals(
            List.of(inside, after),
            query.select(ordered, null, begin, null),
            "an earlier marker applies only to later events in the same request"
        );
        assertEquals(
            List.of(before, inside),
            query.select(ordered, null, null, "end"),
            "a later marker applies only to earlier events in the same request"
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> query.select(ordered, null, begin, begin),
            "one marker cannot be both boundaries"
        );
    }

    /**
     * Preserves native scalar and nested context shapes instead of double-encoding them as text.
     *
     * @throws IOException when JSON decoding unexpectedly fails
     */
    @Test
    void roundTripsStructuredContextAsNativeJson() throws IOException {
        final DiagEvent original = event(
            1,
            1,
            0,
            1,
            1,
            0,
            DiagRecordKind.MESSAGE,
            Map.of(
                "attempt",
                    3,
                "state",
                    Map.of(
                        "credential", "[redacted]",
                        "labels",     List.of("north", "priority")
                    )
            ),
            "structured"
        );

        final String encoded = DiagEventCodec.writeJsonLine(original);
        final DiagEvent decoded = DiagEventCodec.readJsonLine(encoded);

        assertTrue(encoded.contains("\"attempt\":3"), "number should remain a native JSON number");
        assertTrue(encoded.contains("\"labels\":[\"north\",\"priority\"]"), "array should remain native JSON");
        assertEquals(original.getContextAdditions(), decoded.getContextAdditions(), "typed context should round trip");
        assertEquals(
            DiagValue.number(3),
            decoded.getContextAdditions().get("attempt"),
            "typed numeric value should survive native decoding"
        );
    }

    /**
     * Creates one test event with explicit structural coordinates.
     *
     * @param sequence original sequence
     * @param emission physical emission sequence
     * @param second timestamp second
     * @param request request coordinate
     * @param scope owning scope coordinate
     * @param outer outer scope coordinate
     * @param kind event kind
     * @param additions context additions
     * @param message message text
     *
     * @return test event
     */
    private static DiagEvent event(
        final long sequence,
        final long emission,
        final long second,
        final long request,
        final long scope,
        final long outer,
        final DiagRecordKind kind,
        final Map<String, ?> additions,
        final String message
    ) {
        return new DiagEvent(
            DiagEvent.CURRENT_FORMAT,
            "test.jsonl",
            emission,
            "runtime-1",
            Instant.EPOCH.plusSeconds(second),
            sequence,
            emission,
            "test.category",
            sequence == 3 ? DiagLevel.ERROR : DiagLevel.TRACE,
            kind,
            11,
            "test-thread",
            request,
            scope,
            outer,
            additions,
            List.of(),
            null,
            message,
            null
        );
    }

    /**
     * Round trips an optional producer coordinate and displays it independently of its input-line provenance.
     *
     * @throws IOException when the recording cannot be parsed
     */
    @Test
    void retainsOptionalCallSiteAcrossJsonAndMarkdown() throws IOException {
        final StringWriter output = new StringWriter();
        try (JsonLinesDiagSink sink = new JsonLinesDiagSink(output, "with-call-site", /* closeWriter= */ false)) {
            final DiagLoggingConfiguration configuration = (
                DiagLoggingConfiguration.builder().captureCallSite(/* enabled= */ true).build()
            );
            DiagLogManager.create(configuration, sink).logger(getClass()).info("selected");
        }
        final DiagEvent event = DiagEventCodec.readJsonLine(output.toString()).atSource("recording.jsonl", 4);
        assertNotNull(event.getCallSite(), "JSON and provenance copies must preserve the source coordinate");
        assertEquals(4L, event.getSourceLine(), "input-line provenance remains independent of the caller");
        final String markdown = DiagRenderer.render(
            List.of(event), DiagRenderer.Format.MARKDOWN, /* fullContext= */ false
        );
        assertTrue(markdown.contains("Call site"), "the reader can see the optional coordinate");
    }
}
