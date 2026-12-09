// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Objects;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Preserves events when user-defined diagnostic conversion raises an ordinary exception.
 */
@PackageAccess(reason = "The context, formatting and runtime boundaries share the same callback failure marker.")
final class DiagCallbackValues {
    /**
     * Prevents instances of the diagnostic conversion policy.
     */
    private DiagCallbackValues() {
    }

    /**
     * Captures a value used to submit a log event. User renderers can fail without suppressing the event.
     *
     * @param value source diagnostic value
     *
     * @return captured value, or an omission marker for a failed user callback
     */
    // Application callbacks can wrap checked code.
    @PackageAccess(reason = "Context and deferred template submission share the tolerant diagnostic capture path.")
    static DiagValue capture(@Nullable final Object value) {
        return DiagValueFactory.capture(value, /* tolerateCallbacks= */ true);
    }

    /**
     * Captures the result of a deferred context value's supplier, keeping a failed supplier's event.
     *
     * @param source application supplier of the value
     *
     * @return captured value, or a marker when the supplier failed
     */
    @PackageAccess(reason = "A deferred context value resolves through the same tolerant capture as an eager one.")
    static DiagValue captureSupplied(final Supplier<?> source) {
        return recover(() -> capture(source.get()));
    }

    /**
     * Applies a snapshot or explicit writing contract, leaving other values to ordinary traversal.
     *
     * @param value caller value that may have a custom logging contract
     * @param tolerateCallbacks whether to replace an ordinary callback failure
     *
     * @return captured value, or null when ordinary traversal should continue
     */
    @PackageAccess(reason = "The structural value factory delegates application callback policy to this helper.")
    static @Nullable DiagValue captureUserValue(final Object value, final boolean tolerateCallbacks) {
        if (value instanceof LoggableSnapshotSource source) {
            return tolerateCallbacks ? recover(() -> snapshot(source)) : snapshot(source);
        }
        if (value instanceof Loggable loggable) {
            return (
                tolerateCallbacks ? recover(() -> DiagValueCapture.capture(loggable))
                : DiagValueCapture.capture(loggable)
            );
        }
        return null;
    }

    /**
     * Detaches one snapshot and observes its explicit omission policy.
     *
     * @param source object producing its own detached representation
     *
     * @return captured diagnostic snapshot
     */
    private static DiagValue snapshot(final LoggableSnapshotSource source) {
        final Loggable value = Objects.requireNonNull(source.snapshotForLogging(), "loggable snapshot");
        return (
            value instanceof OmittedLoggable
            ? DiagValueFactory.capture(value, /* tolerateCallbacks= */ false)
            : DiagValueCapture.capture(value)
        );
    }

    /**
     * Limits recovery to one application-owned writer or snapshot call.
     *
     * @param source diagnostic representation callback
     *
     * @return diagnostic value or one safe marker
     */
    // User adapters can propagate checked failures.
    @SuppressWarnings({ "PMD.AvoidCatchingGenericException", "CatchingUnchecked" })
    private static DiagValue recover(final Supplier<DiagValue> source) {
        try {
            return source.get();
        } catch (final Exception failure) {
            return DiagValue.text(failureMarker(failure));
        }
    }

    /**
     * Reports the exception type without copying detail or invoking a custom exception renderer.
     *
     * @param failure ordinary callback exception
     *
     * @return safe diagnostic replacement value
     */
    @PackageAccess(reason = "Logging submission and deferred rendering use the same redacted marker.")
    static String failureMarker(final Exception failure) {
        return "<<logging callback failed: " + failure.getClass().getName() + ">>";
    }
}
