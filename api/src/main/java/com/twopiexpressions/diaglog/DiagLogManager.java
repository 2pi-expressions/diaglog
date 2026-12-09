// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.time.Clock;
import org.jspecify.annotations.Nullable;

/**
 * Owns diagnostic categories, one event sequence space, and operations bound to the current thread.
 */
public interface DiagLogManager extends DiagScopes<DiagContext> {
    /**
     * Creates a manager with an explicit sink and the UTC system clock.
     *
     * @param configuration retention and delivery policy
     * @param sink destination for selected events
     *
     * @return manager ready to create loggers
     */
    static DiagLogManager create(final DiagLoggingConfiguration configuration, final DiagSink sink) {
        return create(configuration, sink, Clock.systemUTC());
    }

    /**
     * Creates a manager with an explicit sink and original-event clock.
     *
     * @param configuration retention and delivery policy
     * @param sink destination for selected events
     * @param clock original-event clock
     *
     * @return manager ready to create loggers
     */
    static DiagLogManager create(final DiagLoggingConfiguration configuration, final DiagSink sink, final Clock clock) {
        return RuntimeRegistration.provider().create(configuration, sink, clock);
    }

    /**
     * Creates a category named for a class.
     *
     * @param owner class providing the logger category
     *
     * @return logger for this manager
     */
    DiagLogger logger(Class<?> owner);

    /**
     * Creates a logger for a stable named category.
     *
     * @param category nonblank category name
     *
     * @return logger for this manager
     */
    DiagLogger logger(String category);

    /**
     * Opens a named diagnostic block on the calling thread.
     *
     * @param name operation or block name
     * @param context context to add to this block
     *
     * @return block to close on the opening thread
     */
    default DiagScope openScope(final String name, final DiagContext context) {
        return openScope(null, name, context);
    }

    /**
     * Opens a named diagnostic block with empty context additions.
     *
     * @param level level for both boundaries, or null for the configured policy
     * @param name operation name
     *
     * @return scope to close on this thread
     */
    @Override
    default DiagScope openScope(@Nullable final DiagLevel level, final String name) {
        return openScope(level, name, DiagContext.empty());
    }

    /**
     * Prepares a named callback scope with local context.
     *
     * @param name operation name
     * @param context context to add to this block
     *
     * @return scoped invocation for a Java functional interface
     */
    default DiagLogged logged(final String name, final DiagContext context) {
        return logged(null, name, context);
    }

    /**
     * Creates a synchronous hook for code that logs through the application's selected provider.
     *
     * @return capture hook bound to this manager
     */
    DiagProviderCapture providerCapture();
}
