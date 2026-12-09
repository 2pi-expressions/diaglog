// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagExport;
import com.twopiexpressions.diaglog.inspection.DiagInputFormat;
import com.twopiexpressions.diaglog.inspection.DiagInputOptions;
import com.twopiexpressions.diaglog.inspection.DiagInputTime;
import com.twopiexpressions.diaglog.inspection.DiagInputs;
import com.twopiexpressions.diaglog.inspection.DiagScopeProfile;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * Summarizes observed scope lifetimes as an aligned table or a tab-separated export.
 */
@PackageAccess(reason = "The CLI root registers this internal picocli command.")
@Command(
    name = "profile",
    description = "Summarize recorded scope counts and timings.",
    mixinStandardHelpOptions = true
)
final class ProfileCommand implements Callable<Integer> {
    /**
     * Input paths, directories and glob patterns.
     */
    @Parameters(arity = "1..*", paramLabel = "PATH_OR_GLOB", description = "Native DiagLog input path or glob.")
    private final List<String> inputs = new ArrayList<>();

    /**
     * Source zone for local provider times, including accompanying plain logs.
     */
    @Option(names = "--input-zone", paramLabel = "ZONE", description = "Zone for local provider timestamps.")
    private @Nullable ZoneId inputZone;

    /**
     * Date for accompanying ordinary logs with time-only headers.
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
     * Maximum tolerated deferred-delivery interval.
     */
    @Option(
        names = "--max-lateness",
        defaultValue = "PT5M",
        paramLabel = "DURATION",
        description = "Maximum deferred-delivery interval (default: ${DEFAULT-VALUE})."
    )
    private Duration maximumLateness;

    /**
     * Estimated budget for reordering.
     */
    @Option(
        names = "--memory-budget",
        defaultValue = "64MiB",
        converter = MemorySizeConverter.class,
        paramLabel = "SIZE",
        description = "Estimated reorder state budget (default: ${DEFAULT-VALUE})."
    )
    private long memoryBudget;

    /**
     * Whether to write the exact tab-separated representation for scripts or spreadsheets.
     */
    @Option(
        names = "--format",
        paramLabel = "FORMAT",
        description = "Report format: table or tsv. Defaults to table on stdout and tsv with --out."
    )
    private @Nullable Format format;

    /**
     * Optional report destination.
     */
    @Option(names = "--out", paramLabel = "FILE", description = "Write to FILE instead of stdout.")
    private @Nullable Path destination;

    /**
     * Picocli command model supplying the output streams.
     */
    @Spec
    private CommandSpec specification;

    /**
     * Creates an inspection command for picocli.
     */
    @PackageAccess(reason = "The internal CLI root registers this command with picocli.")
    ProfileCommand() {
    }

    /**
     * Profiles the original recording or a previously exported block selection.
     *
     * @return successful command status
     *
     * @throws IOException if input or output fails
     */
    @Override
    @SuppressWarnings("PMD.CloseResource") // Picocli owns stdout.
    public Integer call() throws IOException {
        final List<Path> paths = DiagInputs.expand(inputs);
        final DiagInputOptions options = new DiagInputOptions(
            new DiagInputTime(inputZone == null ? ZoneId.systemDefault() : inputZone, inputDate),
            compactHeader,
            compactRun,
            DiagInputFormat.parse(inputFormat),
            null
        );
        final List<DiagEvent> events = options.readOrdered(paths, maximumLateness, memoryBudget);
        if (!events.isEmpty() && events.stream().noneMatch(event -> event.getBasis().hasScopeData())) {
            throw new IllegalArgumentException("scope profiling requires scope boundaries from a DiagLog recording");
        }
        final boolean tabSeparated = format == Format.TSV || (format == null && destination != null);
        final String report = tabSeparated ? DiagScopeProfile.summarize(events) : DiagScopeProfile.table(events);
        if (destination == null) {
            final PrintWriter stdout = specification.commandLine().getOut();
            stdout.print(report);
            if (stdout.checkError()) {
                throw new IOException("could not write scope profile to stdout");
            }
        } else {
            DiagExport.writeFile(destination, writer -> writer.write(report), /* requireAtomicMove= */ false);
        }
        return DiagLogCli.SUCCESS;
    }

    /**
     * Report formats accepted by the profiling command.
     */
    private enum Format {
        /**
         * Aligned display for readers.
         */
        TABLE,

        /**
         * Exact tab-separated export.
         */
        TSV,
    }
}
