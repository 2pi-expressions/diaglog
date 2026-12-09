// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagEventBasis;
import com.twopiexpressions.diaglog.inspection.DiagEventCodec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Exercises standard reader names and declared input columns at the command boundary.
 */
final class InputLayoutCommandTest {
    /**
     * The custom-layout option.
     */
    private static final String LAYOUT = "--input-layout";

    /**
     * The built-in format option.
     */
    private static final String FORMAT = "--input-format";

    /**
     * The command to select matching events.
     */
    private static final String QUERY = "query";

    /**
     * Creates the command fixture.
     */
    InputLayoutCommandTest() {
    }

    @Test
    void streamsTypedTimesAndNestedContext(@TempDir final Path directory) throws IOException {
        final Path layout = Files.writeString(directory.resolve("layout.json"), """
            {
              "separator": "|",
              "columns": ["delivery:iso", "occurrence:iso", "level", "context:delta", "message:quoted"],
              "trim": true,
              "continuation": "indented"
            }
            """);
        final Path log = Files.writeString(directory.resolve("application.log.2"), """

            2026-12-05T18:00:04Z | 2026-12-05T18:00:02Z | SEVERE |\
             {"set":{"tenant":"north","payload":{"items":[{"label":"a|b"}]},"cleared":null},"remove":["stale"]} |\
             "decode | failed"
                at example.Loader.read(Loader.java:19)
            2026-12-05T18:00:05Z | 2026-12-05T18:00:01Z | warn | - | "queued"
            """);
        final CliTestSupport.Result streamed = CliTestSupport.run(
            QUERY, "--stream", LAYOUT, layout.toString(), log.toString()
        );
        assertEquals(0, streamed.status(), streamed.error());
        final List<String> rows = streamed.output().lines().toList();
        assertEquals(2, rows.size(), "the indented line continues the original event");
        final DiagEvent queued = DiagEventCodec.readJsonLine(rows.getFirst());
        final DiagEvent failure = DiagEventCodec.readJsonLine(rows.getLast());
        assertEquals("queued", queued.getMessage(), "use occurrence order rather than source order");
        assertEquals(2, failure.getSourceLine(), "retain the physical source coordinate");
        assertEquals(DiagEventBasis.LAYOUT_TEXT, failure.getBasis(), "identify the layout evidence");
        assertEquals(
            Instant.parse("2026-12-05T18:00:02Z"), failure.getTimestamp(), "use occurrence for the query clock"
        );
        assertEquals(
            "2026-12-05T18:00:04Z",
            failure.getProviderFields().get("deliveryTimestamp").toLogString(),
            "retain the delivery time alongside occurrence"
        );
        assertTrue(failure.getMessage().contains("Loader.java:19"), "retain the continuation");
        assertEquals(List.of("stale"), failure.getContextRemovals(), "preserve explicit removals");
        assertTrue(rows.getLast().contains("\"label\":\"a|b\""), "keep separators within nested JSON values");
        assertTrue(rows.getLast().contains("\"cleared\":null"), "preserve explicit null");
        final CliTestSupport.Result matching = CliTestSupport.run(
            QUERY,
            LAYOUT,
            layout.toString(),
            "--context",
            "tenant=north",
            "--full-context",
            "--format",
            "markdown",
            log.toString()
        );
        assertEquals(0, matching.status(), matching.error());
        assertTrue(matching.output().contains("Occurrence time"), matching.output());
        assertTrue(matching.output().contains("Delivery time"), matching.output());
        assertTrue(matching.output().contains("`tenant`: `north`"), "materialize the recorded context");
    }

    @Test
    void readsMixedSeparatorsAndLocalTime(@TempDir final Path directory) throws IOException {
        final Path layout = Files.writeString(directory.resolve("local.json"), """
            {
              "separators": [" [", "] ", " - ", " ; "],
              "columns": ["delivery:java", "thread", "level", "context:json", "message"],
              "trim": false
            }
            """);
        final Path log = Files.writeString(directory.resolve("worker.log"), """
            2026-12-05 18:00:05,003 [reader 1] FINER - {"count":2,"nested":{"bracket":"]"}} ;  done
            2026-12-05 18:00:06,003 [reader 2] WARNING - - ; retry
            2026-12-05 18:00:07,003 [reader 2] FINE - - ; ready
            """);
        final CliTestSupport.Result output = CliTestSupport.run(
            "reorder", LAYOUT, layout.toString(), "--input-zone", "UTC", log.toString()
        );
        assertEquals(0, output.status(), output.error());
        final List<String> rows = output.output().lines().toList();
        assertEquals(3, rows.size(), "both JUL severity aliases and absent context are usable");
        final DiagEvent row = DiagEventCodec.readJsonLine(rows.getFirst());
        assertEquals(Instant.parse("2026-12-05T18:00:05.003Z"), row.getTimestamp(), "use the available delivery clock");
        assertEquals("reader 1", row.getThreadName(), "literal separators surround the thread");
        assertEquals(" done", row.getMessage(), "trim false preserves the padding after the separator");
        assertEquals("2", row.getContextAdditions().get("count").toLogString(), "JSON retains numeric context");
        final CliTestSupport.Result rendered = CliTestSupport.run(
            QUERY, LAYOUT, layout.toString(), "--input-zone", "UTC", "--format", "markdown", log.toString()
        );
        assertEquals(0, rendered.status(), rendered.error());
        assertTrue(rendered.output().contains("Delivery time"), rendered.output());
        assertTrue(rendered.output().contains("reader 1"), rendered.output());
    }

    @Test
    void reportsInvalidTypedColumns(@TempDir final Path directory) throws IOException {
        final Path layout = Files.writeString(directory.resolve("layout.json"), """
            {"separator":"|","columns":["occurrence","level","context","message"]}
            """);
        final Path log = Files.writeString(directory.resolve("malformed.log"), """
            2026-12-05T18:00:05Z|INFO|{}|ready
            2026-12-05T18:00:06Z|WARN|{"payload":{"broken":}}|failed
            """);
        final CliTestSupport.Result broken = CliTestSupport.run(QUERY, LAYOUT, layout.toString(), log.toString());
        assertEquals(3, broken.status(), broken.error());
        assertTrue(broken.error().contains(log + ":2"), broken.error());
        final CliTestSupport.Result conflicting = CliTestSupport.run(
            QUERY, LAYOUT, layout.toString(), FORMAT, "logback", log.toString()
        );
        assertEquals(3, conflicting.status(), conflicting.error());
        assertTrue(conflicting.error().contains("choose either"), conflicting.error());
        final CliTestSupport.Result wrongRun = CliTestSupport.run(
            QUERY, FORMAT, "jsonl", "--compact-run", "known", log.toString()
        );
        assertEquals(3, wrongRun.status(), wrongRun.error());
        assertTrue(wrongRun.error().contains("require compact input"), wrongRun.error());
    }

    @Test
    void selectsStandardReadersByName(@TempDir final Path directory) throws IOException {
        final Path logback = Files.writeString(directory.resolve("service.log"), """
            2026-12-05 12:00:00,020 [worker] WARN example.Loader - retrying
            """);
        final Path jul = Files.writeString(directory.resolve("jul.log"), """
            Nov 25, 2026 6:15:01 PM example.Test start
            WARNING: retrying
            """);
        final Path boot = Files.writeString(directory.resolve("boot.log"), """
            2026-12-05T12:00:00.029+02:00 ERROR 736 --- [orders] [queue] example.Index : index missing
            """);
        final Path log4j = Files.writeString(directory.resolve("log4j.log"), """
            2026-12-05T18:48:10.835575896Z main ERROR rejected orders
            """);
        final Path compact = Files.writeString(directory.resolve("compact.log"), """
            # diaglog-text/2 message-first space bare "run"
            2026-12-05T18:00:05Z INFO #1 - example.Test - ready
            """);
        final Path jsonl = NativeQueryFixture.write(
            directory, NativeQueryFixture.row(1, 1, 0, DiagRecordKind.MESSAGE, "ready")
        );
        final List<Path> files = List.of(logback, jul, boot, log4j, compact, jsonl);
        final List<String> formats = List.of("logback", "jul", "spring-boot", "log4j2", "compact", "jsonl");
        for (int index = 0; index < files.size(); index++) {
            final CliTestSupport.Result result = CliTestSupport.run(
                QUERY, FORMAT, formats.get(index), files.get(index).toString()
            );
            assertEquals(0, result.status(), result.error());
            assertEquals(1, result.output().lines().count(), "one event from the selected standard layout");
        }
        final CliTestSupport.Result wrong = CliTestSupport.run(QUERY, FORMAT, formats.get(0), boot.toString());
        assertEquals(3, wrong.status(), wrong.error());
        assertTrue(wrong.error().contains(boot + ":1"), wrong.error());
        final CliTestSupport.Result wrongCompact = CliTestSupport.run(QUERY, FORMAT, formats.get(4), boot.toString());
        assertEquals(3, wrongCompact.status(), wrongCompact.error());
        assertTrue(wrongCompact.error().contains(boot + ":1"), wrongCompact.error());
        final CliTestSupport.Result unknown = CliTestSupport.run(QUERY, FORMAT, "unknown", boot.toString());
        assertEquals(3, unknown.status(), unknown.error());
        assertTrue(unknown.error().contains("unknown input format"), unknown.error());
    }
}
