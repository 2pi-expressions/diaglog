// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
 * Checks common provider log layouts and source time controls through the installed command surface.
 */
final class ProviderTextCommandTest {
    /**
     * Creates the CLI test fixture.
     */
    ProviderTextCommandTest() {
    }

    /**
     * Reads Logback, Log4j 2 and Spring Boot headers, preserving a continuation with its true source line.
     *
     * @param directory isolated log file destination
     *
     * @throws IOException when creating or decoding the fixture fails
     */
    @Test
    void streamsOrdinaryJavaProviderText(@TempDir final Path directory) throws IOException {
        final Path log = Files.writeString(directory.resolve("service.log"), """
            2026-12-05 12:00:00,020 [worker 1] INFO  example.Loader - loaded orders
            2026-12-05 12:00:00,022 ERROR [worker 1] example.Loader - rejected row
            java.lang.IllegalArgumentException: bad order
                at example.Loader.read(Loader.java:19)
            2026-12-05T12:00:00.029+02:00 ERROR 736 --- [orders] [queue] example.Index : products index missing
            """);
        final CliTestSupport.Result rows = CliTestSupport.run(
            "query",
            "--stream",
            "--input-zone",
            "+02:00",
            "--min-level",
            "error",
            "--compact-header",
            "# diaglog-text/2 message-first space bare \"another-run\"",
            log.toString()
        );
        assertEquals(0, rows.status(), rows.error());
        final List<String> selected = rows.output().lines().toList();
        assertEquals(2, selected.size(), "both provider errors match");
        final DiagEvent loader = DiagEventCodec.readJsonLine(selected.getFirst());
        final DiagEvent index = DiagEventCodec.readJsonLine(selected.getLast());
        assertEquals(2, loader.getSourceLine(), "the stack starts on the error header");
        assertEquals(DiagEventBasis.PROVIDER_DELIVERY, loader.getBasis(), "time is provider delivery evidence");
        assertEquals("worker 1", loader.getThreadName(), "thread labels can include a space");
        assertTrue(loader.getMessage().contains("Loader.java:19"), "the stack belongs to the error");
        assertEquals("queue", index.getThreadName(), "the application name is separate from the thread name");
        assertEquals(Instant.parse("2026-12-05T10:00:00.029Z"), index.getTimestamp(), "respect the written offset");
        assertFalse(index.getBasis().hasScopeData(), "plain provider layout has no scope topology");
    }

    /**
     * Applies an explicit date to default-style console records without inventing scope evidence.
     *
     * @param directory isolated log file destination
     *
     * @throws IOException when creating or decoding the fixture fails
     */
    @Test
    void datesConsoleLogsAndRejectsUnsupportedScopeProfiling(@TempDir final Path directory) throws IOException {
        final Path log = Files.writeString(directory.resolve("console.txt"), """
            12:07:11.001 [main] WARN  example.Loader -- retrying
            12:07:11.010 [main] ERROR example.Loader -job="import-42"- timed out
            12:07:11.011 [main] ERROR example.State -
            """);
        final CliTestSupport.Result missing = CliTestSupport.run("reorder", log.toString());
        assertEquals(3, missing.status(), missing.error());
        assertTrue(missing.error().contains("--input-date"), "explain how to supply the missing date");
        final CliTestSupport.Result dated = CliTestSupport.run(
            "reorder", "--input-date", "2026-12-05", "--input-zone", "UTC", log.toString()
        );
        assertEquals(0, dated.status(), dated.error());
        final List<String> records = dated.output().lines().toList();
        assertEquals(3, records.size(), "one observation per header");
        final DiagEvent first = DiagEventCodec.readJsonLine(records.getFirst());
        assertEquals(
            Instant.parse("2026-12-05T12:07:11.001Z"), first.getTimestamp(), "date and zone resolve the instant"
        );
        final DiagEvent second = DiagEventCodec.readJsonLine(records.get(1));
        assertTrue(second.getMessage().contains("job="), "retain layout key/value text as evidence");
        final CliTestSupport.Result profiled = CliTestSupport.run(
            "profile", "--input-date", "2026-12-05", "--input-zone", "UTC", log.toString()
        );
        assertEquals(3, profiled.status(), profiled.error());
        assertTrue(profiled.error().contains("scope boundaries"), "time and severity alone cannot identify scopes");
    }

    /**
     * Gives a clear scope-evidence error for a supported dated text file.
     *
     * @param directory isolated log file destination
     *
     * @throws IOException when writing the fixture fails
     */
    @Test
    void distinguishesReadableTextFromAProfileInput(@TempDir final Path directory) throws IOException {
        final Path log = Files.writeString(
            directory.resolve("service.log"),
            "2026-12-05 12:00:00,000 [main] INFO example.Main - request finished\n"
        );
        final CliTestSupport.Result profile = CliTestSupport.run("profile", log.toString());
        assertEquals(3, profile.status(), profile.error());
        assertTrue(profile.error().contains("scope boundaries"), "name the evidence the profiler needs");
    }

    /**
     * Reads the recent Log4j 2 default layout with nanosecond delivery time and no logger column.
     *
     * @param directory isolated log file destination
     *
     * @throws IOException when writing or decoding the fixture fails
     */
    @Test
    void readsTheUtcLog4jConsoleDefault(@TempDir final Path directory) throws IOException {
        final Path log = Files.writeString(directory.resolve("log4j.log"), """
            2026-12-05T18:48:10.835575896Z main ERROR Log4j rejected orders
            java.lang.IllegalArgumentException: example rejected row
                at EmitProviderRecord.main(EmitProviderRecord.java:3)
            """);
        final CliTestSupport.Result query = CliTestSupport.run("query", "--min-level", "error", log.toString());
        assertEquals(0, query.status(), query.error());
        final DiagEvent event = DiagEventCodec.readJsonLine(query.output().stripTrailing());
        assertEquals("", event.getCategory(), "the plain UTC layout omits the logger");
        assertEquals("main", event.getThreadName(), "the unbracketed field is a thread name");
        assertEquals(
            Instant.parse("2026-12-05T18:48:10.835575896Z"), event.getTimestamp(), "preserve stamped precision"
        );
        assertTrue(event.getMessage().contains("example rejected row"), "the exception belongs to the log record");
        final CliTestSupport.Result rendered = CliTestSupport.run("reorder", "--format", "markdown", log.toString());
        assertEquals(0, rendered.status(), rendered.error());
        assertTrue(rendered.output().contains("18:48:10.835575896Z — ERROR\n"), "omit the absent category");

    }

    /**
     * The streaming reader rejects an oversized provider record before it produces a result.
     *
     * @param directory isolated log file destination
     *
     * @throws IOException when writing the fixture fails
     */
    @Test
    void rejectsOversizedProviderRecords(@TempDir final Path directory) throws IOException {
        final String heading = "2026-12-05 12:00:00,000 [main] INFO example.Main - ";
        final Path log = directory.resolve("oversized.log");
        Files.writeString(log, heading + "a".repeat(1_048_577) + "\n");
        final CliTestSupport.Result oversized = CliTestSupport.run("query", "--stream", log.toString());
        assertEquals(3, oversized.status(), oversized.error());
        assertTrue(oversized.error().contains("provider record exceeds"), "explain the text budget");
        assertTrue(oversized.output().isEmpty(), "the oversized log event stays out of the results");
    }
}
