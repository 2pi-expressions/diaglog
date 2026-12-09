// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.DoubleToIntFunction;
import java.util.function.DoubleToLongFunction;
import java.util.function.IntToDoubleFunction;
import java.util.function.IntToLongFunction;
import java.util.function.LongToDoubleFunction;
import java.util.function.LongToIntFunction;

/**
 * Scoped invocations for conversions between primitive types.
 */
@FunctionalInterface
@SuppressWarnings({ "try", "PMD.UnusedLocalVariable" }) // The resource's lifetime surrounds the callback.
public interface DiagLoggedPrimitiveConversions extends DiagLoggedBody {
    /**
     * Invokes the {@link DoubleToIntFunction} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default int applyDoubleAsInt(final double value, final DoubleToIntFunction body) {
        try (DiagScope scope = open()) {
            return body.applyAsInt(value);
        }
    }

    /**
     * Invokes the {@link DoubleToLongFunction} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default long applyDoubleAsLong(final double value, final DoubleToLongFunction body) {
        try (DiagScope scope = open()) {
            return body.applyAsLong(value);
        }
    }

    /**
     * Invokes the {@link IntToDoubleFunction} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default double applyIntAsDouble(final int value, final IntToDoubleFunction body) {
        try (DiagScope scope = open()) {
            return body.applyAsDouble(value);
        }
    }

    /**
     * Invokes the {@link IntToLongFunction} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default long applyIntAsLong(final int value, final IntToLongFunction body) {
        try (DiagScope scope = open()) {
            return body.applyAsLong(value);
        }
    }

    /**
     * Invokes the {@link LongToDoubleFunction} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default double applyLongAsDouble(final long value, final LongToDoubleFunction body) {
        try (DiagScope scope = open()) {
            return body.applyAsDouble(value);
        }
    }

    /**
     * Invokes the {@link LongToIntFunction} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default int applyLongAsInt(final long value, final LongToIntFunction body) {
        try (DiagScope scope = open()) {
            return body.applyAsInt(value);
        }
    }
}
