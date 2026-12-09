// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Objects;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * One diagnostic block, including the outermost block on its opening thread.
 */
@PackageAccess(reason = "Runtime collaborators construct this implementation behind its public contract.")
final class InternalDiagScope implements DiagScope {
    /**
     * Owning manager.
     */
    private final InternalDiagLogManager manager;

    /**
     * Shared request history.
     */
    private final BlockHistory state;

    /**
     * Scope-open coordinate.
     */
    private final long sequence;

    /**
     * Human-readable operation/block name.
     */
    private final Supplier<String> nameSupplier;

    /**
     * Whether failure has already been reported.
     */
    private boolean failed;

    /**
     * Whether this lifecycle handle has ended.
     */
    private boolean closed;

    /**
     * Creates a lifecycle handle after the opening record and context transition are accepted.
     *
     * @param manager owning manager
     * @param state shared request state
     * @param sequence scope-open coordinate
     * @param nameSupplier deferred immutable scope name
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    InternalDiagScope(
        final InternalDiagLogManager manager,
        final BlockHistory state,
        final long sequence,
        final Supplier<String> nameSupplier
    ) {
        this.manager = Objects.requireNonNull(manager, "manager");
        this.state = Objects.requireNonNull(state, "state");
        this.sequence = sequence;
        this.nameSupplier = Objects.requireNonNull(nameSupplier, "nameSupplier");
    }

    /**
     * Returns the sequence that identifies this scope block in emitted records.
     *
     * @return scope-open sequence used as the stable block coordinate
     */
    @Override
    public long sequence() {
        return sequence;
    }

    /**
     * Marks exceptional completion and supplies the throwable separately from message rendering.
     *
     * @param failure failure ending the scope
     */
    @Override
    public void failure(final Throwable failure) {
        requireOpen();
        if (failed) {
            throw new IllegalStateException("scope failure already reported");
        }
        manager.failScope(
            state,
            sequence,
            nameSupplier,
            Objects.requireNonNull(failure, "failure")
        );
        failed = true;
    }

    /**
     * Applies an explicit change within this scope. Closing the scope restores the saved outer state, including any
     * values shadowed by this change.
     *
     * @param change additions, replacements, and removals owned by this scope
     */
    @Override
    public void changeContext(final DiagContextChange change) {
        requireOpen();
        manager.changeContext(state, sequence, Objects.requireNonNull(change, "change"));
    }

    /**
     * Names the error manager for this scope's records and for the blocks inside it that name none of their own.
     *
     * @param errorManager the scope's error manager
     */
    @Override
    public void setErrorManager(final DiagErrorManager errorManager) {
        requireOpen();
        manager.setErrorManager(state, sequence, errorManager);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        if (closed) {
            manager.reportRepeatedScopeClose(state, sequence, nameSupplier);
            return;
        }
        try {
            manager.closeScope(state, sequence, nameSupplier);
        } finally {
            closed = !state.isScopeActive(sequence);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DiagScope openScope(@Nullable final DiagLevel level, final Supplier<?> name) {
        requireOpen();
        return manager.openNestedScope(state, sequence, level, name, DiagContextChange.empty());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DiagScope openScope(@Nullable final DiagLevel level, final String name, final DiagContextChange change) {
        final String text = InternalDiagLogManager.requireText(name, "scope name");
        requireOpen();
        return manager.openNestedScope(state, sequence, level, () -> text, change);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DiagContextSnapshot capture() {
        requireOpen();
        return manager.capture(state, sequence);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void activate() {
        requireOpen();
        manager.activate(state, sequence);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void flush() {
        requireOpen();
        manager.flush(state, sequence);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void clear() {
        requireOpen();
        manager.clear(state, sequence);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void reset() {
        requireOpen();
        manager.reset(state, sequence);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isActivated() {
        requireOpen();
        return manager.activated(state, sequence);
    }

    /**
     * Rejects operations after scope completion.
     */
    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("diagnostic scope is closed");
        }
    }

}
