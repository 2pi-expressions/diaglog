// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.ToDoubleBiFunction;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntBiFunction;
import java.util.function.ToIntFunction;
import java.util.function.ToLongBiFunction;
import java.util.function.ToLongFunction;

/**
 * Scoped invocations for object inputs with primitive results.
 */
@FunctionalInterface
@SuppressWarnings({ "try", "PMD.UnusedLocalVariable" }) // The resource's lifetime surrounds the callback.
public interface DiagLoggedObjectConversions extends DiagLoggedBody {
    /**
     * Invokes the {@link ToDoubleFunction} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     * @param <T> input type
     *
     * @return callback result
     */
    default <T> double applyAsDouble(final T value, final ToDoubleFunction<? super T> body) {
        try (DiagScope scope = open()) {
            return body.applyAsDouble(value);
        }
    }

    /**
     * Invokes the {@link ToDoubleBiFunction} in a scope.
     *
     * @param left callback first input
     * @param right callback second input
     * @param body callback to invoke once
     * @param <T> input type
     * @param <U> second input type
     *
     * @return callback result
     */
    default <T, U> double applyAsDouble(
        final T left, final U right, final ToDoubleBiFunction<? super T, ? super U> body
    ) {
        try (DiagScope scope = open()) {
            return body.applyAsDouble(left, right);
        }
    }

    /**
     * Invokes the {@link ToIntFunction} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     * @param <T> input type
     *
     * @return callback result
     */
    default <T> int applyAsInt(final T value, final ToIntFunction<? super T> body) {
        try (DiagScope scope = open()) {
            return body.applyAsInt(value);
        }
    }

    /**
     * Invokes the {@link ToIntBiFunction} in a scope.
     *
     * @param left callback first input
     * @param right callback second input
     * @param body callback to invoke once
     * @param <T> input type
     * @param <U> second input type
     *
     * @return callback result
     */
    default <T, U> int applyAsInt(final T left, final U right, final ToIntBiFunction<? super T, ? super U> body) {
        try (DiagScope scope = open()) {
            return body.applyAsInt(left, right);
        }
    }

    /**
     * Invokes the {@link ToLongFunction} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     * @param <T> input type
     *
     * @return callback result
     */
    default <T> long applyAsLong(final T value, final ToLongFunction<? super T> body) {
        try (DiagScope scope = open()) {
            return body.applyAsLong(value);
        }
    }

    /**
     * Invokes the {@link ToLongBiFunction} in a scope.
     *
     * @param left callback first input
     * @param right callback second input
     * @param body callback to invoke once
     * @param <T> input type
     * @param <U> second input type
     *
     * @return callback result
     */
    default <T, U> long applyAsLong(
        final T left, final U right, final ToLongBiFunction<? super T, ? super U> body
    ) {
        try (DiagScope scope = open()) {
            return body.applyAsLong(left, right);
        }
    }
}
