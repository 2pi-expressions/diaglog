// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.Supplier;

/**
 * Fatal-level scope boundaries and scoped invocations.
 *
 * @param <C> context supplied when opening a scope through this handle
 */
public interface DiagFatalScopes<C> extends DiagScopedCallbacks<C> {
    /**
     * Opens a scope whose boundaries are written at FATAL.
     *
     * @param name operation name
     *
     * @return scope to close on this thread
     */
    default DiagScope openFatalScope(final String name) {
        return openScope(DiagLevel.FATAL, name);
    }

    /**
     * Opens a scope whose boundaries are written at FATAL.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scope to close on this thread
     */
    default DiagScope openFatalScope(final Supplier<?> name) {
        return openScope(DiagLevel.FATAL, name);
    }

    /**
     * Opens a scope whose boundaries are written at FATAL.
     *
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scope to close on this thread
     */
    default DiagScope openFatalScope(final String name, final C context) {
        return openScope(DiagLevel.FATAL, name, context);
    }

    /**
     * Opens a scope whose boundaries are written at FATAL.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scope to close on this thread
     */
    default DiagScope openFatalScope(final String template, final Object... arguments) {
        return openScope(DiagLevel.FATAL, template, arguments);
    }

    /**
     * Prepares a callback scope whose boundaries are written at FATAL.
     *
     * @param name operation name
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedFatal(final String name) {
        return logged(DiagLevel.FATAL, name);
    }

    /**
     * Prepares a callback scope whose boundaries are written at FATAL.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedFatal(final Supplier<?> name) {
        return logged(DiagLevel.FATAL, name);
    }

    /**
     * Prepares a callback scope whose boundaries are written at FATAL.
     *
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedFatal(final String name, final C context) {
        return logged(DiagLevel.FATAL, name, context);
    }

    /**
     * Prepares a callback scope whose boundaries are written at FATAL.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedFatal(final String template, final Object... arguments) {
        return logged(DiagLevel.FATAL, template, arguments);
    }

    /**
     * Runs the callback within a FATAL boundary scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     */
    default void loggedFatal(final String name, final Runnable body) {
        loggedFatal(name).run(body);
    }

    /**
     * Runs the callback within a FATAL boundary scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     * @param <R> result type
     *
     * @return callback result
     */
    default <R> R loggedFatal(final String name, final Supplier<? extends R> body) {
        return loggedFatal(name).get(body);
    }
}
