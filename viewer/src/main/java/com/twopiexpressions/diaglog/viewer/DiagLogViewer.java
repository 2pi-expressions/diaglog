// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.viewer;

import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagInputFormat;
import com.twopiexpressions.diaglog.inspection.DiagInputLayout;
import com.twopiexpressions.diaglog.inspection.DiagInputOptions;
import com.twopiexpressions.diaglog.inspection.DiagInputTime;
import com.twopiexpressions.diaglog.inspection.DiagInputs;
import com.twopiexpressions.diaglog.inspection.InspectionVersion;
import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import javafx.application.Platform;
import org.jspecify.annotations.Nullable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/**
 * DiagLog desktop-viewer entry point.
 */
@Command(
    name = "diaglog-viewer",
    description = "Open a structural desktop view of ordered DiagLog event streams.",
    mixinStandardHelpOptions = true
)
public final class DiagLogViewer implements Callable<Integer> {
    /**
     * Successful command.
     */
    public static final int SUCCESS = 0;

    /**
     * Invalid command or option.
     */
    public static final int USAGE = 2;

    /**
     * Malformed input, resource limit, or viewer startup failure.
     */
    public static final int FAILURE = 3;

    /**
     * Input files, directories, and glob patterns.
     */
    @Parameters(
        arity = "1..*", paramLabel = "PATH_OR_GLOB", description = "DiagLog or supported Java log path or glob."
    )
    private final List<String> inputs = new ArrayList<>();

    /**
     * Time zone of a recording whose delivery time has no explicit offset.
     */
    @Option(
        names = "--input-zone",
        paramLabel = "ZONE",
        description = (
            "Zone for local provider timestamps (default: local zone)."
        )
    )
    private @Nullable ZoneId inputZone;

    /**
     * Recording date for headers that only provide a time of day.
     */
    @Option(names = "--input-date", paramLabel = "YYYY-MM-DD", description = "Date for undated provider log headers.")
    private @Nullable LocalDate inputDate;

    /**
     * Original header for compact segments missing their layout and run identity.
     */
    @Option(
        names = "--compact-header",
        paramLabel = "HEADER",
        description = {
            "Supply the full format declaration for compact DiagLog files missing theirs.",
            "Pass one argument with the format version, payload order, separator, quoting, and run ID.",
            "# diaglog-text/2 message-first space bare \"run-42\"",
        }
    )
    private @Nullable String compactHeader;

    /**
     * Known run identity for headerless compact segments with an inferable layout.
     */
    @Option(names = "--compact-run", paramLabel = "RUN_ID", description = "Infer compact layout for this known run.")
    private @Nullable String compactRun;

    /**
     * Built-in reader selected by name, or auto to recognize each input.
     */
    @Option(
        names = "--input-format",
        defaultValue = "auto",
        paramLabel = "FORMAT",
        description = "Choose auto, compact, jsonl, jul, logback, log4j2, or spring-boot."
    )
    private String inputFormat;

    /**
     * Inline declaration or file for a custom text layout.
     */
    @Option(
        names = "--input-layout",
        paramLabel = "LAYOUT_OR_FILE",
        description = "Typed columns in one quoted argument or an existing JSON layout file."
    )
    private @Nullable String inputLayout;

    /**
     * Default separator between adjacent columns in an inline declaration.
     */
    @Option(
        names = "--input-separator",
        paramLabel = "SEPARATOR",
        description = "Choose whitespace (default), space, tab, pipe, or bar for an inline layout."
    )
    private @Nullable String inputSeparator;

    /**
     * Maximum accepted physical delay before an event is too late to reorder.
     */
    @Option(
        names = "--max-lateness",
        defaultValue = "PT5M",
        paramLabel = "DURATION",
        description = "Maximum deferred-delivery interval (default: ${DEFAULT-VALUE})."
    )
    private Duration maximumLateness;

    /**
     * Maximum estimated event bytes retained by the reorder buffer.
     */
    @Option(
        names = "--memory-budget",
        defaultValue = "64MiB",
        converter = ViewerMemorySizeConverter.class,
        paramLabel = "SIZE",
        description = "Reorder memory budget, optionally using KiB/MiB/GiB (default: ${DEFAULT-VALUE})."
    )
    private long maximumMemory;

    /**
     * Creates the command root only for the class-owned picocli runner.
     */
    private DiagLogViewer() {
    }

    /**
     * Reads and orders the supplied diagnostic inputs before opening the viewer.
     *
     * @param args input paths or glob patterns
     */
    @SuppressWarnings("SystemOut")
    public static void main(final String[] args) {
        final int status = commandLine(System.out, System.err).execute(args);
        if (status != SUCCESS) {
            System.exit(status);
        }
    }

    /**
     * Runs one viewer command against explicit streams for tests and embedding.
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
     * Reads, orders, and opens the configured desktop view.
     *
     * @return successful exit status after opening the window
     *
     * @throws IOException when an input cannot be read or the window cannot be opened
     */
    @Override
    public Integer call() throws IOException {
        final DiagInputOptions options = new DiagInputOptions(
            new DiagInputTime(inputZone == null ? ZoneId.systemDefault() : inputZone, inputDate),
            compactHeader,
            compactRun,
            DiagInputFormat.parse(inputFormat),
            DiagInputLayout.parseArgument(inputLayout, inputSeparator)
        );
        final List<Path> files = DiagInputs.expand(inputs);
        show(options.readOrdered(files, maximumLateness, maximumMemory), files);
        return SUCCESS;
    }

    /**
     * Opens the window on the JavaFX application thread and reports startup failures before returning success.
     *
     * @param events ordered events ready for the view
     * @param files original recording paths
     *
     * @throws IOException when desktop startup fails or is interrupted
     */
    private static void show(final List<DiagEvent> events, final List<Path> files) throws IOException {
        if (Platform.isFxApplicationThread()) {
            new ViewerWindow(events, files).show();
            return;
        }
        final FutureTask<@Nullable Void> opening = new FutureTask<>(
            () -> new ViewerWindow(events, files).show(), null
        );
        try {
            Platform.startup(opening);
        } catch (final IllegalStateException alreadyStarted) {
            Platform.runLater(opening);
        }
        try {
            opening.get();
        } catch (final ExecutionException failure) {
            final Throwable cause = failure.getCause();
            throw new IOException("could not open the desktop viewer: " + cause.getMessage(), failure);
        } catch (final InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("desktop viewer startup was interrupted", interrupted);
        }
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
        final CommandLine commandLine = new CommandLine(new DiagLogViewer());
        commandLine.getCommandSpec().versionProvider(
            () -> new String[] { "diaglog-viewer " + InspectionVersion.current() }
        );
        commandLine.setOut(new PrintWriter(output, /* autoFlush= */ true, StandardCharsets.UTF_8));
        commandLine.setErr(new PrintWriter(error, /* autoFlush= */ true, StandardCharsets.UTF_8));
        commandLine.setExecutionExceptionHandler((failure, command, parseResult) -> {
            command.getErr().println("diaglog-viewer: " + failure.getMessage());
            return FAILURE;
        });
        return commandLine;
    }
}
