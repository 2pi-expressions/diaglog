// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.Supplier;

/**
 * Debug-level scope boundaries and scoped invocations.
 *
 * @param <C> context supplied when opening a scope through this handle
 */
public interface DiagDebugScopes<C> extends DiagScopedCallbacks<C> {
    /**
     * Opens a scope whose boundaries are written at DEBUG.
     *
     * @param name operation name
     *
     * @return scope to close on this thread
     */
    default DiagScope openDebugScope(final String name) {
        return openScope(DiagLevel.DEBUG, name);
    }

    /**
     * Opens a scope whose boundaries are written at DEBUG.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scope to close on this thread
     */
    default DiagScope openDebugScope(final Supplier<?> name) {
        return openScope(DiagLevel.DEBUG, name);
    }

    /**
     * Opens a scope whose boundaries are written at DEBUG.
     *
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scope to close on this thread
     */
    default DiagScope openDebugScope(final String name, final C context) {
        return openScope(DiagLevel.DEBUG, name, context);
    }

    /**
     * Opens a scope whose boundaries are written at DEBUG.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scope to close on this thread
     */
    default DiagScope openDebugScope(final String template, final Object... arguments) {
        return openScope(DiagLevel.DEBUG, template, arguments);
    }

    /**
     * Prepares a callback scope whose boundaries are written at DEBUG.
     *
     * @param name operation name
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedDebug(final String name) {
        return logged(DiagLevel.DEBUG, name);
    }

    /**
     * Prepares a callback scope whose boundaries are written at DEBUG.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedDebug(final Supplier<?> name) {
        return logged(DiagLevel.DEBUG, name);
    }

    /**
     * Prepares a callback scope whose boundaries are written at DEBUG.
     *
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedDebug(final String name, final C context) {
        return logged(DiagLevel.DEBUG, name, context);
    }

    /**
     * Prepares a callback scope whose boundaries are written at DEBUG.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedDebug(final String template, final Object... arguments) {
        return logged(DiagLevel.DEBUG, template, arguments);
    }

    /**
     * Runs the callback within a DEBUG boundary scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     */
    default void loggedDebug(final String name, final Runnable body) {
        loggedDebug(name).run(body);
    }

    /**
     * Runs the callback within a DEBUG boundary scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     * @param <R> result type
     *
     * @return callback result
     */
    default <R> R loggedDebug(final String name, final Supplier<? extends R> body) {
        return loggedDebug(name).get(body);
    }
}
