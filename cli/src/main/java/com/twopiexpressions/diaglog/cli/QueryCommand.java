// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import com.twopiexpressions.diaglog.DiagLevelCriteria;
import com.twopiexpressions.diaglog.inspection.DiagBlockCriteria;
import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagExport;
import com.twopiexpressions.diaglog.inspection.DiagQuery;
import com.twopiexpressions.diaglog.inspection.DiagRenderer;
import com.twopiexpressions.diaglog.inspection.DiagSelection;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/**
 * Selects ordered events by typed metadata, message, and effective-context criteria.
 */
@PackageAccess(
    reason = "DiagLog subcommands share command wiring; "
    + "outside-package subclasses must not extend this internal command model."
)
@SuppressWarnings("PMD.TooManyFields") // Each documented CLI option needs its own picocli binding.
@Command(
    name = "query",
    description = "Restore order, select matching events, and render the result.",
    mixinStandardHelpOptions = true
)
final class QueryCommand extends AbstractInspectionCommand {
    /**
     * Creates the query command that picocli populates from one invocation.
     */
    @PackageAccess(
        reason = "DiagLog subcommands share command wiring; "
        + "outside-package subclasses must not extend this internal command model."
    )
    QueryCommand() {
        super();
    }

    /**
     * Optional inclusive lower timestamp bound.
     */
    @Option(names = "--from", paramLabel = "INSTANT", description = "Include events at or after this instant.")
    private @Nullable Instant from;

    /**
     * Optional exclusive upper timestamp bound.
     */
    @Option(names = "--until", paramLabel = "INSTANT", description = "Include events before this instant.")
    private @Nullable Instant until;

    /**
     * Optional minimum diagnostic level.
     */
    @Option(names = "--min-level", paramLabel = "LEVEL", description = "Inclusive minimum severity, or ALL or OFF.")
    private @Nullable DiagLevelCriteria minimumLevel;

    /**
     * Optional category regular expression.
     */
    @Option(names = "--category", paramLabel = "REGEX", description = "Category regular expression.")
    private @Nullable Pattern category;

    /**
     * Optional message regular expression.
     */
    @Option(names = "--message", paramLabel = "REGEX", description = "Message regular expression.")
    private @Nullable Pattern message;

    /**
     * Required effective-context equalities in {@code KEY=VALUE} form.
     */
    @Option(
        names = "--context",
        paramLabel = "KEY=VALUE",
        description = "Require one effective-context equality; may be repeated."
    )
    private List<String> contextCriteria = new ArrayList<>();

    /**
     * Exact name of a scope containing results directly or through inner scopes.
     */
    @Option(names = "--within-scope", paramLabel = "NAME", description = "Include a named scope and its inner scopes.")
    private @Nullable String withinScope;

    /**
     * Exact message of an earlier marker in the same runtime, request and scope.
     */
    @Option(names = "--after", paramLabel = "MESSAGE", description = "Require an earlier marker in the same scope.")
    private @Nullable String after;

    /**
     * Exact message of a later marker in the same runtime, request and scope.
     */
    @Option(names = "--before", paramLabel = "MESSAGE", description = "Require a later marker in the same scope.")
    private @Nullable String before;

    /**
     * Optional severity threshold a record anywhere in a block must meet.
     */
    @Option(
        names = "--block-min-level",
        paramLabel = "LEVEL",
        description = (
            "Select complete blocks with this severity or higher."
        )
    )
    private @Nullable DiagLevelCriteria blockLevel;

    /**
     * Optional recorded activation requirement for an outermost block or any descendant.
     */
    @Option(
        names = "--block-activation",
        paramLabel = "TYPE",
        description = (
            "Select blocks with automatic, explicit, or any activation."
        )
    )
    private DiagBlockCriteria.@Nullable Activation blockActivation;

    /**
     * Whether two configured block criteria must both be met.
     */
    @Option(
        names = "--block-match-all",
        description = (
            "Require both block severity and activation when both are specified."
        )
    )
    private boolean matchAll;

    /**
     * Uses the combined output path as the base for numbered split filenames.
     */
    @Option(
        names = "--split",
        description = (
            "Write one file per selected block, inserting its index before the extension of --out."
        )
    )
    private boolean split;

    /**
     * Directory for automatically named split documents.
     */
    @Option(
        names = "--out-dir",
        paramLabel = "DIR",
        description = (
            "Write each selected block to a numbered file in DIR."
        )
    )
    private @Nullable Path outputDirectory;

    /**
     * Filename pattern for split documents.
     */
    @Option(
        names = "--out-pattern",
        paramLabel = "PATTERN",
        description = (
            "Write one file per block, substituting {index} in PATTERN."
        )
    )
    private @Nullable Path outputPattern;

    /**
     * Opt-in incremental output allows a prefix of stdout to survive a later failure.
     */
    @Option(names = "--stream", description = "Emit JSON Lines incrementally. Uses metadata filters only.")
    private boolean stream;

    /**
     * {@inheritDoc}
     */
    @PackageAccess(
        reason = "DiagLog subcommands share command wiring; "
        + "outside-package subclasses must not extend this internal command model."
    )
    @Override
    DiagSelection select(final List<DiagEvent> ordered) {
        final List<DiagEvent> rows = query().select(ordered, withinScope, after, before);
        if (!hasBlockCriteria()) {
            return new DiagSelection(rows);
        }
        return new DiagBlockCriteria(blockLevel, blockActivation, matchAll).select(ordered, rows);
    }

    /**
     * {@inheritDoc}
     */
    @PackageAccess(reason = "The shared command writes split files using the query's chosen naming scheme.")
    @Override
    @Nullable Path splitPattern(@Nullable final Path output, final DiagRenderer.Format format) {
        final int splitModes = splitModeCount();
        if (splitModes == 0) {
            return null;
        }
        if (!hasBlockCriteria()) {
            throw new IllegalArgumentException("split output requires block selection");
        }
        if (splitModes != 1 || split != (output != null)) {
            throw new IllegalArgumentException(
                "use exactly one of --split --out FILE, --out-dir DIR, or --out-pattern PATTERN"
            );
        }
        if (output != null) {
            return DiagExport.splitPattern(output);
        }
        return outputDirectory == null ? outputPattern : DiagExport.directoryPattern(outputDirectory, format);
    }

    /**
     * Counts requested naming modes so output can reject conflicting destinations.
     *
     * @return number of configured split modes
     */
    private int splitModeCount() {
        return (split ? 1 : 0) + (outputDirectory == null ? 0 : 1) + (outputPattern == null ? 0 : 1);
    }

    /**
     * Checks for filters that require scope ancestry or indexed marker positions.
     *
     * @return whether relative selection was requested
     */
    private boolean hasRelativeCriteria() {
        return withinScope != null || after != null || before != null;
    }

    /**
     * Checks whether block selection was requested.
     *
     * @return whether this query uses block criteria or their conjunction
     */
    private boolean hasBlockCriteria() {
        return blockLevel != null || blockActivation != null || matchAll;
    }

    /**
     * {@inheritDoc}
     */
    @PackageAccess(reason = "The shared inspection command owns destination handling for streaming queries.")
    @Override
    @Nullable DiagQuery streamingQuery() {
        if (!stream) {
            return null;
        }
        if (hasRelativeCriteria()) {
            throw new IllegalArgumentException("--stream does not support --within-scope, --after or --before");
        }
        if (hasBlockCriteria()) {
            throw new IllegalArgumentException("--stream does not support block selection");
        }
        return query();
    }

    /**
     * Builds the predicate used by both streaming and document queries.
     *
     * @return query with the requested criteria
     */
    private DiagQuery query() {
        return new DiagQuery(
            from, until, minimumLevel, category, message, DiagQuery.parseContextCriteria(contextCriteria)
        );
    }
}
