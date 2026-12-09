// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import static com.twopiexpressions.diaglog.cli.NativeQueryFixture.row;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagEventCodec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Exercises the streaming command using standalone recordings and actual output destinations.
 */
final class StreamingQueryTest {
    /**
     * Explicitly opts into early row delivery.
     */
    private static final String STREAM = "--stream";

    /**
     * Selects how long events may be deferred.
     */
    private static final String LATENESS = "--max-lateness";

    /**
     * Matches a regular expression against message text.
     */
    private static final String MESSAGE = "--message";

    /**
     * Selects a severity criterion for this query.
     */
    private static final String MIN_LEVEL = "--min-level";

    /**
     * Settles each chronologically encountered event immediately.
     */
    private static final String NO_LATENESS = "PT0S";

    /**
     * Isolated recording and output directory.
     */
    @TempDir
    private Path temporary;

    /**
     * Starts an isolated command test for JUnit's per-method lifecycle.
     */
    StreamingQueryTest() {
        // JUnit supplies the temporary directory.
    }

    /**
     * Verifies order, matched fields and physical coordinates against the ordinary query.
     *
     * @throws IOException when a fixture or exported row cannot be read
     */
    @Test
    void restoresDeferredSameTimeRowsBeforeSelecting() throws IOException {
        final Path input = NativeQueryFixture.write(
            temporary,
            row(1, 0, 1, DiagRecordKind.SCOPE_OPENED, "opening"),
            row(3, 1, 1, DiagRecordKind.MESSAGE, "match third"),
            row(2, 1, 1, DiagRecordKind.MESSAGE, "match second"),
            row(4, 2, 1, DiagRecordKind.SCOPE_CLOSED, "closing"),
            row(5, 3, 0, DiagRecordKind.MESSAGE, "excluded")
        );

        final CliTestSupport.Result batch = query(input, LATENESS, "PT2S", MESSAGE, "^match ");
        final CliTestSupport.Result streamed = query(input, STREAM, LATENESS, "PT2S", MESSAGE, "^match ");
        assertEquals(DiagLogCli.SUCCESS, batch.status(), batch.error());
        assertEquals(DiagLogCli.SUCCESS, streamed.status(), streamed.error());
        assertEquals(batch.output(), streamed.output(), "streaming should preserve the batch result");

        final List<String> lines = streamed.output().lines().toList();
        final DiagEvent first = DiagEventCodec.readJsonLine(lines.getFirst());
        final DiagEvent second = DiagEventCodec.readJsonLine(lines.getLast());
        assertEquals(2L, first.getSequence(), "same-time records should be restored to original sequence");
        assertEquals(3L, first.getSourceLine(), "source line must describe physical input");
        assertEquals(input.toString(), second.getSource(), "original file must remain navigable");
        assertEquals(2L, second.getSourceLine(), "the later occurrence was delivered earlier");
    }

    /**
     * Verifies file replacement and preserves CRLF and CR source line numbering in provider input.
     *
     * @throws IOException when a fixture or output cannot be read
     */
    @Test
    void queriesOriginalJulAndReplacesDestination() throws IOException {
        final Path provider = Files.writeString(
            temporary.resolve("provider.log"),

            "\r\nNov 25, 2026 6:15:01 PM example.Test start\rINFO: first\r\n"
            + "Nov 25, 2026 6:15:02 PM example.Test open\nSEVERE: second\n    continuation"
        );
        final Path destination = Files.writeString(temporary.resolve("result.jsonl"), "previous");

        final CliTestSupport.Result batch = query(provider, "--input-zone", "UTC", MIN_LEVEL, "error");
        final CliTestSupport.Result stream = query(
            provider, STREAM, "--input-zone", "UTC", MIN_LEVEL, "error", "--out", destination.toString()
        );
        assertEquals(DiagLogCli.SUCCESS, batch.status(), batch.error());
        assertEquals(DiagLogCli.SUCCESS, stream.status(), stream.error());
        assertTrue(stream.output().isEmpty(), "destination output should leave stdout empty");
        assertEquals(batch.output(), Files.readString(destination), "the successful stream replaces the file");
        final DiagEvent event = DiagEventCodec.readJsonLine(batch.output());
        assertEquals(4L, event.getSourceLine(), "source line must include blank and mixed-delimiter lines");
        assertEquals("second\n    continuation", event.getMessage(), "the provider continuation must survive");
    }

    /**
     * Distinguishes irretractable stdout from the transactional destination when decoding fails later.
     *
     * @throws IOException when a fixture or output cannot be read
     */
    @Test
    void reportsLateDecodeFailureWithoutReplacingDestination() throws IOException {
        final String first = row(1, 0, 0, DiagRecordKind.MESSAGE, "first");
        final String invalid = row(2, 1, 0, DiagRecordKind.MESSAGE, "extra input") + " null";
        final Path input = NativeQueryFixture.write(temporary, first, invalid);
        final Path destination = Files.writeString(temporary.resolve("result.jsonl"), "previous");
        final CliTestSupport.Result stdout = query(input, STREAM, LATENESS, NO_LATENESS);
        final CliTestSupport.Result atomic = query(
            input, STREAM, LATENESS, NO_LATENESS, "--out", destination.toString()
        );
        assertEquals(DiagLogCli.FAILURE, stdout.status(), stdout.error());
        assertEquals(1L, stdout.output().lines().count(), "an already written stdout row survives failure");
        assertTrue(stdout.error().contains(input + ":2"), "the decode failure should cite the malformed line");
        assertEquals(DiagLogCli.FAILURE, atomic.status(), atomic.error());
        assertEquals("previous", Files.readString(destination), "failure must preserve existing output");
        try (Stream<Path> siblings = Files.list(temporary)) {
            assertEquals(2L, siblings.count(), "the incomplete staged file should be removed");
        }
    }

    /**
     * Rejects a deferred record if its destination has already been emitted.
     *
     * @throws IOException when the fixture cannot be written
     */
    @Test
    void refusesAnEventBehindTheWatermark() throws IOException {
        final Path input = NativeQueryFixture.write(
            temporary,
            row(1, 5, 0, DiagRecordKind.MESSAGE, "settled"),
            row(3, 9, 0, DiagRecordKind.MESSAGE, "later"),
            row(2, 4, 0, DiagRecordKind.MESSAGE, "too late")
        );
        final CliTestSupport.Result result = query(input, STREAM, LATENESS, "PT1S");
        assertEquals(DiagLogCli.FAILURE, result.status(), result.error());
        assertTrue(result.error().contains("increase --max-lateness"), "a late record should give recovery guidance");
        assertFalse(result.output().contains("too late"), "the failed record must never be misplaced in stdout");
    }

    /**
     * Checks filtered-out native records against their recorded opening evidence.
     *
     * @throws IOException when the fixture cannot be written
     */
    @Test
    void retainsValidationForNonmatchingEvents() throws IOException {
        final Path input = NativeQueryFixture.write(
            temporary,
            row(1, 0, 0, DiagRecordKind.MESSAGE, "match"),
            row(2, 1, 42, DiagRecordKind.MESSAGE, "excluded")
        );
        final CliTestSupport.Result result = query(input, STREAM, LATENESS, NO_LATENESS, MESSAGE, "^match$");
        assertEquals(DiagLogCli.FAILURE, result.status(), result.error());
        assertTrue(result.error().contains("unopened or closed"), "filtering must not hide a missing opening");
        assertTrue(result.error().contains(input + ":2"), "the missing opening should cite the referring event");
    }

    /**
     * Confirms closing requests release validation state even for a recording much larger than the budget.
     *
     * @throws IOException when the fixture cannot be written
     */
    @Test
    void releasesCompletedOpeningState() throws IOException {
        final List<String> records = new ArrayList<>();
        for (long request = 1; request < 201; request += 2) {
            records.add(row(request, request, request, DiagRecordKind.SCOPE_OPENED, "open"));
            records.add(row(request + 1, request + 1, request, DiagRecordKind.SCOPE_CLOSED, "close"));
        }
        final Path input = NativeQueryFixture.write(temporary, records.toArray(String[]::new));
        final CliTestSupport.Result result = query(input, STREAM, LATENESS, NO_LATENESS, "--memory-budget", "2KiB");
        assertEquals(DiagLogCli.SUCCESS, result.status(), result.error());
        assertEquals(200L, result.output().lines().count(), "closed requests should not accumulate");
    }

    /**
     * Rejects an oversized line before parsing, with physical provenance.
     *
     * @throws IOException when the fixture cannot be written
     */
    @Test
    void capsPhysicalLineBeforeDecoding() throws IOException {
        final Path input = NativeQueryFixture.write(
            temporary,
            row(1, 0, 0, DiagRecordKind.MESSAGE, "first"),
            " ".repeat(4 * 1024 * 1024 + 1)
        );
        final CliTestSupport.Result result = query(input, STREAM, LATENESS, NO_LATENESS);
        assertEquals(DiagLogCli.FAILURE, result.status(), result.error());
        assertTrue(result.error().contains("physical line exceeds"), "the parser should refuse a huge line early");
        assertTrue(result.error().contains(input + ":2"), "the limit error should cite the oversized line");
    }

    /**
     * Checks option combinations and the meaning of an empty result on the stream.
     *
     * @throws IOException when the fixture cannot be written
     */
    @Test
    void streamsOnlyJsonLinesMetadataMatches() throws IOException {
        final Path input = NativeQueryFixture.write(temporary, row(1, 0, 0, DiagRecordKind.MESSAGE, "first"));
        final CliTestSupport.Result none = query(input, STREAM, MESSAGE, "absent");
        assertEquals(DiagLogCli.SUCCESS, none.status(), none.error());
        assertTrue(none.output().isEmpty(), "zero matches should emit zero rows");
        final CliTestSupport.Result context = query(input, STREAM, "--context", "key=value");
        assertEquals(DiagLogCli.FAILURE, context.status(), context.error());
        assertTrue(context.error().contains("does not support --context"), "context should stay on the full query");
        final CliTestSupport.Result format = query(input, STREAM, "--format", "markdown");
        assertEquals(DiagLogCli.FAILURE, format.status(), format.error());
        assertTrue(format.error().contains("requires JSON Lines"), "unsupported output should fail explicitly");
    }

    /**
     * An OFF criterion yields an empty JSON Lines stream even when the input contains events.
     *
     * @throws IOException when the fixture cannot be written
     */
    @Test
    void disabledLevelEmitsNoJsonLinesInEitherMode() throws IOException {
        final Path input = NativeQueryFixture.write(temporary, row(1, 0, 0, DiagRecordKind.MESSAGE, "unselected"));
        final CliTestSupport.Result batch = query(input, MIN_LEVEL, "off");
        final CliTestSupport.Result stream = query(input, STREAM, MIN_LEVEL, "off");
        assertEquals(DiagLogCli.SUCCESS, batch.status(), batch.error());
        assertEquals(DiagLogCli.SUCCESS, stream.status(), stream.error());
        assertEquals("", batch.output(), "no event means no JSON Lines row, including a blank row");
        assertEquals(batch.output(), stream.output(), "streaming and ordinary selection must agree");
    }

    /**
     * Runs the actual CLI boundary without replacing JVM-global streams.
     *
     * @param input original fixture
     * @param options CLI query options
     *
     * @return status and both captured streams
     */
    private static CliTestSupport.Result query(final Path input, final String... options) {
        final List<String> arguments = new ArrayList<>();
        arguments.add("query");
        arguments.addAll(List.of(options));
        arguments.add(input.toString());

        return CliTestSupport.run(arguments);
    }
}
