// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.BiFunction;
import java.util.function.DoubleFunction;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.LongFunction;

/**
 * Scoped invocations for Java functional functions.
 */
@FunctionalInterface
@SuppressWarnings({ "try", "PMD.UnusedLocalVariable" }) // The resource's lifetime surrounds the callback.
public interface DiagLoggedFunctions extends DiagLoggedBody {
    /**
     * Invokes the {@link Function} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     * @param <T> input type
     * @param <R> result type
     *
     * @return callback result
     */
    default <T, R> R apply(final T value, final Function<? super T, ? extends R> body) {
        try (DiagScope scope = open()) {
            return body.apply(value);
        }
    }

    /**
     * Invokes the {@link BiFunction} in a scope.
     *
     * @param left callback first input
     * @param right callback second input
     * @param body callback to invoke once
     * @param <T> input type
     * @param <U> second input type
     * @param <R> result type
     *
     * @return callback result
     */
    default <T, U, R> R apply(
        final T left, final U right, final BiFunction<? super T, ? super U, ? extends R> body
    ) {
        try (DiagScope scope = open()) {
            return body.apply(left, right);
        }
    }

    /**
     * Invokes the {@link DoubleFunction} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     * @param <R> result type
     *
     * @return callback result
     */
    default <R> R applyDouble(final double value, final DoubleFunction<? extends R> body) {
        try (DiagScope scope = open()) {
            return body.apply(value);
        }
    }

    /**
     * Invokes the {@link IntFunction} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     * @param <R> result type
     *
     * @return callback result
     */
    default <R> R applyInt(final int value, final IntFunction<? extends R> body) {
        try (DiagScope scope = open()) {
            return body.apply(value);
        }
    }

    /**
     * Invokes the {@link LongFunction} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     * @param <R> result type
     *
     * @return callback result
     */
    default <R> R applyLong(final long value, final LongFunction<? extends R> body) {
        try (DiagScope scope = open()) {
            return body.apply(value);
        }
    }
}
