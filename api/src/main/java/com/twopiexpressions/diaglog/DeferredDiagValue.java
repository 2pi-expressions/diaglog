// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Objects;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Context value computed by an application supplier the first time a destination reads it.
 *
 * <p>The supplier runs at most once; its result is captured as an eagerly supplied value would be and then kept. Two
 * deferred values are equal only when they are the same object, so comparing context never runs a supplier.</p>
 */
@PackageAccess(
    reason = "DiagContext creates deferred values for its lazy entries; public access would let callers bypass the "
    + "capture rule."
)
final class DeferredDiagValue implements DiagValue {
    /**
     * Application supplier, until it has run.
     */
    private @Nullable Supplier<?> source;

    /**
     * Captured result, or {@code null} before the supplier has run.
     */
    @SuppressWarnings("PMD.AvoidUsingVolatile") // Publishes the captured value to readers outside the monitor.
    private volatile @Nullable DiagValue value;

    /**
     * Retains the supplier without running it.
     *
     * @param source application supplier of the value
     */
    @PackageAccess(reason = "Only DiagContext creates deferred entries.")
    DeferredDiagValue(final Supplier<?> source) {
        this.source = Objects.requireNonNull(source, "value");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Kind getKind() {
        return resolved().getKind();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public @Nullable Object toNativeValue() {
        return resolved().toNativeValue();
    }

    /**
     * Returns the stable provider projection, running the supplier if it has not run yet.
     *
     * @return the captured value's text
     */
    @Override
    public String toString() {
        return toLogString();
    }

    /**
     * Runs the supplier on first use and keeps its captured result.
     *
     * @return captured value
     */
    // Do not retain application references after the value is captured.
    @SuppressWarnings({ "PMD.NullAssignment", "PMD.AvoidSynchronizedStatement" })
    private DiagValue resolved() {
        final DiagValue existing = value;
        if (existing != null) return existing;
        synchronized (this) {
            final DiagValue captured = value;
            if (captured != null) return captured;
            final DiagValue result = DiagCallbackValues.captureSupplied(Objects.requireNonNull(source, "source"));
            source = null;
            value = result;
            return result;
        }
    }
}
