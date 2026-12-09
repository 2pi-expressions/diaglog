// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.Supplier;

/**
 * Finest-level scope boundaries and scoped invocations.
 *
 * @param <C> context supplied when opening a scope through this handle
 */
public interface DiagFinestScopes<C> extends DiagScopedCallbacks<C> {
    /**
     * Opens a scope whose boundaries are written at FINEST.
     *
     * @param name operation name
     *
     * @return scope to close on this thread
     */
    default DiagScope openFinestScope(final String name) {
        return openScope(DiagLevel.FINEST, name);
    }

    /**
     * Opens a scope whose boundaries are written at FINEST.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scope to close on this thread
     */
    default DiagScope openFinestScope(final Supplier<?> name) {
        return openScope(DiagLevel.FINEST, name);
    }

    /**
     * Opens a scope whose boundaries are written at FINEST.
     *
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scope to close on this thread
     */
    default DiagScope openFinestScope(final String name, final C context) {
        return openScope(DiagLevel.FINEST, name, context);
    }

    /**
     * Opens a scope whose boundaries are written at FINEST.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scope to close on this thread
     */
    default DiagScope openFinestScope(final String template, final Object... arguments) {
        return openScope(DiagLevel.FINEST, template, arguments);
    }

    /**
     * Prepares a callback scope whose boundaries are written at FINEST.
     *
     * @param name operation name
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedFinest(final String name) {
        return logged(DiagLevel.FINEST, name);
    }

    /**
     * Prepares a callback scope whose boundaries are written at FINEST.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedFinest(final Supplier<?> name) {
        return logged(DiagLevel.FINEST, name);
    }

    /**
     * Prepares a callback scope whose boundaries are written at FINEST.
     *
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedFinest(final String name, final C context) {
        return logged(DiagLevel.FINEST, name, context);
    }

    /**
     * Prepares a callback scope whose boundaries are written at FINEST.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedFinest(final String template, final Object... arguments) {
        return logged(DiagLevel.FINEST, template, arguments);
    }

    /**
     * Runs the callback within a FINEST boundary scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     */
    default void loggedFinest(final String name, final Runnable body) {
        loggedFinest(name).run(body);
    }

    /**
     * Runs the callback within a FINEST boundary scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     * @param <R> result type
     *
     * @return callback result
     */
    default <R> R loggedFinest(final String name, final Supplier<? extends R> body) {
        return loggedFinest(name).get(body);
    }
}
