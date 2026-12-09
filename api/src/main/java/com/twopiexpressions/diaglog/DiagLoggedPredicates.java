// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.BiPredicate;
import java.util.function.DoublePredicate;
import java.util.function.IntPredicate;
import java.util.function.LongPredicate;
import java.util.function.Predicate;

/**
 * Scoped invocations for Java functional predicates.
 */
@FunctionalInterface
@SuppressWarnings({ "try", "PMD.UnusedLocalVariable" }) // The resource's lifetime surrounds the callback.
public interface DiagLoggedPredicates extends DiagLoggedBody {
    /**
     * Invokes the {@link Predicate} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     * @param <T> input type
     *
     * @return callback result
     */
    default <T> boolean test(final T value, final Predicate<? super T> body) {
        try (DiagScope scope = open()) {
            return body.test(value);
        }
    }

    /**
     * Invokes the {@link BiPredicate} in a scope.
     *
     * @param left callback first input
     * @param right callback second input
     * @param body callback to invoke once
     * @param <T> input type
     * @param <U> second input type
     *
     * @return callback result
     */
    default <T, U> boolean test(final T left, final U right, final BiPredicate<? super T, ? super U> body) {
        try (DiagScope scope = open()) {
            return body.test(left, right);
        }
    }

    /**
     * Invokes the {@link DoublePredicate} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default boolean testDouble(final double value, final DoublePredicate body) {
        try (DiagScope scope = open()) {
            return body.test(value);
        }
    }

    /**
     * Invokes the {@link IntPredicate} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default boolean testInt(final int value, final IntPredicate body) {
        try (DiagScope scope = open()) {
            return body.test(value);
        }
    }

    /**
     * Invokes the {@link LongPredicate} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     *
     * @return callback result
     */
    default boolean testLong(final long value, final LongPredicate body) {
        try (DiagScope scope = open()) {
            return body.test(value);
        }
    }
}
