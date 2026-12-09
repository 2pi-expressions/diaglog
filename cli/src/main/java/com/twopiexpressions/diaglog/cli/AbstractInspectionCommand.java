// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagExport;
import com.twopiexpressions.diaglog.inspection.DiagInputFormat;
import com.twopiexpressions.diaglog.inspection.DiagInputLayout;
import com.twopiexpressions.diaglog.inspection.DiagInputOptions;
import com.twopiexpressions.diaglog.inspection.DiagInputTime;
import com.twopiexpressions.diaglog.inspection.DiagInputs;
import com.twopiexpressions.diaglog.inspection.DiagQuery;
import com.twopiexpressions.diaglog.inspection.DiagRenderer;
import com.twopiexpressions.diaglog.inspection.DiagSelection;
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
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * Shared input, ordering, rendering, and destination handling for inspection commands.
 */
@PackageAccess(
    reason = "DiagLog subcommands share command wiring; "
    + "outside-package subclasses must not extend this internal command model."
)
abstract class AbstractInspectionCommand implements Callable<Integer> {
    /**
     * Initializes the common command state populated by picocli before execution.
     */
    @PackageAccess(
        reason = "DiagLog subcommands share command wiring; "
        + "outside-package subclasses must not extend this internal command model."
    )
    AbstractInspectionCommand() {
    }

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
        converter = MemorySizeConverter.class,
        paramLabel = "SIZE",
        description = "Estimated inspection state budget in bytes, KiB/MiB/GiB (default: ${DEFAULT-VALUE})."
    )
    private long maximumMemory;

    /**
     * Selected output representation.
     */
    @Option(
        names = "--format",
        defaultValue = "jsonl",
        converter = OutputFormatConverter.class,
        paramLabel = "FORMAT",
        description = "Output format: jsonl, json, yaml, or markdown (default: ${DEFAULT-VALUE})."
    )
    private DiagRenderer.Format outputFormat;

    /**
     * Whether output includes complete reconstructed context.
     */
    @Option(names = "--full-context", description = "Include complete effective context in every output format.")
    private boolean fullContext;

    /**
     * Optional file destination; absence selects standard output.
     */
    @Option(names = "--out", paramLabel = "FILE", description = "Stage results before replacing FILE.")
    private @Nullable Path destination;

    /**
     * Picocli command model providing configured output streams.
     */
    @Spec
    private CommandSpec specification;

    /**
     * Reads, reorders, optionally selects, and writes inspection results.
     *
     * @return successful exit status
     *
     * @throws IOException when input or output cannot be read or written
     */
    @Override
    public final Integer call() throws IOException {
        final @Nullable Path splitPattern = splitPattern(destination, outputFormat);
        final @Nullable DiagQuery stream = streamingQuery();
        final DiagInputOptions options = new DiagInputOptions(
            new DiagInputTime(inputZone == null ? ZoneId.systemDefault() : inputZone, inputDate),
            compactHeader,
            compactRun,
            DiagInputFormat.parse(inputFormat),
            DiagInputLayout.parseArgument(inputLayout, inputSeparator)
        );
        final List<Path> expandedInputs = DiagInputs.expand(inputs);
        if (stream != null) {
            if (outputFormat != DiagRenderer.Format.JSON_LINES || fullContext) {
                throw new IllegalArgumentException("--stream requires JSON Lines output without --full-context");
            }
            writeOutput(
                writer -> stream.writeStreamingJsonLines(
                    expandedInputs, maximumLateness, maximumMemory, options, writer
                ),
                /* requireAtomicMove= */ true
            );
        } else {
            final List<DiagEvent> events = options.readOrdered(expandedInputs, maximumLateness, maximumMemory);
            final DiagSelection result = select(events);
            if (splitPattern != null) {
                DiagExport.writeBlocks(splitPattern, expandedInputs, result, outputFormat, fullContext);
            } else {
                final String rendered = DiagRenderer.renderSelection(
                    events, result.events(), outputFormat, fullContext
                );
                writeOutput(writer -> writer.write(rendered), /* requireAtomicMove= */ false);
            }
        }
        return DiagLogCli.SUCCESS;
    }

    /**
     * Writes to stdout or stages the requested file replacement until the complete output succeeds.
     *
     * @param output function that writes the selected results
     * @param requireAtomicMove whether the destination filesystem must support atomic replacement
     *
     * @throws IOException when writing or replacement fails
     */
    @SuppressWarnings("PMD.CloseResource") // Picocli lends stdout to this method and owns its lifetime.
    private void writeOutput(final DiagExport.OutputAction output, final boolean requireAtomicMove) throws IOException {
        if (destination == null) {
            final PrintWriter stdout = specification.commandLine().getOut();
            output.write(stdout);
            if (stdout.checkError()) {
                throw new IOException("could not write inspection results to stdout");
            }
        } else {
            DiagExport.writeFile(destination, output, requireAtomicMove);
        }
    }

    /**
     * Supplies a streaming query only when the selected command explicitly enables incremental output.
     *
     * @return streaming query, or null to render a complete document
     */
    @PackageAccess(reason = "QueryCommand can opt in while keeping internal command dispatch package-local.")
    abstract @Nullable DiagQuery streamingQuery();

    /**
     * Selects events after original ordering has been restored.
     *
     * @param ordered immutable ordered events
     *
     * @return immutable events to render
     */
    @PackageAccess(
        reason = "DiagLog subcommands share command wiring; "
        + "outside-package subclasses must not extend this internal command model."
    )
    abstract DiagSelection select(List<DiagEvent> ordered);

    /**
     * Resolves an optional split filename pattern before input is read.
     *
     * @param output ordinary combined destination or split base filename
     * @param format output format
     *
     * @return filename pattern when splitting, or null
     */
    @PackageAccess(reason = "Only the query command supports per-block output.")
    abstract @Nullable Path splitPattern(@Nullable Path output, DiagRenderer.Format format);
}
