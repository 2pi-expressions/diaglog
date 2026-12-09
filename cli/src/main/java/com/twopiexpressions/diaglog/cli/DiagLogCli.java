// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import com.twopiexpressions.diaglog.inspection.InspectionVersion;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Spec;

/**
 * DiagLog inspection command-line entry point.
 */
@Command(
    name = "diaglog",
    description = "Reorder, query, profile, and render structured DiagLog event streams.",
    mixinStandardHelpOptions = true,
    subcommands = { ReorderCommand.class, QueryCommand.class, ProfileCommand.class }
)
public final class DiagLogCli implements Callable<Integer> {
    /**
     * Successful command.
     */
    public static final int SUCCESS = 0;

    /**
     * Invalid command or option.
     */
    public static final int USAGE = 2;

    /**
     * Malformed input, resource limit, or output failure.
     */
    public static final int FAILURE = 3;

    /**
     * Picocli command model used to render root help through configured streams.
     */
    @Spec
    private CommandSpec specification;

    /**
     * Creates the command root only for the class-owned picocli runner.
     */
    private DiagLogCli() {
    }

    /**
     * Runs the command and exits with a stable status.
     *
     * @param args command arguments
     */
    @SuppressWarnings("SystemOut")
    public static void main(final String[] args) {
        final int status = commandLine(System.out, System.err).execute(args);
        System.exit(status);
    }

    /**
     * Runs one command against explicit streams for tests and embedding.
     *
     * @param arguments command arguments
     * @param output standard output destination
     * @param error standard error destination
     *
     * @return stable status code
     */
    public static int run(
        final List<String> arguments,
        final PrintStream output,
        final PrintStream error
    ) {
        return commandLine(output, error).execute(arguments.toArray(String[]::new));
    }

    /**
     * Renders root help when no inspection subcommand was selected.
     *
     * @return usage status
     */
    @Override
    public Integer call() {
        specification.commandLine().usage(specification.commandLine().getOut());
        return USAGE;
    }

    /**
     * Creates one independently configured picocli runtime.
     *
     * @param output standard output destination
     * @param error standard error destination
     *
     * @return configured command line
     */
    private static CommandLine commandLine(final PrintStream output, final PrintStream error) {
        final CommandLine commandLine = new CommandLine(new DiagLogCli());
        final CommandLine.IVersionProvider version = () -> new String[] { "diaglog " + InspectionVersion.current() };
        commandLine.getCommandSpec().versionProvider(version);
        for (final CommandLine subcommand : commandLine.getSubcommands().values()) {
            subcommand.getCommandSpec().versionProvider(version);
        }
        commandLine.setOut(new PrintWriter(output, /* autoFlush= */ true, StandardCharsets.UTF_8));
        commandLine.setErr(new PrintWriter(error, /* autoFlush= */ true, StandardCharsets.UTF_8));
        commandLine.setCaseInsensitiveEnumValuesAllowed(true);
        commandLine.setExecutionExceptionHandler((failure, command, parseResult) -> {
            command.getErr().println("diaglog: " + failure.getMessage());
            return FAILURE;
        });
        return commandLine;
    }
}
