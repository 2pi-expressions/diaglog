// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagEventCodec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Exercises inline layout syntax at the CLI boundary.
 */
final class InlineLayoutCommandTest {
    /**
     * Option carrying a typed inline declaration.
     */
    private static final String LAYOUT = "--input-layout";

    /**
     * Option naming the default separator.
     */
    private static final String SEPARATOR = "--input-separator";

    /**
     * Command used for these queries.
     */
    private static final String QUERY = "query";

    /**
     * Minimal single-line declaration used in the separator tests.
     */
    private static final String FIELDS = "delivery:java level message";

    /**
     * Creates the launcher fixture.
     */
    InlineLayoutCommandTest() {
    }

    @Test
    void readsNamedPipeWithoutSplittingJsonOrQuotedText(@TempDir final Path directory) throws IOException {
        final Path log = Files.writeString(directory.resolve("application.log.2"), """
            2026-12-05T18:00:04Z | 2026-12-05T18:00:02Z | WARN | {"set":{"job":{"paths":["a|b"]}}} | "retrying | read"
            """);
        for (final String separator : List.of("pipe", "bar")) {
            final CliTestSupport.Result rendered = CliTestSupport.run(
                QUERY,
                LAYOUT,
                "delivery:iso occurrence:iso level context:delta message:quoted",
                SEPARATOR,
                separator,
                log.toString()
            );
            assertEquals(0, rendered.status(), rendered.error());
            final DiagEvent event = DiagEventCodec.readJsonLine(rendered.output().stripTrailing());
            assertEquals("retrying | read", event.getMessage(), "preserve the pipe inside a JSON string");
            assertEquals(Instant.parse("2026-12-05T18:00:02Z"), event.getTimestamp(), "order by occurrence time");
            assertTrue(rendered.output().contains("a|b"), "preserve the pipe inside nested JSON context");
        }
    }

    @Test
    void groupsMultilineEventsWithLiteralMarkers(@TempDir final Path directory) throws IOException {
        final Path log = Files.writeString(
            directory.resolve("multiline.log"),
            """
            2026-12-05T18:00:04Z [worker 1] : WARN
            {"set":{"job":"import"}} | "retrying"
            2026-12-05T18:00:05Z [worker 2] : INFO
            - | "ready"
            """.replace("\n", "\r\n")
        );
        final String declaration = "delivery:iso [thread] : level EOL context:delta | message:quoted";
        final CliTestSupport.Result rendered = CliTestSupport.run(
            QUERY, "--stream", LAYOUT, declaration, log.toString()
        );
        assertEquals(0, rendered.status(), rendered.error());
        final List<String> rows = rendered.output().lines().toList();
        assertEquals(2, rows.size(), "two physical lines contribute to each event");
        final DiagEvent retry = DiagEventCodec.readJsonLine(rows.getFirst());
        final DiagEvent ready = DiagEventCodec.readJsonLine(rows.getLast());
        assertEquals(1, retry.getSourceLine(), "use the first line of the multiline record");
        assertEquals(3, ready.getSourceLine(), "CRLF advances the physical position once");
        assertEquals("worker 1", retry.getThreadName(), "the brackets and colon are literal markers");
        assertEquals("import", retry.getContextAdditions().get("job").toLogString(), "read context after EOL");
        assertEquals("ready", ready.getMessage(), "the second event stays separate");
    }

    @Test
    void readsWhitespaceModesAndAnEmbeddedJavaDateSpace(@TempDir final Path directory) throws IOException {
        final Path log = directory.resolve("clock.log");
        final List<String> names = List.of("space", "tab", "whitespace");
        final List<String> separators = List.of("   ", "\t", " \t\u00a0 ");
        for (int index = 0; index < names.size(); index++) {
            final String separator = separators.get(index);
            Files.writeString(
                log,

                "2026-12-05 18:00:04,012" + separator + "WARN" + separator + "order ready\n"
                + "18:00:05,012" + separator + "INFO" + separator + "done\n"
            );
            final CliTestSupport.Result rendered = CliTestSupport.run(
                QUERY,
                LAYOUT,
                FIELDS,
                SEPARATOR,
                names.get(index),
                "--input-zone",
                "UTC",
                "--input-date",
                "2026-12-05",
                log.toString()
            );
            assertEquals(0, rendered.status(), rendered.error());
            final List<String> rows = rendered.output().lines().toList();
            final DiagEvent ready = DiagEventCodec.readJsonLine(rows.getFirst());
            final DiagEvent done = DiagEventCodec.readJsonLine(rows.getLast());
            assertEquals(Instant.parse("2026-12-05T18:00:04.012Z"), ready.getTimestamp(), "parse the full date-time");
            assertEquals(Instant.parse("2026-12-05T18:00:05.012Z"), done.getTimestamp(), "apply the source date");
            assertEquals("order ready", ready.getMessage(), "the final raw message can contain spaces");
        }
    }

    @Test
    void reportsMissingLinesAndInvalidSeparators(@TempDir final Path directory) throws IOException {
        final Path log = Files.writeString(
            directory.resolve("truncated.log"), "2026-12-05T18:00:04Z WARN\n"
        );
        final CliTestSupport.Result truncated = CliTestSupport.run(
            QUERY, LAYOUT, "delivery:iso level EOL message", log.toString()
        );
        assertEquals(3, truncated.status(), truncated.error());
        assertTrue(truncated.error().contains(log + ":1"), truncated.error());
        assertTrue(truncated.error().contains("expected a line after EOL"), truncated.error());
        final CliTestSupport.Result invalid = CliTestSupport.run(
            QUERY, LAYOUT, FIELDS, SEPARATOR, "commas", log.toString()
        );
        assertEquals(3, invalid.status(), invalid.error());
        assertTrue(invalid.error().contains("unknown input separator"), invalid.error());
        final CliTestSupport.Result missing = CliTestSupport.run(QUERY, SEPARATOR, "bar", log.toString());
        assertEquals(3, missing.status(), missing.error());
        assertTrue(missing.error().contains("requires an inline --input-layout"), missing.error());
    }

    @Test
    void rejectsTextBetweenJsonAndTheRequiredBoundary(@TempDir final Path directory) throws IOException {
        final Path log = Files.writeString(
            directory.resolve("malformed.log"), """
                2026-12-05T18:00:04Z | WARN | {"nested":{"ready":true}} unexpected | check
                """
        );
        final CliTestSupport.Result result = CliTestSupport.run(
            QUERY, LAYOUT, "delivery:iso | level | context:json | message", log.toString()
        );
        assertEquals(3, result.status(), result.error());
        assertTrue(result.error().contains(log + ":1"), result.error());
        assertTrue(result.error().contains("expected separator after layout column CONTEXT"), result.error());
    }

    @Test
    void trimsEmptyTextCellsWithoutLosingTheirBoundaries(@TempDir final Path directory) throws IOException {
        final Path log = Files.writeString(
            directory.resolve("empty-cells.log"), "2026-12-05T18:00:04Z | \u00a0 | WARN | \t\n"
        );
        final CliTestSupport.Result result = CliTestSupport.run(
            QUERY, LAYOUT, "delivery:iso|thread|level|message", log.toString()
        );
        assertEquals(0, result.status(), result.error());
        final DiagEvent event = DiagEventCodec.readJsonLine(result.output().stripTrailing());
        assertEquals("", event.getThreadName(), "the explicit separator marks a padded empty thread");
        assertEquals("", event.getMessage(), "trim the final message padding");
    }

    @Test
    void catchesIncompleteInlineLayouts(@TempDir final Path directory) throws IOException {
        final Path log = Files.createFile(directory.resolve("unused.log"));
        for (final String malformed : List.of(
            "delivery level EOL",
            "| delivery level message",
            "delivery level message |",
            "delivery level ? message"
        )) {
            final CliTestSupport.Result rejected = CliTestSupport.run(QUERY, LAYOUT, malformed, log.toString());
            assertEquals(3, rejected.status(), rejected.error());
            assertTrue(
                rejected.error().contains("layout") || rejected.error().contains("expected fields"), rejected.error()
            );
        }
    }
}
