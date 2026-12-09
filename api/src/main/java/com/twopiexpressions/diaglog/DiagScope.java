// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import org.jspecify.annotations.Nullable;

/**
 * A diagnostic block. An outermost block has the same operations as a nested block.
 *
 * <p>Close restores the exact enclosing context. Closing alone does not report an exception thrown by the
 * application. Use {@link #failure(Throwable)} to report exceptional completion.</p>
 */
public interface DiagScope extends DiagScopes<DiagContextChange>, AutoCloseable {
    /**
     * Stable opening prefix used to identify named scopes in text recordings.
     */
    String OPENING_MESSAGE_PREFIX = "scope opened: ";

    /**
     * Returns the sequence that identifies this scope block in emitted records.
     *
     * @return scope-open sequence used as the stable block coordinate
     */
    long sequence();

    /**
     * Opens a named nested scope.
     *
     * @param level level for both boundaries, or null for the configured policy
     * @param name operation name
     *
     * @return scope to close on this thread
     */
    @Override
    default DiagScope openScope(@Nullable final DiagLevel level, final String name) {
        return openScope(level, name, DiagContextChange.empty());
    }

    /**
     * Opens a nested block whose explicit change is applied to the context stack.
     *
     * @param name operation/block name
     * @param change additions, replacements, and removals owned by the block
     *
     * @return nested scope lifecycle
     */
    default DiagScope openScope(final String name, final DiagContextChange change) {
        return openScope(null, name, change);
    }

    /**
     * Runs a callback within a nested block with the given context change.
     *
     * @param name operation name
     * @param change additions, replacements, and removals owned by the block
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged logged(final String name, final DiagContextChange change) {
        return logged(null, name, change);
    }

    /**
     * Captures the current live block for deliberate use by a later callback or another thread.
     *
     * @return immutable snapshot of the active block
     */
    DiagContextSnapshot capture();

    /**
     * Flushes this block and its nested history and makes their subsequent records pass through.
     */
    void activate();

    /**
     * Flushes retained history within this block without changing activation.
     */
    void flush();

    /**
     * Discards ordinary retained history within this block without changing activation.
     */
    void clear();

    /**
     * Discards ordinary retained history and resets this block’s local activation.
     */
    void reset();

    /**
     * Tests whether this block is in pass-through mode.
     *
     * @return whether this block is activated directly or from an outer block
     */
    boolean isActivated();

    /**
     * Marks exceptional completion and supplies the throwable separately from message rendering.
     *
     * @param failure failure ending the scope
     */
    void failure(Throwable failure);

    /**
     * Applies an explicit change within this scope. Closing the scope restores the saved outer state, including any
     * values shadowed by this change.
     *
     * @param change additions, replacements, and removals owned by this scope
     */
    void changeContext(DiagContextChange change);

    /**
     * Names the error manager that receives the destination's failures for this scope's records and for the blocks
     * opened inside it that name none of their own, in place of the one this scope inherited.
     *
     * @param manager the scope's error manager
     */
    void setErrorManager(DiagErrorManager manager);

    /**
     * Ends the scope and restores the saved outer context. A preceding {@link #failure(Throwable)} is already the
     * scope's externally visible failure. An actual closing record follows when scope boundaries are enabled
     * for the scope or in the logging configuration.
     */
    @Override
    void close();
}
