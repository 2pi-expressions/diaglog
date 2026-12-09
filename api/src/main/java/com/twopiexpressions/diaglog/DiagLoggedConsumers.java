// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.LongConsumer;
import java.util.function.ObjDoubleConsumer;
import java.util.function.ObjIntConsumer;
import java.util.function.ObjLongConsumer;

/**
 * Scoped invocations for Java functional consumers.
 */
@FunctionalInterface
@SuppressWarnings({ "try", "PMD.UnusedLocalVariable" }) // The resource's lifetime surrounds the callback.
public interface DiagLoggedConsumers extends DiagLoggedBody {
    /**
     * Invokes the {@link Consumer} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     * @param <T> input type
     */
    default <T> void accept(final T value, final Consumer<? super T> body) {
        try (DiagScope scope = open()) {
            body.accept(value);
        }
    }

    /**
     * Invokes the {@link BiConsumer} in a scope.
     *
     * @param left callback first input
     * @param right callback second input
     * @param body callback to invoke once
     * @param <T> input type
     * @param <U> second input type
     */
    default <T, U> void accept(final T left, final U right, final BiConsumer<? super T, ? super U> body) {
        try (DiagScope scope = open()) {
            body.accept(left, right);
        }
    }

    /**
     * Invokes the {@link DoubleConsumer} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     */
    default void acceptDouble(final double value, final DoubleConsumer body) {
        try (DiagScope scope = open()) {
            body.accept(value);
        }
    }

    /**
     * Invokes the {@link ObjDoubleConsumer} in a scope.
     *
     * @param left callback first input
     * @param right callback second input
     * @param body callback to invoke once
     * @param <T> input type
     */
    default <T> void acceptDouble(final T left, final double right, final ObjDoubleConsumer<? super T> body) {
        try (DiagScope scope = open()) {
            body.accept(left, right);
        }
    }

    /**
     * Invokes the {@link IntConsumer} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     */
    default void acceptInt(final int value, final IntConsumer body) {
        try (DiagScope scope = open()) {
            body.accept(value);
        }
    }

    /**
     * Invokes the {@link ObjIntConsumer} in a scope.
     *
     * @param left callback first input
     * @param right callback second input
     * @param body callback to invoke once
     * @param <T> input type
     */
    default <T> void acceptInt(final T left, final int right, final ObjIntConsumer<? super T> body) {
        try (DiagScope scope = open()) {
            body.accept(left, right);
        }
    }

    /**
     * Invokes the {@link LongConsumer} in a scope.
     *
     * @param value callback input
     * @param body callback to invoke once
     */
    default void acceptLong(final long value, final LongConsumer body) {
        try (DiagScope scope = open()) {
            body.accept(value);
        }
    }

    /**
     * Invokes the {@link ObjLongConsumer} in a scope.
     *
     * @param left callback first input
     * @param right callback second input
     * @param body callback to invoke once
     * @param <T> input type
     */
    default <T> void acceptLong(final T left, final long right, final ObjLongConsumer<? super T> body) {
        try (DiagScope scope = open()) {
            body.accept(left, right);
        }
    }
}
