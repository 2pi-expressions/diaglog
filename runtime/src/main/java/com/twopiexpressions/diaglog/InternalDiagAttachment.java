// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import org.jspecify.annotations.Nullable;

/**
 * Thread binding created from a live {@link DiagContextSnapshot}.
 */
@PackageAccess(reason = "Runtime collaborators construct this implementation behind its public contract.")
final class InternalDiagAttachment implements DiagAttachment {
    /**
     * Owning manager.
     */
    private final InternalDiagLogManager manager;

    /**
     * Exact thread binding retained until successful detach.
     */
    private @Nullable Binding binding;

    /**
     * Captured scope whose lifetime this attachment retains, or zero for the request root.
     */
    private final long retainedScopeSequence;

    /**
     * Creates an attachment after the manager has installed its context.
     *
     * @param manager owning manager
     * @param binding exact thread binding installed by the manager
     * @param retainedScopeSequence captured scope coordinate retained until detach, or zero
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    InternalDiagAttachment(
        final InternalDiagLogManager manager,
        final Binding binding,
        final long retainedScopeSequence
    ) {
        this.manager = manager;
        this.binding = binding;
        this.retainedScopeSequence = retainedScopeSequence;
    }

    /**
     * Detaches from the current thread and restores the destination's per-thread context that preceded attachment.
     */
    @Override
    @SuppressWarnings("PMD.NullAssignment") // Keep no references to the thread binding after a successful detach.
    public void close() {
        final Binding current = binding;
        if (current != null) {
            manager.detach(current, retainedScopeSequence);
            binding = null;
        }
    }
}
