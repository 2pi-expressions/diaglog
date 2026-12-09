// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Prepares scoped calls with boundary levels selected at run time.
 *
 * @param <C> context supplied when opening a scope through this handle
 */
public interface DiagScopedCallbacks<C> extends DiagScopeOpening<C> {
    /**
     * Prepares a scope around one callback invocation. The scope opens when the callback is invoked.
     *
     * @param level level for both boundaries, or null for the configured policy
     * @param name operation name
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged logged(@Nullable final DiagLevel level, final String name) {
        return () -> openScope(level, name);
    }

    /**
     * Prepares a scope with a deferred name around one callback invocation.
     *
     * @param level level for both boundaries, or null for the configured policy
     * @param name deferred name using immutable captured data
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged logged(@Nullable final DiagLevel level, final Supplier<?> name) {
        return () -> openScope(level, name);
    }

    /**
     * Prepares a scope with context around one callback invocation.
     *
     * @param level level for both boundaries, or null for the configured policy
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged logged(@Nullable final DiagLevel level, final String name, final C context) {
        return () -> openScope(level, name, context);
    }

    /**
     * Prepares a scope with a formatted name around one callback invocation.
     *
     * @param level level for both boundaries, or null for the configured policy
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged logged(
        @Nullable final DiagLevel level, final String template, final Object... arguments
    ) {
        return logged(level, DiagMessageArguments.formatted(template, arguments));
    }
}
