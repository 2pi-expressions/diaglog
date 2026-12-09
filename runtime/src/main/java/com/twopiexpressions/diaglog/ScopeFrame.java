// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Previous thread-confined binding state restored when a nested scope closes.
 */
@PackageAccess(
    reason = "DiagLog manager, handles, and sinks share lifecycle state; "
    + "outside-package subclasses must not access or alter it."
)
final class ScopeFrame {
    /**
     * Scope-open coordinate owned by this frame.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    final long sequence;

    /**
     * Outer scope-open coordinate, or zero at the request root.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    final long outerSequence;

    /**
     * Complete outer context restored on close.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    final DiagContext outerContext;

    /**
     * Deferred human-readable scope name retained for explicit or implicit close evidence.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    final Supplier<String> nameSupplier;

    /**
     * Requested delivery level of this scope's boundaries, or null for the configured policy.
     */
    @PackageAccess(reason = "The manager and history publish this frame's actual close at its opening level.")
    final @Nullable DiagLevel boundaryLevel;

    /**
     * Whether failure has already been reported.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    boolean failed;

    /**
     * Optional completed profile sample owned by the closing frame.
     */
    @PackageAccess(reason = "BlockHistory finishes the sample and the manager publishes it outside the history lock.")
    ScopeTimers.@Nullable Measurement measurement;

    /**
     * Captures outer state for one newly opened scope.
     *
     * @param sequence new scope-open coordinate
     * @param outerSequence outer scope coordinate
     * @param outerContext complete outer context
     * @param nameSupplier deferred immutable scope name
     * @param boundaryLevel explicit boundary level, or null for the configured policy
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    ScopeFrame(
        final long sequence,
        final long outerSequence,
        final DiagContext outerContext,
        final Supplier<String> nameSupplier,
        @Nullable final DiagLevel boundaryLevel
    ) {
        this.sequence = sequence;
        this.outerSequence = outerSequence;
        this.outerContext = outerContext;
        this.nameSupplier = nameSupplier;
        this.boundaryLevel = boundaryLevel;
    }
}
