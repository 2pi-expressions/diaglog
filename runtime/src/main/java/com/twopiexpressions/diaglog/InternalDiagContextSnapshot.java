// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;

/**
 * Captured live request/block coordinate used to attach a callback or worker thread deliberately.
 *
 * <p>The snapshot does not keep a closed request usable. {@link #attach()} fails after the request lifecycle ends,
 * preventing delayed callbacks from silently acquiring stale diagnostic/security context.</p>
 */
@PackageAccess(reason = "Runtime collaborators construct this implementation behind its public contract.")
final class InternalDiagContextSnapshot implements DiagContextSnapshot {
    /**
     * Owning manager.
     */
    private final InternalDiagLogManager manager;

    /**
     * Shared request state whose lifetime is checked on attachment.
     */
    private final BlockHistory state;

    /**
     * Request-open coordinate.
     */
    private final long requestSequence;

    /**
     * Current scope-open coordinate, or zero.
     */
    private final long scopeSequence;

    /**
     * Complete immutable context at capture time.
     */
    private final DiagContext context;

    /**
     * Captures current live binding state.
     *
     * @param manager owning manager
     * @param state shared request state
     * @param requestSequence request-open coordinate
     * @param scopeSequence current scope-open coordinate, or zero
     * @param context complete immutable context at capture time
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    InternalDiagContextSnapshot(
        final InternalDiagLogManager manager,
        final BlockHistory state,
        final long requestSequence,
        final long scopeSequence,
        final DiagContext context
    ) {
        this.manager = manager;
        this.state = state;
        this.requestSequence = requestSequence;
        this.scopeSequence = scopeSequence;
        this.context = context;
    }

    /**
     * Attaches the captured live context to the current thread until the returned handle closes.
     *
     * @return attachment lifecycle
     */
    @Override
    public DiagAttachment attach() {
        return manager.attach(this);
    }

    /**
     * Returns the shared state so only the owning manager can attach this snapshot.
     *
     * @return shared request state for the owning manager
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    BlockHistory state() {
        return state;
    }

    /**
     * Returns the request block coordinate retained at capture time.
     *
     * @return request-open coordinate
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    long requestSequence() {
        return requestSequence;
    }

    /**
     * Returns the inner block coordinate whose lifetime limits this snapshot.
     *
     * @return captured scope-open coordinate, or zero
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    long scopeSequence() {
        return scopeSequence;
    }

    /**
     * Returns the already immutable effective context retained at capture time.
     *
     * @return complete immutable captured context
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    DiagContext context() {
        return context;
    }
}
