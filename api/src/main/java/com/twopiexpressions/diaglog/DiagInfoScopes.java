// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.Supplier;

/**
 * Info-level scope boundaries and scoped invocations.
 *
 * @param <C> context supplied when opening a scope through this handle
 */
public interface DiagInfoScopes<C> extends DiagScopedCallbacks<C> {
    /**
     * Opens a scope whose boundaries are written at INFO.
     *
     * @param name operation name
     *
     * @return scope to close on this thread
     */
    default DiagScope openInfoScope(final String name) {
        return openScope(DiagLevel.INFO, name);
    }

    /**
     * Opens a scope whose boundaries are written at INFO.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scope to close on this thread
     */
    default DiagScope openInfoScope(final Supplier<?> name) {
        return openScope(DiagLevel.INFO, name);
    }

    /**
     * Opens a scope whose boundaries are written at INFO.
     *
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scope to close on this thread
     */
    default DiagScope openInfoScope(final String name, final C context) {
        return openScope(DiagLevel.INFO, name, context);
    }

    /**
     * Opens a scope whose boundaries are written at INFO.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scope to close on this thread
     */
    default DiagScope openInfoScope(final String template, final Object... arguments) {
        return openScope(DiagLevel.INFO, template, arguments);
    }

    /**
     * Prepares a callback scope whose boundaries are written at INFO.
     *
     * @param name operation name
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedInfo(final String name) {
        return logged(DiagLevel.INFO, name);
    }

    /**
     * Prepares a callback scope whose boundaries are written at INFO.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedInfo(final Supplier<?> name) {
        return logged(DiagLevel.INFO, name);
    }

    /**
     * Prepares a callback scope whose boundaries are written at INFO.
     *
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedInfo(final String name, final C context) {
        return logged(DiagLevel.INFO, name, context);
    }

    /**
     * Prepares a callback scope whose boundaries are written at INFO.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedInfo(final String template, final Object... arguments) {
        return logged(DiagLevel.INFO, template, arguments);
    }

    /**
     * Runs the callback within a INFO boundary scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     */
    default void loggedInfo(final String name, final Runnable body) {
        loggedInfo(name).run(body);
    }

    /**
     * Runs the callback within a INFO boundary scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     * @param <R> result type
     *
     * @return callback result
     */
    default <R> R loggedInfo(final String name, final Supplier<? extends R> body) {
        return loggedInfo(name).get(body);
    }
}
