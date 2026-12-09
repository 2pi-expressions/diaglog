// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import static com.twopiexpressions.diaglog.cli.CliTestSupport.run;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Verifies command parsing, native input, querying, and Markdown output at one public boundary.
 */
final class MainTest {
    /**
     * Public command exercised through the same argument boundary as the installed launcher.
     */
    private static final String QUERY_COMMAND = "query";

    /**
     * Adds a required effective-context equality to the query.
     */
    private static final String CONTEXT_OPTION = "--context";

    /**
     * Isolated command input directory.
     */
    @TempDir
    private Path temporary;

    /**
     * Creates one test instance for JUnit.
     */
    MainTest() {
        // JUnit owns the package-visible lifecycle.
    }

    /**
     * Verifies standard picocli help without running a subcommand.
     */
    @Test
    void rendersRootHelp() {
        final CliTestSupport.Result result = run("--help");

        assertEquals(DiagLogCli.SUCCESS, result.status(), result.error());
        final String plainHelp = result.output().replaceAll("\\x1B\\[[0-9;]*m", "");
        assertTrue(plainHelp.contains("Usage: diaglog"), "help should identify the installed command");
    }

    /**
     * Reports the packaged build version from both the root command and a subcommand without loading input.
     */
    @Test
    void reportsBuildVersion() {
        final CliTestSupport.Result root = run("--version");
        final CliTestSupport.Result query = run(QUERY_COMMAND, "-V");

        assertEquals(DiagLogCli.SUCCESS, root.status(), root.error());
        assertEquals("", root.error(), "a version request should be silent on stderr");
        assertTrue(root.output().strip().matches("diaglog \\d+\\.\\d+\\.\\d+\\.\\d+-\\S+"), root.output());
        assertEquals(root, query, "root and subcommand should report the same build");
    }

    /**
     * Verifies that asking for command help does not require a recording.
     */
    @Test
    void rendersQueryHelpWithoutInput() {
        final CliTestSupport.Result result = run(QUERY_COMMAND, "--help");

        assertEquals(DiagLogCli.SUCCESS, result.status(), result.error());
        assertTrue(result.output().contains("--input-zone"), "query help should explain the JUL time basis");
    }

    /**
     * Searches an original provider recording and refuses unsupported context predicates.
     *
     * @throws IOException when the fixture cannot be written
     */
    @Test
    void queriesProviderTextDirectly() throws IOException {
        final Path input = Files.writeString(
            temporary.resolve("engine.log"),
            """
            Nov 25, 2026 6:15:01 PM example.Engine start
            INFO: Startup began
            Nov 25, 2026 6:15:11 PM example.Engine open
            SEVERE: Development login was refused
            """
        );

        final CliTestSupport.Result matching = run(
            QUERY_COMMAND,
            "--input-zone",
            "America/Toronto",
            "--min-level",
            "error",
            "--format",
            "markdown",
            input.toString()
        );
        assertEquals(DiagLogCli.SUCCESS, matching.status(), matching.error());
        assertTrue(matching.output().contains(input + ":3"), "the result should cite the original header");
        assertTrue(matching.output().contains("JUL_DELIVERY"), "the result should disclose its time basis");
        assertTrue(matching.output().contains("Development login was refused"), "the error should match");
        assertFalse(matching.output().contains("Startup began"), "the information-level event should not match");

        final CliTestSupport.Result unknown = run(QUERY_COMMAND, CONTEXT_OPTION, "requestId=one", input.toString());
        assertEquals(DiagLogCli.FAILURE, unknown.status(), unknown.output());
        assertTrue(
            unknown.error().contains("context criteria require native DiagLog scope data"),
            "unrecorded context should be reported instead of returning a false negative"
        );
    }

    /**
     * Rejects an unknown root option through the standard usage boundary.
     */
    @Test
    void rejectsUnknownOption() {
        final CliTestSupport.Result result = run("--not-an-option");

        assertEquals(DiagLogCli.USAGE, result.status(), result.output());
        assertTrue(result.error().contains("Unknown option"), "usage error should identify the unknown option");
    }

    /**
     * Rejects a missing input rather than running a partially specified reorder.
     */
    @Test
    void rejectsMissingInput() {
        final CliTestSupport.Result result = run("reorder");

        assertEquals(DiagLogCli.USAGE, result.status(), result.output());
        assertTrue(result.error().contains("Missing required parameter"), "usage error should identify missing input");
    }

    /**
     * Rejects malformed typed quantities and ambiguous or unsupported query criteria.
     *
     * @throws IOException when the recording fixture cannot be loaded
     */
    @Test
    void rejectsMalformedCriteriaAndLimits() throws IOException {
        final CliTestSupport.Result result = run("reorder", "--memory-budget", "many", "events.jsonl");

        assertEquals(DiagLogCli.USAGE, result.status(), result.output());
        assertTrue(result.error().contains("Invalid value"), "conversion error should identify the invalid value");

        final String recording = exampleRecording().toString();
        final CliTestSupport.Result malformed = run(QUERY_COMMAND, CONTEXT_OPTION, "tenant", recording);
        final CliTestSupport.Result duplicate = run(
            QUERY_COMMAND, CONTEXT_OPTION, "tenant=north", CONTEXT_OPTION, "tenant=south", recording
        );
        final CliTestSupport.Result streaming = run(
            QUERY_COMMAND, "--stream", "--within-scope", "transfer", recording
        );
        assertTrue(malformed.error().contains("KEY=VALUE"), "malformed criteria must explain the required form");
        assertTrue(duplicate.error().contains("context key repeated: tenant"), "the duplicate key must be named");
        assertTrue(streaming.error().contains("--stream does not support"), "streaming must refuse scope selection");
        assertTrue(
            List.of(malformed, duplicate, streaming).stream().noneMatch(
                attempt -> attempt.status() == DiagLogCli.SUCCESS
            ),
            "no malformed or unsupported request may succeed"
        );
    }

    /**
     * Runs the query guide's inherited-context example against the same original native fixture.
     *
     * @throws IOException when the fixture cannot be written
     */
    @Test
    void queriesNativeInput() throws IOException {
        final Path input = exampleRecording();
        final CliTestSupport.Result result = run(
            QUERY_COMMAND,
            "--min-level",
            "error",
            CONTEXT_OPTION,
            "requestId=import-42",
            CONTEXT_OPTION,
            "tenant=north",
            CONTEXT_OPTION,
            "stage=payment",
            "--format",
            "markdown",
            "--full-context",
            input.toString()
        );
        assertEquals(DiagLogCli.SUCCESS, result.status(), result.error());
        assertEquals(
            List.of("- Runtime/sequence: `run-a/5`", "- Runtime/sequence: `run-a/8`"),
            result.output().lines().filter(line -> line.startsWith("- Runtime/sequence:")).toList(),
            "only errors in the selected request, tenant and nested stage should match"
        );
        assertTrue(result.output().contains(input + ":10"), "the retry failure should link to its physical line");
        assertTrue(result.output().contains(input + ":13"), "the context filter also finds the later error");
        assertTrue(result.output().contains("- `tenant`: `north`"), "the result should show inherited context");
    }

    /**
     * Runs the concise scope-and-sequence query over the same fixture as the relational SQL example.
     *
     * @throws IOException when the fixture cannot be written
     */
    @Test
    void queriesBetweenMarkersInOneNestedScope() throws IOException {
        final Path input = exampleRecording();
        final CliTestSupport.Result result = run(
            QUERY_COMMAND,
            "--min-level",
            "error",
            CONTEXT_OPTION,
            "tenant=north",
            "--within-scope",
            "checkout",
            "--after",
            "retry started",
            "--before",
            "retry ended",
            input.toString()
        );
        assertEquals(DiagLogCli.SUCCESS, result.status(), result.error());
        assertEquals(1, result.output().lines().count(), "only the bounded retry failure should match");
        assertTrue(result.output().contains("\"message\":\"gateway timeout\""), "the delayed error should match");
        assertTrue(result.output().contains("\"sourceLine\":10"), "the original physical line must be retained");
    }

    /**
     * Copies the query guide's original recording into the isolated test directory.
     *
     * @return path to the standalone recording
     *
     * @throws IOException when the fixture cannot be written
     */
    private Path exampleRecording() throws IOException {
        final Path input = temporary.resolve("query-events.jsonl");
        try (InputStream example = Objects.requireNonNull(MainTest.class.getResourceAsStream("/query-events.jsonl"))) {
            Files.copy(example, input);
        }
        return input;
    }
}
