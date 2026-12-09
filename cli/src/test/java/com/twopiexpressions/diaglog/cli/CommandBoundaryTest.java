// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import static com.twopiexpressions.diaglog.cli.CliTestSupport.run;
import static com.twopiexpressions.diaglog.cli.NativeQueryFixture.row;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagRecordKind;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Exercises command format selection, output ownership and incompatible options through picocli.
 */
final class CommandBoundaryTest {
    /**
     * Public ordering command.
     */
    private static final String REORDER = "reorder";

    /**
     * Earlier event and marker in the reordered fixture.
     */
    private static final String FIRST = "first";

    /**
     * Directory shared by a recording and any staged output in one invocation.
     */
    @TempDir
    private Path directory;

    /**
     * Creates the fixture for JUnit.
     */
    CommandBoundaryTest() {
        super();
    }

    @ParameterizedTest
    @CsvSource({ "native,{", "jsonl,{", "json,[", "yaml,---", "markdown,# DiagLog", "md,# DiagLog" })
    void reorderSelectsEveryFormatSpelling(final String format, final String opening) throws IOException {
        final Path input = recording();
        final CliTestSupport.Result result = run(REORDER, "--format", format, input.toString());
        assertEquals(DiagLogCli.SUCCESS, result.status(), result.error());
        assertTrue(result.output().startsWith(opening), () -> "wrong representation for " + format);
        assertTrue(result.output().contains(FIRST), "the earliest event must be rendered");
        assertTrue(
            result.output().indexOf(FIRST) < result.output().indexOf("second"),
            "reorder must restore occurrence order in each format"
        );
    }

    @Test
    void unknownFormatIsAUsageError() {
        final CliTestSupport.Result result = run(REORDER, "--format", "xml", "recording");
        assertEquals(DiagLogCli.USAGE, result.status(), result.output());
        assertTrue(result.error().contains("unknown format xml"), "the converter should explain the invalid choice");
    }

    @ParameterizedTest
    @ValueSource(strings = { "--after", "--before" })
    void rejectsEachStreamingMarker(final String marker) throws IOException {
        final CliTestSupport.Result result = run("query", "--stream", marker, FIRST, recording().toString());
        assertEquals(DiagLogCli.FAILURE, result.status(), result.output());
        assertTrue(result.error().contains("--stream does not support"), "the marker is meaningful only in batch");
        assertTrue(result.output().isEmpty(), "a rejected query must write no rows");
    }

    @Test
    void streamingRefusesContextProjectionInNativeFormat() throws IOException {
        final CliTestSupport.Result result = run("query", "--stream", "--full-context", recording().toString());
        assertEquals(DiagLogCli.FAILURE, result.status(), result.output());
        assertTrue(result.error().contains("without --full-context"), "the command should disclose the restriction");
    }

    @Test
    void reorderCannotReplaceADirectoryAndRemovesItsStagedFile() throws IOException {
        final Path input = recording();
        final Path destination = Files.createDirectory(directory.resolve("output"));
        final Path unrelated = Files.writeString(destination.resolve("keep"), "original");
        final CliTestSupport.Result result = run(REORDER, "--out", destination.toString(), input.toString());

        assertEquals(DiagLogCli.FAILURE, result.status(), result.output());
        assertTrue(result.error().contains(destination.toString()), "the failed destination must be named");
        assertEquals("original", Files.readString(unrelated), "a failed replacement must preserve existing contents");
        try (Stream<Path> entries = Files.list(directory)) {
            assertEquals(2L, entries.count(), "the failed replacement must remove the staged sibling file");
        }
    }

    @Test
    void rootCannotBeAnOutputFile() throws IOException {
        final Path input = recording();
        final Path root = Objects.requireNonNull(input.toAbsolutePath().getRoot());
        final CliTestSupport.Result result = run(REORDER, "--out", root.toString(), input.toString());
        assertEquals(DiagLogCli.FAILURE, result.status(), result.output());
        assertTrue(result.error().contains("output has no parent directory"), "the root must fail before any write");
    }

    @Test
    void reportsAnOutputStreamFailure() throws IOException {
        final Path input = recording();
        final ByteArrayOutputStream error = new ByteArrayOutputStream();
        try (
            PrintStream unusable = new PrintStream(new BrokenOutput(), /* autoFlush= */ true, StandardCharsets.UTF_8);
            PrintStream diagnostics = new PrintStream(error, /* autoFlush= */ true, StandardCharsets.UTF_8)
        ) {
            assertEquals(
                DiagLogCli.FAILURE,
                DiagLogCli.run(List.of(REORDER, input.toString()), unusable, diagnostics),
                "PrintStream reports write errors without throwing to the caller"
            );
        }
        assertTrue(
            error.toString(StandardCharsets.UTF_8).contains("could not write inspection results to stdout"),
            "the command must report a failed pipe or standard output"
        );
    }

    /**
     * Writes two events in delivery order, with the earlier occurrence delivered later.
     *
     * @return original recording
     *
     * @throws IOException when the fixture cannot be written
     */
    private Path recording() throws IOException {
        return NativeQueryFixture.write(
            directory,
            row(2, 1, 0, DiagRecordKind.MESSAGE, "second"),
            row(1, 0, 0, DiagRecordKind.MESSAGE, FIRST)
        );
    }

    /**
     * Represents an output endpoint that fails on every write.
     */
    private static final class BrokenOutput extends OutputStream {
        /**
         * Creates the failed output endpoint.
         */
        private BrokenOutput() {
            super();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void write(final int value) throws IOException {
            throw new IOException("output unavailable");
        }
    }
}
