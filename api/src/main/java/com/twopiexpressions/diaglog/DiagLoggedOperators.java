// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.BinaryOperator;
import java.util.function.DoubleBinaryOperator;
import java.util.function.DoubleUnaryOperator;
import java.util.function.IntBinaryOperator;
import java.util.function.IntUnaryOperator;
import java.util.function.LongBinaryOperator;
import java.util.function.LongUnaryOperator;
import java.util.function.UnaryOperator;

/**
 * Scoped invocations for Java functional operators.
 */
@FunctionalInterface
@SuppressWarnings({ "try", "PMD.UnusedLocalVariable" }) // The resource's lifetime surrounds the callback.
public interface DiagLoggedOperators extends DiagLoggedBody {
    /**
     * Invokes the {@link UnaryOperator} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     * @param <T> input and result type
     *
     * @return callback result
     */
    default <T> T applyUnary(final T value, final UnaryOperator<T> body) {
        try (DiagScope scope = open()) {
            return body.apply(value);
        }
    }

    /**
     * Invokes the {@link BinaryOperator} in a scope.
     *
     * @param left callback first input
     * @param right callback second input
     * @param body callback to invoke once
     * @param <T> input and result type
     *
     * @return callback result
     */
    default <T> T applyBinary(final T left, final T right, final BinaryOperator<T> body) {
        try (DiagScope scope = open()) {
            return body.apply(left, right);
        }
    }

    /**
     * Invokes the {@link DoubleUnaryOperator} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default double applyDoubleAsDouble(final double value, final DoubleUnaryOperator body) {
        try (DiagScope scope = open()) {
            return body.applyAsDouble(value);
        }
    }

    /**
     * Invokes the {@link DoubleBinaryOperator} in a scope.
     *
     * @param left callback first input
     * @param right callback second input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default double applyDoubleAsDouble(final double left, final double right, final DoubleBinaryOperator body) {
        try (DiagScope scope = open()) {
            return body.applyAsDouble(left, right);
        }
    }

    /**
     * Invokes the {@link IntUnaryOperator} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default int applyIntAsInt(final int value, final IntUnaryOperator body) {
        try (DiagScope scope = open()) {
            return body.applyAsInt(value);
        }
    }

    /**
     * Invokes the {@link IntBinaryOperator} in a scope.
     *
     * @param left callback first input
     * @param right callback second input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default int applyIntAsInt(final int left, final int right, final IntBinaryOperator body) {
        try (DiagScope scope = open()) {
            return body.applyAsInt(left, right);
        }
    }

    /**
     * Invokes the {@link LongUnaryOperator} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default long applyLongAsLong(final long value, final LongUnaryOperator body) {
        try (DiagScope scope = open()) {
            return body.applyAsLong(value);
        }
    }

    /**
     * Invokes the {@link LongBinaryOperator} in a scope.
     *
     * @param left callback first input
     * @param right callback second input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default long applyLongAsLong(final long left, final long right, final LongBinaryOperator body) {
        try (DiagScope scope = open()) {
            return body.applyAsLong(left, right);
        }
    }
}
