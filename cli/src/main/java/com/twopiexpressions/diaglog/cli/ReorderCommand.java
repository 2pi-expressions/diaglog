// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagQuery;
import com.twopiexpressions.diaglog.inspection.DiagRenderer;
import com.twopiexpressions.diaglog.inspection.DiagSelection;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.nio.file.Path;
import java.util.List;
import org.jspecify.annotations.Nullable;
import picocli.CommandLine.Command;

/**
 * Restores event order without applying selection criteria.
 */
@PackageAccess(
    reason = "DiagLog subcommands share command wiring; "
    + "outside-package subclasses must not extend this internal command model."
)
@Command(
    name = "reorder",
    description = "Restore available event order and render the result.",
    mixinStandardHelpOptions = true
)
final class ReorderCommand extends AbstractInspectionCommand {
    /**
     * Creates the reorder command that picocli populates from one invocation.
     */
    @PackageAccess(
        reason = "DiagLog subcommands share command wiring; "
        + "outside-package subclasses must not extend this internal command model."
    )
    ReorderCommand() {
        super();
    }

    /**
     * {@inheritDoc}
     */
    @PackageAccess(
        reason = "DiagLog subcommands share command wiring; "
        + "outside-package subclasses must not extend this internal command model."
    )
    @Override
    DiagSelection select(final List<DiagEvent> ordered) {
        return new DiagSelection(ordered);
    }

    /**
     * {@inheritDoc}
     */
    @PackageAccess(reason = "Shared command dispatch selects complete output for the reorder command.")
    @Override
    @Nullable DiagQuery streamingQuery() {
        return null;
    }

    /**
     * {@inheritDoc}
     */
    @PackageAccess(reason = "Only the query command supports per-block output.")
    @Override
    @Nullable Path splitPattern(@Nullable final Path output, final DiagRenderer.Format format) {
        return null;
    }
}
