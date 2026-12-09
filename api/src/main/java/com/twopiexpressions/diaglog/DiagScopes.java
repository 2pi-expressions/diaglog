// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Scope opening and scoped callbacks shared by managers, loggers and scope handles.
 *
 * @param <C> context supplied when opening a scope through this handle
 */
@SuppressWarnings("InconsistentOverloads") // A dynamic level leads, as it does in openScope and log.
public interface DiagScopes<C> extends
    DiagFinestScopes<C>,
    DiagTraceScopes<C>,
    DiagDebugScopes<C>,
    DiagConfigScopes<C>,
    DiagInfoScopes<C>,
    DiagWarnScopes<C>,
    DiagErrorScopes<C>,
    DiagFatalScopes<C>
{
    /**
     * Prepares a named callback scope with the configured boundary policy.
     *
     * @param name operation name
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged logged(final String name) {
        return logged((DiagLevel) null, name);
    }

    /**
     * Prepares a callback scope with a deferred name and the configured boundary policy.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged logged(final Supplier<?> name) {
        return logged((DiagLevel) null, name);
    }

    /**
     * Prepares a callback scope with a formatted name and the configured boundary policy.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged logged(final String template, final Object... arguments) {
        return logged(null, template, arguments);
    }

    /**
     * Runs a callback within a named scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     */
    default void logged(final String name, final Runnable body) {
        logged(null, name).run(body);
    }

    /**
     * Runs a callback within a named scope.
     *
     * @param name operation name
     * @param body callback to invoke once
     * @param <R> result type
     *
     * @return callback result
     */
    default <R> R logged(final String name, final Supplier<? extends R> body) {
        return logged(null, name).get(body);
    }

    /**
     * Runs a callback within a named scope.
     *
     * @param level level for both boundaries, or null for the configured policy
     * @param name operation name
     * @param body callback to invoke once
     */
    default void logged(@Nullable final DiagLevel level, final String name, final Runnable body) {
        logged(level, name).run(body);
    }

    /**
     * Runs a callback within a named scope.
     *
     * @param level level for both boundaries, or null for the configured policy
     * @param name operation name
     * @param body callback to invoke once
     * @param <R> result type
     *
     * @return callback result
     */
    default <R> R logged(@Nullable final DiagLevel level, final String name, final Supplier<? extends R> body) {
        return logged(level, name).get(body);
    }
}
