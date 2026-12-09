// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.Supplier;

/**
 * Warn-level scope boundaries and scoped invocations.
 *
 * @param <C> context supplied when opening a scope through this handle
 */
public interface DiagWarnScopes<C> extends DiagScopedCallbacks<C> {
    /**
     * Opens a scope whose boundaries are written at WARN.
     *
     * @param name operation name
     *
     * @return scope to close on this thread
     */
    default DiagScope openWarnScope(final String name) {
        return openScope(DiagLevel.WARN, name);
    }

    /**
     * Opens a scope whose boundaries are written at WARN.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scope to close on this thread
     */
    default DiagScope openWarnScope(final Supplier<?> name) {
        return openScope(DiagLevel.WARN, name);
    }

    /**
     * Opens a scope whose boundaries are written at WARN.
     *
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scope to close on this thread
     */
    default DiagScope openWarnScope(final String name, final C context) {
        return openScope(DiagLevel.WARN, name, context);
    }

    /**
     * Opens a scope whose boundaries are written at WARN.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scope to close on this thread
     */
    default DiagScope openWarnScope(final String template, final Object... arguments) {
        return openScope(DiagLevel.WARN, template, arguments);
    }

    /**
     * Prepares a callback scope whose boundaries are written at WARN.
     *
     * @param name operation name
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedWarn(final String name) {
        return logged(DiagLevel.WARN, name);
    }

    /**
     * Prepares a callback scope whose boundaries are written at WARN.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedWarn(final Supplier<?> name) {
        return logged(DiagLevel.WARN, name);
    }

    /**
     * Prepares a callback scope whose boundaries are written at WARN.
     *
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedWarn(final String name, final C context) {
        return logged(DiagLevel.WARN, name, context);
    }

    /**
     * Prepares a callback scope whose boundaries are written at WARN.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedWarn(final String template, final Object... arguments) {
        return logged(DiagLevel.WARN, template, arguments);
    }

    /**
     * Runs the callback within a WARN boundary scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     */
    default void loggedWarn(final String name, final Runnable body) {
        loggedWarn(name).run(body);
    }

    /**
     * Runs the callback within a WARN boundary scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     * @param <R> result type
     *
     * @return callback result
     */
    default <R> R loggedWarn(final String name, final Supplier<? extends R> body) {
        return loggedWarn(name).get(body);
    }
}
