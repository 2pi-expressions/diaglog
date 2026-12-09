// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Opens named diagnostic scopes, optionally delivering their actual opening and closing at a specified level.
 *
 * <p>An explicit level selects the boundaries independently of DiagLog's retention and activation thresholds.
 * The boundaries still depend on the destination accepting that level. Neither boundary activates the block
 * or changes how its ordinary diagnostic messages are handled.</p>
 *
 * @param <C> context supplied when opening a scope through this handle
 */
@SuppressWarnings("InconsistentOverloads") // A dynamic level leads, as it does in log.
public interface DiagScopeOpening<C> {
    /**
     * Opens a scope using the configured boundary policy.
     *
     * @param name operation name
     *
     * @return scope to close on this thread
     */
    default DiagScope openScope(final String name) {
        return openScope(null, name);
    }

    /**
     * Opens a scope with a name evaluated on delivery or by a configured profiler.
     *
     * @param name deferred name using immutable captured data
     *
     * @return scope to close on this thread
     */
    default DiagScope openScope(final Supplier<?> name) {
        return openScope(null, name);
    }

    /**
     * Opens a scope with a name formatted on delivery or by a configured profiler.
     *
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scope to close on this thread
     */
    default DiagScope openScope(final String template, final Object... arguments) {
        return openScope(null, template, arguments);
    }

    /**
     * Opens a scope with the given boundary level.
     *
     * @param level level for both boundaries, or null for the configured policy
     * @param name operation name
     *
     * @return scope to close on this thread
     */
    default DiagScope openScope(@Nullable final DiagLevel level, final String name) {
        return openScope(level, DiagMessageArguments.fixed(name));
    }

    /**
     * Opens a scope whose name supplier may return text or another object, such as a {@link Loggable}, which is
     * rendered as a template argument would be. The name is evaluated on delivery or by a configured profiler.
     *
     * @param level level for both boundaries, or null for the configured policy
     * @param name deferred name using immutable captured data
     *
     * @return scope to close on this thread
     */
    DiagScope openScope(@Nullable DiagLevel level, Supplier<?> name);

    /**
     * Opens a scope with a name formatted on delivery or by a configured profiler.
     *
     * @param level level for both boundaries, or null for the configured policy
     * @param template name with {@code {}} placeholders
     * @param arguments values captured for the placeholders
     *
     * @return scope to close on this thread
     */
    default DiagScope openScope(@Nullable final DiagLevel level, final String template, final Object... arguments) {
        return openScope(level, DiagMessageArguments.formatted(template, arguments));
    }

    /**
     * Opens a scope with context supplied by the caller.
     *
     * @param level level for both boundaries, or null for the configured policy
     * @param name operation name
     * @param context context owned by this scope
     *
     * @return scope to close on this thread
     */
    DiagScope openScope(@Nullable DiagLevel level, String name, C context);
}
