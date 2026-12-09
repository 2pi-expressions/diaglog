// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jspecify.annotations.Nullable;

/**
 * Correlates synchronous provider writes with the original DiagLog record.
 */
@PackageAccess(
    reason = "The delivery sinks and optional-provider capture implementation use the same forwarding state."
)
final class ProviderForwarding {
    /**
     * Current synchronous write on this producer thread.
     */
    private static final ThreadLocal<DiagRecord> CURRENT = new ThreadLocal<>();

    /**
     * Fast path for runtimes with no optional capture wrapper installed.
     */
    private static final AtomicBoolean ENABLED = new AtomicBoolean();

    /**
     * Prevents instances of the process forwarding utility.
     */
    private ProviderForwarding() {
    }

    /**
     * Enables producer-thread attribution before installing the capture wrapper.
     */
    @PackageAccess(reason = "Only the manager can create the capture hook that requires forwarding attribution.")
    static void enable() {
        ENABLED.set(true);
    }

    /**
     * Forwards one record within its original provider attribution.
     *
     * @param record original event
     * @param emission synchronous provider dispatch
     */
    @PackageAccess(
        reason = "Every destination that calls a logging library needs to preserve the same correlation."
    )
    static void write(final DiagRecord record, final Runnable emission) {
        if (!ENABLED.get()) {
            emission.run();
            return;
        }
        final DiagRecord outer = CURRENT.get();
        CURRENT.set(record);
        try {
            emission.run();
        } finally {
            if (outer == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(outer);
            }
        }
    }

    /**
     * Reads the selected event when the current provider is forwarding it synchronously.
     *
     * @param category provider logger category
     *
     * @return selected DiagLog record or null for a third-party event
     */
    @PackageAccess(reason = "Native provider capture reuses the selected record without exposing forwarding state.")
    static @Nullable DiagRecord record(final String category) {
        final DiagRecord current = CURRENT.get();
        return current != null && DiagProviderCapture.lineText(current.category()).equals(category) ? current : null;
    }
}
