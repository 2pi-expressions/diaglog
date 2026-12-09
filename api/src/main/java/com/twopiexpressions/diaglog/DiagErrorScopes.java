// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.Supplier;

/**
 * Error-level scope boundaries and scoped invocations.
 *
 * @param <C> context supplied when opening a scope through this handle
 */
public interface DiagErrorScopes<C> extends DiagScopedCallbacks<C> {
    /**
     * Opens a scope whose boundaries are written at ERROR.
     *
     * @param name operation name
     *
     * @return scope to close on this thread
     */
    default DiagScope openErrorScope(final String name) {
        return openScope(DiagLevel.ERROR, name);
    }

    /**
     * Opens a scope whose boundaries are written at ERROR.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scope to close on this thread
     */
    default DiagScope openErrorScope(final Supplier<?> name) {
        return openScope(DiagLevel.ERROR, name);
    }

    /**
     * Opens a scope whose boundaries are written at ERROR.
     *
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scope to close on this thread
     */
    default DiagScope openErrorScope(final String name, final C context) {
        return openScope(DiagLevel.ERROR, name, context);
    }

    /**
     * Opens a scope whose boundaries are written at ERROR.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scope to close on this thread
     */
    default DiagScope openErrorScope(final String template, final Object... arguments) {
        return openScope(DiagLevel.ERROR, template, arguments);
    }

    /**
     * Prepares a callback scope whose boundaries are written at ERROR.
     *
     * @param name operation name
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedError(final String name) {
        return logged(DiagLevel.ERROR, name);
    }

    /**
     * Prepares a callback scope whose boundaries are written at ERROR.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedError(final Supplier<?> name) {
        return logged(DiagLevel.ERROR, name);
    }

    /**
     * Prepares a callback scope whose boundaries are written at ERROR.
     *
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedError(final String name, final C context) {
        return logged(DiagLevel.ERROR, name, context);
    }

    /**
     * Prepares a callback scope whose boundaries are written at ERROR.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedError(final String template, final Object... arguments) {
        return logged(DiagLevel.ERROR, template, arguments);
    }

    /**
     * Runs the callback within a ERROR boundary scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     */
    default void loggedError(final String name, final Runnable body) {
        loggedError(name).run(body);
    }

    /**
     * Runs the callback within a ERROR boundary scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     * @param <R> result type
     *
     * @return callback result
     */
    default <R> R loggedError(final String name, final Supplier<? extends R> body) {
        return loggedError(name).get(body);
    }
}
