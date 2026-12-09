// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagContext;
import com.twopiexpressions.diaglog.DiagContextChange;
import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.DiagScope;
import com.twopiexpressions.diaglog.DiagValue;
import java.io.IOException;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Exercises compact output through runtime delivery and original-file inspection.
 */
final class TextDiagSinkTest {
    /**
     * Original time with finer precision than the displayed columns.
     */
    private static final Instant ORIGINAL_TIME = Instant.parse("2026-12-02T03:34:07.225123456Z");

    /**
     * Runtime identifier with characters that exercise header quoting.
     */
    private static final String RUN = "farm | run 12";

    /**
     * Category shared by the base logger and its derived handles.
     */
    private static final String LOGGER = "example.Store$Reader";

    /**
     * Event payload exercising delimiter, escape and line framing.
     */
    private static final String MESSAGE = "read | failed\nnext line \\n \"related\"\u2028unchanged";

    /**
     * Creates the test fixture.
     */
    TextDiagSinkTest() {
    }

    @Test
    void namedOptionsComposeIndependentlyAndCanBeReplaced() {
        final DiagTextLayout defaults = DiagTextLayout.defaults();
        final DiagTextLayout withPipes = defaults.withSeparator(DiagTextLayout.Separator.PIPE);
        final DiagTextLayout withQuotes = withPipes.withQuoting(DiagTextLayout.Quoting.ALWAYS);
        final DiagTextLayout contextFirst = withQuotes.withPayloadOrder(DiagTextLayout.PayloadOrder.CONTEXT_FIRST);
        assertEquals(
            defaults.withPayloadOrder(DiagTextLayout.PayloadOrder.CONTEXT_FIRST)
            .withQuoting(DiagTextLayout.Quoting.ALWAYS).withSeparator(DiagTextLayout.Separator.PIPE),

            contextFirst,
            "changing separate options in a different order produces the same layout"
        );
        assertEquals(
            defaults,

            contextFirst.withSeparator(DiagTextLayout.Separator.SPACE)
            .withQuoting(DiagTextLayout.Quoting.AUTOMATIC).withPayloadOrder(DiagTextLayout.PayloadOrder.MESSAGE_FIRST),

            "changing an option replaces its earlier choice"
        );
        assertEquals(
            "# diaglog-text/2 message-first space bare \"run\"", defaults.header("run"), "keep the default wire tokens"
        );
        assertEquals(
            "# diaglog-text/2 context-first pipe quoted \"run\"",
            contextFirst.header("run"),
            "keep the alternate wire tokens"
        );
    }

    @Test
    void writesBothOrdersWithIndependentSeparatorsAndQuoting(@TempDir final Path directory) throws IOException {
        final List<DiagRecord> delivered = new ArrayList<>();
        final DiagLogger logger = DiagLogManager.create(
            DiagLoggingConfiguration.builder().captureCallSite(true).build(),
            delivered::add,
            Clock.fixed(ORIGINAL_TIME, ZoneOffset.UTC)
        ).logger(LOGGER);

        logger.with("http.status", 500).with("decimal", new BigDecimal("1.0000000000000000001"))
        .with("absent", DiagValue.nullValue(), "literal", "null").info(MESSAGE);

        logger.info("ready");
        final DiagRecord first = delivered.getFirst();
        final DiagRecord second = delivered.getLast();
        assertSame(first.categoryToken(), second.categoryToken(), "contextual handles share the prepared category");
        assertSame(first.categoryToken().render(false), second.categoryToken().render(false), "share quoted text");
        assertSame(LOGGER, first.categoryToken().render(true), "reuse the original category as the safe bare text");

        final String bare = DiagTextLayout.defaults().format(first);
        final DiagTextLayout explicit = (
            DiagTextLayout.defaults()
            .withPayloadOrder(DiagTextLayout.PayloadOrder.CONTEXT_FIRST)
            .withSeparator(DiagTextLayout.Separator.PIPE)
            .withQuoting(DiagTextLayout.Quoting.ALWAYS)
        );
        final String piped = explicit.format(first);
        assertTrue(
            bare.startsWith("2026-12-02T03:34:07.225Z INFO #1 - " + LOGGER + ' '),
            "fixed columns use millisecond occurrence time and a single severity"
        );
        assertTrue(
            bare.indexOf("read | failed") < bare.indexOf("\"set\""), "compact places the message before typed context"
        );
        assertTrue(
            piped.contains(" | \"" + LOGGER + "\" | \""), "pipe and quoted options apply to the category and call site"
        );
        assertTrue(
            piped.indexOf("\"set\"") < piped.indexOf("read | failed"),
            "context-first places typed context before the message"
        );
        assertTrue(
            DiagTextLayout.defaults().withSeparator(DiagTextLayout.Separator.PIPE).format(second).endsWith(
                " | ready"
            ),
            "pipe mode preserves safe bare text"
        );
        assertTrue(
            DiagTextLayout.defaults().withQuoting(DiagTextLayout.Quoting.ALWAYS).format(second).endsWith(" \"ready\""),
            "the quoting option applies regardless of the separator"
        );

        final Path file = directory.resolve("run.diaglog");
        write(file, explicit, delivered);
        final List<DiagEvent> events = ordered(file);
        final DiagEvent event = events.getFirst();
        assertEquals(MESSAGE, event.getMessage(), "message escaping round trips");
        assertEquals(RUN, event.getRuntimeId(), "the version header preserves run identity");
        assertEquals(2, event.getSourceLine(), "use the original physical event line");
        assertEquals(LOGGER, event.getCategory(), "Java logger name survives quoted delivery");
        final StackTraceElement originalSite = first.callSite();
        assertNotNull(originalSite, "the test runtime captures a site before writing");
        assertEquals(originalSite.toString(), event.getCallSite(), "the reader preserves the captured call site");
        assertEquals(
            DiagValue.Kind.NUMBER,
            event.getContextAdditions().get("http.status").getKind(),
            "retain the numeric diagnostic value"
        );
        assertEquals(
            DiagValue.Kind.NULL, event.getContextAdditions().get("absent").getKind(), "retain an explicit JSON null"
        );
        assertEquals(
            DiagValue.Kind.TEXT, event.getContextAdditions().get("literal").getKind(), "retain the literal null string"
        );
        assertEquals(
            "1.0000000000000000001",
            event.getContextAdditions().get("decimal").toLogString(),
            "decode decimal attributes without rounding"
        );
    }

    @Test
    void retainsScopesAndFailuresAcrossRotations(@TempDir final Path directory) throws IOException {
        final List<DiagRecord> delivered = new ArrayList<>();
        final DiagLogger logger = (
            DiagLogManager.create(DiagLoggingConfiguration.defaults(), delivered::add)
            .logger("instance | with spaces")
        );
        final IllegalStateException failure = new IllegalStateException(
            "first\n2026-12-02T03:34:07.225Z fake record\u0085last", new IOException("source")
        );
        failure.addSuppressed(new IllegalArgumentException("suppressed | failure"));
        try (DiagScope outer = logger.with("outer", "known", "hide", "present").openScope("parent scope")) {
            final DiagContextChange change = DiagContextChange.of(
                DiagContext.copyOf(Map.of("retry", false)), Set.of("hide")
            );
            try (DiagScope inner = outer.openScope("inner", change)) {
                logger.error(failure, MESSAGE);
                assertTrue(inner.sequence() > outer.sequence(), "the inner scope has its own opening sequence");
            }
        }
        final Path rotated = directory.resolve("old.diaglog");
        final Path current = directory.resolve("current.diaglog");
        write(rotated, DiagTextLayout.defaults(), delivered.subList(0, 1));
        write(
            current,
            DiagTextLayout.defaults().withSeparator(DiagTextLayout.Separator.PIPE),
            delivered.subList(1, delivered.size())
        );
        final List<DiagEvent> restored = ordered(current, rotated);
        assertEquals(delivered.size(), restored.size(), "each emitted record occupies exactly one physical line");
        final DiagEvent event = (
            restored.stream().filter(row -> row.getKind() == DiagRecordKind.MESSAGE)
            .findFirst().orElseThrow()
        );
        assertEquals(MESSAGE, event.getMessage(), "multiline messages and pipes round trip");
        assertEquals(
            "instance | with spaces", event.getCategory(), "categories containing pipes and spaces round trip"
        );
        final DiagFailure decoded = event.getFailure();
        assertNotNull(decoded, "an ordinary error entry can carry a structured failure");
        assertEquals(
            failure.getMessage(), decoded.getMessage(), "a header-shaped exception message stays in its record"
        );
        final DiagFailure cause = decoded.getCause();
        assertNotNull(cause, "the cause remains available independently");
        assertEquals("source", cause.getMessage(), "retain the cause message");
        assertEquals(
            "suppressed | failure", decoded.getSuppressed().getFirst().getMessage(), "retain suppressed exceptions"
        );

        final DiagContextReplay replay = new DiagContextReplay();
        Map<String, DiagValue> effective = Map.of();
        for (final DiagEvent row : restored) {
            final Map<String, DiagValue> context = replay.apply(row);
            if (row.equals(event)) {
                effective = context;
            }
        }
        assertEquals("known", effective.get("outer").toLogString(), "recover outer attributes across the rotation");
        assertEquals("false", effective.get("retry").toLogString(), "recover the inner Boolean attribute");
        assertEquals(
            List.of("outer", "retry"),
            List.copyOf(effective.keySet()),
            "inherited keys come first and the removed key stays absent"
        );
        assertTrue(
            DiagQuery.all().select(restored, "inner", null, null).contains(event),
            "named-scope selection includes matching entries"
        );
    }

    @Test
    void completeInspectionUsesSequenceAcrossClockRollbackAndSeparatesRuns(@TempDir final Path directory)
    throws IOException {
        final String later = "2026-12-02T03:34:07.225Z INFO #1 OPEN - example.Logger - \"scope opened: work\"\n";
        final String earlier = "2026-12-01T03:34:07.225Z INFO #2 #1 example.Logger - done\n";
        final Path rotated = Files.writeString(directory.resolve("rotation"), legacyHeader(RUN) + later);
        final Path current = Files.writeString(directory.resolve("current"), header() + earlier);
        final Path prior = Files.writeString(
            directory.resolve("prior"),

            legacyHeader("farm | run 11")
            + "2026-12-01T03:33:07.225Z INFO #1 ENTRY - example.Logger - ready\n"
        );
        final List<DiagEvent> events = ordered(current, rotated, prior);
        assertEquals(
            List.of("ready", "scope opened: work", "done"),
            events.stream().map(DiagEvent::getMessage).toList(),
            "restored order links the opening before its entry"
        );
        assertEquals(
            List.of(1L, 1L, 2L),
            events.stream().map(DiagEvent::getSequence).toList(),
            "the restarted run has its own sequence space"
        );
        assertTrue(
            events.get(1).getTimestamp().isAfter(events.get(2).getTimestamp()),
            "a reversed wall clock must not reverse one run"
        );
        final Path joined = Files.writeString(
            directory.resolve("joined"), Files.readString(current) + Files.readString(prior) + Files.readString(rotated)
        );
        final List<DiagEvent> joinedEvents = ordered(joined);
        assertEquals(
            events.stream().map(DiagEvent::getMessage).toList(),
            joinedEvents.stream().map(DiagEvent::getMessage).toList(),
            "concatenated segments restore the same run and sequence relationships"
        );
    }

    @Test
    void readsQuotedReservedAndEmptyValuesAndReportsMalformedPhysicalLines(@TempDir final Path directory)
    throws IOException {
        final StringWriter writer = new StringWriter();
        try (TextDiagSink sink = new TextDiagSink(writer, RUN, DiagTextLayout.defaults(), /* closeWriter= */ false)) {
            final DiagLogger logger = DiagLogManager.create(DiagLoggingConfiguration.defaults(), sink).logger("-");
            logger.info("-");
            logger.info("");
        }
        final Path valid = Files.writeString(directory.resolve("valid"), writer.toString());
        final List<DiagEvent> events = ordered(valid);
        assertEquals("-", events.getFirst().getCategory(), "the reserved hyphen may be a quoted category");
        assertEquals("-", events.getFirst().getMessage(), "the reserved hyphen may be a quoted message");
        assertEquals("", events.getLast().getMessage(), "an empty message remains distinguishable");
        assertEquals(3, Files.readAllLines(valid).size(), "the file contains one header and two events");

        final Path malformed = Files.writeString(
            directory.resolve("malformed"), header() + "2026-12-02T03:34:07.225Z INFO #1 - logger - \"broken\n"
        );
        final IOException rejected = assertThrows(
            IOException.class, () -> ordered(malformed), "an unterminated quoted column fails the read"
        );
        assertTrue(rejected.getMessage().endsWith("malformed:2"), "report the physical source coordinate");
    }

    private static String legacyHeader(final String runtime) {
        return "# diaglog-text/1 message-first space bare \"" + runtime + "\"\n";
    }

    @Test
    void writesStandaloneContextAndFailureAsStructuralTypes(@TempDir final Path directory) throws IOException {
        final List<DiagRecord> delivered = new ArrayList<>();
        final DiagLogger logger = (
            DiagLogManager.create(DiagLoggingConfiguration.defaults(), delivered::add)
            .logger(LOGGER)
        );
        try (DiagScope scope = logger.openScope("operation")) {
            scope.changeContext(DiagContextChange.adding(DiagContext.of("phase", "validated")));
            scope.flush();
            scope.failure(new IOException("test failure"));
        }
        final Path file = directory.resolve("structural.diaglog");
        write(file, DiagTextLayout.defaults(), delivered);
        final List<String> lines = Files.readAllLines(file);
        assertTrue(lines.get(1).contains(" OPEN #"), "a scope opening uses its structural token");
        assertTrue(lines.get(2).contains(" CONTEXT #"), "explicit context mutation has its own structural record");
        assertTrue(lines.get(3).contains(" FAIL #"), "a failure uses its structural token");
        final List<DiagEvent> events = ordered(file);
        assertEquals("TRACE", events.get(1).getLevel().name(), "inspection recovers the context delivery level");
        assertEquals(
            "validated",
            events.get(1).getContextAdditions().get("phase").toLogString(),
            "the standalone record retains the delta"
        );
        assertEquals("ERROR", events.get(2).getLevel().name(), "inspection recovers the failure delivery level");
        assertEquals(
            DiagRecordKind.AUTOMATIC_ACTIVATION,
            events.getLast().getKind(),
            "compact text preserves the automatic transition"
        );
        final DiagContextReplay replay = new DiagContextReplay();
        events.subList(0, 2).forEach(replay::apply);
        assertEquals(
            "validated",
            replay.apply(events.get(2)).get("phase").toLogString(),
            "later events inherit recorded scope changes"
        );
    }

    private static String header() {
        return DiagTextLayout.defaults().header(RUN) + '\n';
    }

    private static List<DiagEvent> ordered(final Path... paths) throws IOException {
        return DiagInputs.readOrdered(List.of(paths), ZoneOffset.UTC, Duration.ZERO, 1024 * 1024);
    }

    private static void write(
        final Path path, final DiagTextLayout layout, final List<DiagRecord> records
    ) throws IOException {
        try (
            TextDiagSink sink = new TextDiagSink(Files.newBufferedWriter(path), RUN, layout, /* closeWriter= */ true)
        ) {
            records.forEach(sink::write);
        }
    }
}
