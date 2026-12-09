// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.viewer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Verifies the desktop launcher's command boundary without opening a graphical window.
 */
final class DiagLogViewerTest {
    /**
     * Creates one test instance for JUnit.
     */
    DiagLogViewerTest() {
        // JUnit owns the package-visible lifecycle.
    }

    /**
     * Verifies standard picocli help without starting JavaFX.
     */
    @Test
    void rendersHelp() {
        final CommandResult result = run("--help");

        assertEquals(DiagLogViewer.SUCCESS, result.status(), result.error());
        assertTrue(
            result.output().contains("Usage: diaglog-viewer"),
            "help should identify the installed command"
        );
    }

    /**
     * Reports the packaged build version without starting the graphical toolkit.
     */
    @Test
    void reportsBuildVersion() {
        final CommandResult result = run("--version");

        assertEquals(DiagLogViewer.SUCCESS, result.status(), result.error());
        assertEquals("", result.error(), "a version request should be silent on stderr");
        assertTrue(result.output().strip().matches("diaglog-viewer \\d+\\.\\d+\\.\\d+\\.\\d+-\\S+"), result.output());
    }

    /**
     * Rejects an unknown option before input or graphical work begins.
     */
    @Test
    void rejectsUnknownOption() {
        final CommandResult result = run("events.jsonl", "--not-an-option");

        assertEquals(DiagLogViewer.USAGE, result.status(), result.output());
        assertTrue(result.error().contains("Unknown option"), "usage error should identify the unknown option");
    }

    /**
     * Rejects a missing input before graphical work begins.
     */
    @Test
    void rejectsMissingInput() {
        final CommandResult result = run();

        assertEquals(DiagLogViewer.USAGE, result.status(), result.output());
        assertTrue(result.error().contains("Missing required parameter"), "usage error should identify missing input");
    }

    /**
     * Rejects malformed typed quantities during argument conversion.
     */
    @Test
    void rejectsMalformedMemoryBudget() {
        final CommandResult result = run("--memory-budget", "many", "events.jsonl");

        assertEquals(DiagLogViewer.USAGE, result.status(), result.output());
        assertTrue(result.error().contains("Invalid value"), "conversion error should identify the invalid value");
    }

    /**
     * Runs one command through the public non-terminating boundary.
     *
     * @param arguments command arguments
     *
     * @return captured status and text streams
     */
    private static CommandResult run(final String... arguments) {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        final ByteArrayOutputStream error = new ByteArrayOutputStream();
        final int status = DiagLogViewer.run(
            List.of(arguments),
            new PrintStream(output, /* autoFlush= */ true, StandardCharsets.UTF_8),
            new PrintStream(error, /* autoFlush= */ true, StandardCharsets.UTF_8)
        );
        return new CommandResult(
            status,
            output.toString(StandardCharsets.UTF_8),
            error.toString(StandardCharsets.UTF_8)
        );
    }

    /**
     * Captured non-terminating command result.
     *
     * @param status command status
     * @param output standard output
     * @param error standard error
     */
    private record CommandResult(int status, String output, String error) {
    }
}
