// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.Supplier;

/**
 * Trace-level scope boundaries and scoped invocations.
 *
 * @param <C> context supplied when opening a scope through this handle
 */
public interface DiagTraceScopes<C> extends DiagScopedCallbacks<C> {
    /**
     * Opens a scope whose boundaries are written at TRACE.
     *
     * @param name operation name
     *
     * @return scope to close on this thread
     */
    default DiagScope openTraceScope(final String name) {
        return openScope(DiagLevel.TRACE, name);
    }

    /**
     * Opens a scope whose boundaries are written at TRACE.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scope to close on this thread
     */
    default DiagScope openTraceScope(final Supplier<?> name) {
        return openScope(DiagLevel.TRACE, name);
    }

    /**
     * Opens a scope whose boundaries are written at TRACE.
     *
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scope to close on this thread
     */
    default DiagScope openTraceScope(final String name, final C context) {
        return openScope(DiagLevel.TRACE, name, context);
    }

    /**
     * Opens a scope whose boundaries are written at TRACE.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scope to close on this thread
     */
    default DiagScope openTraceScope(final String template, final Object... arguments) {
        return openScope(DiagLevel.TRACE, template, arguments);
    }

    /**
     * Prepares a callback scope whose boundaries are written at TRACE.
     *
     * @param name operation name
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedTrace(final String name) {
        return logged(DiagLevel.TRACE, name);
    }

    /**
     * Prepares a callback scope whose boundaries are written at TRACE.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedTrace(final Supplier<?> name) {
        return logged(DiagLevel.TRACE, name);
    }

    /**
     * Prepares a callback scope whose boundaries are written at TRACE.
     *
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedTrace(final String name, final C context) {
        return logged(DiagLevel.TRACE, name, context);
    }

    /**
     * Prepares a callback scope whose boundaries are written at TRACE.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged loggedTrace(final String template, final Object... arguments) {
        return logged(DiagLevel.TRACE, template, arguments);
    }

    /**
     * Runs the callback within a TRACE boundary scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     */
    default void loggedTrace(final String name, final Runnable body) {
        loggedTrace(name).run(body);
    }

    /**
     * Runs the callback within a TRACE boundary scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     * @param <R> result type
     *
     * @return callback result
     */
    default <R> R loggedTrace(final String name, final Supplier<? extends R> body) {
        return loggedTrace(name).get(body);
    }
}
