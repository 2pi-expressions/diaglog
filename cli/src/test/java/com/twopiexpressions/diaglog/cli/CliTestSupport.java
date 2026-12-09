// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Captures an embedded command's output without replacing the JVM process streams.
 */
final class CliTestSupport {
    /**
     * Keeps command fixtures stateless.
     */
    private CliTestSupport() {
    }

    /**
     * Passes one set of arguments through picocli.
     *
     * @param arguments command name and options
     *
     * @return captured status and both streams
     */
    static Result run(final String... arguments) {
        return run(List.of(arguments));
    }

    /**
     * Passes arguments assembled by a fixture through the same public command boundary.
     *
     * @param arguments command name and options
     *
     * @return captured status and both streams
     */
    static Result run(final List<String> arguments) {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        final ByteArrayOutputStream error = new ByteArrayOutputStream();
        try (
            PrintStream stdout = new PrintStream(output, /* autoFlush= */ true, StandardCharsets.UTF_8);
            PrintStream stderr = new PrintStream(error, /* autoFlush= */ true, StandardCharsets.UTF_8)
        ) {
            final int status = DiagLogCli.run(arguments, stdout, stderr);
            return new Result(status, output.toString(StandardCharsets.UTF_8), error.toString(StandardCharsets.UTF_8));
        }
    }

    /**
     * Result equivalent to a process exit and its two streams.
     *
     * @param status process-equivalent status
     * @param output standard output
     * @param error standard error
     */
    record Result(int status, String output, String error) {
    }
}
