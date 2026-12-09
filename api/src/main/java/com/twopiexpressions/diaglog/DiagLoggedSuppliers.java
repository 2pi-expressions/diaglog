// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Scoped invocations for Java functional suppliers.
 */
@FunctionalInterface
@SuppressWarnings({ "try", "PMD.UnusedLocalVariable" }) // The resource's lifetime surrounds the callback.
public interface DiagLoggedSuppliers extends DiagLoggedBody {
    /**
     * Invokes the {@link Runnable} in a scope.
     *
     * @param body callback to invoke once
     */
    default void run(final Runnable body) {
        try (DiagScope scope = open()) {
            body.run();
        }
    }

    /**
     * Invokes the {@link Supplier} in a scope.
     *
     * @param body callback to invoke once
     * @param <R> result type
     *
     * @return callback result
     */
    default <R> R get(final Supplier<? extends R> body) {
        try (DiagScope scope = open()) {
            return body.get();
        }
    }

    /**
     * Invokes the {@link BooleanSupplier} in a scope.
     *
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default boolean getAsBoolean(final BooleanSupplier body) {
        try (DiagScope scope = open()) {
            return body.getAsBoolean();
        }
    }

    /**
     * Invokes the {@link DoubleSupplier} in a scope.
     *
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default double getAsDouble(final DoubleSupplier body) {
        try (DiagScope scope = open()) {
            return body.getAsDouble();
        }
    }

    /**
     * Invokes the {@link IntSupplier} in a scope.
     *
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default int getAsInt(final IntSupplier body) {
        try (DiagScope scope = open()) {
            return body.getAsInt();
        }
    }

    /**
     * Invokes the {@link LongSupplier} in a scope.
     *
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default long getAsLong(final LongSupplier body) {
        try (DiagScope scope = open()) {
            return body.getAsLong();
        }
    }
}
