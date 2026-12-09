// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Thread-confined view of one shared request state and its currently effective scope context.
 */
@PackageAccess(
    reason = "DiagLog manager, handles, and sinks share lifecycle state; "
    + "outside-package subclasses must not access or alter it."
)
final class Binding {
    /**
     * Request history shared across attached threads.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    final BlockHistory state;

    /**
     * Request-open coordinate.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    final long requestSequence;

    /**
     * The destination's per-thread context saved before this binding was installed, when the destination keeps one.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    final @Nullable Object previousAmbient;

    /**
     * Names of the destination's per-thread context entries installed by this binding's preceding transition.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    final Set<String> installedAmbientKeys = new LinkedHashSet<>();

    /**
     * Scopes opened by this binding in strict nesting order.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    final Deque<ScopeFrame> scopes = new ArrayDeque<>();

    /**
     * Scope depth already inherited at attachment time, zero for the operation's original thread.
     */
    @PackageAccess(reason = "The manager combines inherited and locally opened scopes before claiming depth.")
    final int inheritedDepth;

    /**
     * Complete currently effective context.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    DiagContext context;

    /**
     * Current scope-open coordinate, or zero at the request root.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    long scopeSequence;

    /**
     * Captures one binding without copying the shared request buffer.
     *
     * @param state shared request state
     * @param requestSequence request-open coordinate
     * @param context complete effective context
     * @param scopeSequence current scope-open coordinate
     * @param inheritedDepth number of already-open scopes inherited from an attachment
     * @param previousAmbient the destination's per-thread context, restored when this binding closes
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    Binding(
        final BlockHistory state,
        final long requestSequence,
        final DiagContext context,
        final long scopeSequence,
        final int inheritedDepth,
        @Nullable final Object previousAmbient
    ) {
        this.state = state;
        this.requestSequence = requestSequence;
        this.context = context;
        this.scopeSequence = scopeSequence;
        this.inheritedDepth = inheritedDepth;
        this.previousAmbient = previousAmbient;
    }

    /**
     * Tests whether this binding owns the exact request-state instance supplied by its lifecycle handle.
     *
     * <p>State identity is intentional: two independently opened requests are never interchangeable even when
     * their retained contents happen to be equal.</p>
     *
     * @param expectedState state expected by the lifecycle handle
     *
     * @return whether the binding owns that exact state instance
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    boolean isFor(final BlockHistory expectedState) {
        return state == expectedState;
    }

    /**
     * Checks that this attachment can release its request from the calling thread.
     *
     * @param current
     *     thread's currently installed binding
     *
     * @return
     *     the request state to release after validation
     *
     * @throws IllegalStateException
     *     if the calling thread owns a different binding or this binding still owns open scopes
     */
    @PackageAccess(reason = "The manager releases the request only after this binding validates exact ownership.")
    @SuppressWarnings("PMD.CompareObjectsWithEquals") // Attachment ownership requires the original binding object.
    BlockHistory requireDetachable(@Nullable final Binding current) {
        if (this != current) {
            throw new IllegalStateException("current thread does not own this diagnostic attachment");
        }
        if (!scopes.isEmpty()) {
            throw new IllegalStateException("diagnostic attachment still has open scopes");
        }
        return state;
    }
}
