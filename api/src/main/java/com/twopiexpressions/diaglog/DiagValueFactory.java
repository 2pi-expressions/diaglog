// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Captures ordinary Java values into the bounded immutable diagnostic value algebra.
 */
@PackageAccess(
    reason = "DiagValue delegates Java-object capture to this package collaborator; private nesting would mix value "
    + "and traversal responsibilities, while public or protected access would expose internal conversion policy."
)
final class DiagValueFactory {
    /**
     * Allows deeply structured diagnostic details while keeping ordinary container recursion stack-safe.
     */
    private static final int MAX_CONTAINER_DEPTH = 64;

    /**
     * Bounds the total traversed values in one ordinary collection, including nested collections.
     */
    private static final int MAX_CONTAINER_VALUES = 16_384;

    /**
     * Prevents construction of the capture namespace.
     */
    private DiagValueFactory() {
    }

    /**
     * Captures any supported value immediately.
     *
     * @param value source value, including null
     * @param tolerateCallbacks whether callback failures may be replaced
     *
     * @return detached immutable diagnostic value
     */
    @PackageAccess(
        reason = "DiagValue owns the public capture API but delegates traversal here; public or protected access "
        + "would expose an internal conversion policy."
    )
    static DiagValue capture(@Nullable final Object value, final boolean tolerateCallbacks) {
        return captureNested(value, null, 0, tolerateCallbacks);
    }

    /**
     * Traverses an ordinary value under a shared container budget where applicable. Scalar capture needs no budget.
     *
     * @param value current input
     * @param budget budget already owned by an enclosing container
     * @param depth number of enclosing containers
     * @param tolerateCallbacks whether callback failures may be replaced
     *
     * @return detached diagnostic value
     */
    private static DiagValue captureNested(
        @Nullable final Object value,
        @Nullable final CaptureBudget budget,
        final int depth,
        final boolean tolerateCallbacks
    ) {
        if (budget != null) budget.consume();
        if (value == null) return DiagValue.nullValue();
        if (value instanceof DiagValue diagnostic) return diagnostic;
        if (value instanceof OmittedLoggable omitted) return omit(omitted);
        final DiagValue callbackValue = DiagCallbackValues.captureUserValue(value, tolerateCallbacks);
        if (callbackValue != null) return callbackValue;
        return isContainer(value) ? captureContainer(value, budget, depth, tolerateCallbacks) : captureOrdinary(value);
    }

    /**
     * Refuses pathological depth before traversing a map, iterable or array.
     *
     * @param value direct Java container
     * @param budget existing traversal budget, or null for its root
     * @param depth number of enclosing containers
     * @param tolerateCallbacks whether callback failures may be replaced
     *
     * @return detached diagnostic value
     */
    private static DiagValue captureContainer(
        final Object value, @Nullable final CaptureBudget budget, final int depth, final boolean tolerateCallbacks
    ) {
        if (depth >= MAX_CONTAINER_DEPTH) {
            throw new IllegalArgumentException("diagnostic container is too deeply nested");
        }
        final CaptureBudget bounded = budget == null ? new CaptureBudget(tolerateCallbacks) : budget;
        if (value instanceof Map<?, ?> map) return captureMap(map, bounded, depth + 1);
        if (value instanceof Iterable<?> iterable) return captureIterable(iterable, bounded, depth + 1);
        return captureArray(value, bounded, depth + 1);
    }

    /**
     * Enforces omission without invoking application snapshotting, writing or string conversion.
     *
     * @param value object that declared its state unloggable
     *
     * @return marker containing only the Java class name
     */
    private static DiagValue omit(final OmittedLoggable value) {
        final Class<?> type = value.getClass();
        final String name = value instanceof ConciseOmittedLoggable ? type.getSimpleName() : type.getName();
        return DiagValue.text(DiagLogText.omission(name));
    }

    /**
     * Captures a value without an explicit application logging contract.
     *
     * @param value non-null source value
     *
     * @return immutable diagnostic value
     */
    private static DiagValue captureOrdinary(final Object value) {
        if (value instanceof CharSequence || value instanceof Character || value instanceof Enum<?>) {
            return DiagValue.text(value.toString());
        }
        if (value instanceof Boolean bool) return DiagValue.bool(bool);
        if (value instanceof Number numeric) return captureNumber(numeric);
        return DiagValue.text(value.toString());
    }

    /**
     * Identifies values traversed by automatic capture.
     *
     * @param value non-null Java value that has no explicit logging contract
     *
     * @return whether it is an ordinary map, iterable or array
     */
    private static boolean isContainer(final Object value) {
        return value instanceof Map<?, ?> || value instanceof Iterable<?> || value.getClass().isArray();
    }

    /**
     * Captures one supported Java number without losing an exact integral or decimal value.
     *
     * @param value source number
     *
     * @return exact diagnostic number, or text for a non-finite or provider-specific number
     */
    private static DiagValue captureNumber(final Number value) {
        if (value instanceof Float floating && !Float.isFinite(floating)) return DiagValue.text(value.toString());
        if (value instanceof Double floating && !Double.isFinite(floating)) return DiagValue.text(value.toString());
        return DiagValue.number(value);
    }

    /**
     * Snapshots a map while validating that every key is text.
     *
     * @param source source map
     * @param budget shared traversal budget
     * @param depth current nesting depth
     *
     * @return immutable diagnostic object
     */
    private static DiagValue captureMap(final Map<?, ?> source, final CaptureBudget budget, final int depth) {
        final LinkedHashMap<String, DiagValue> captured = new LinkedHashMap<>();
        source.forEach((key, value) -> {
            if (!(key instanceof String text)) {
                throw new IllegalArgumentException("diagnostic object keys must be strings");
            }
            captured.put(
                InternalDiagValue.requireFieldName(text), captureNested(value, budget, depth, budget.tolerateCallbacks)
            );
        });
        return InternalDiagValue.object(captured);
    }

    /**
     * Snapshots an iterable in encounter order.
     *
     * @param source source values
     * @param budget shared traversal budget
     * @param depth current nesting depth
     *
     * @return immutable diagnostic array
     */
    private static DiagValue captureIterable(
        final Iterable<?> source, final CaptureBudget budget, final int depth
    ) {
        final List<DiagValue> captured = new ArrayList<>();
        source.forEach(value -> captured.add(captureNested(value, budget, depth, budget.tolerateCallbacks)));
        return InternalDiagValue.array(captured);
    }

    /**
     * Snapshots a Java array, including a primitive array, in index order.
     *
     * @param source source array
     * @param budget shared traversal budget
     * @param depth current nesting depth
     *
     * @return immutable diagnostic array
     */
    private static DiagValue captureArray(final Object source, final CaptureBudget budget, final int depth) {
        final int length = Array.getLength(source);
        final List<DiagValue> captured = new ArrayList<>(Math.min(length, budget.remaining));
        for (int index = 0; index < length; index++) {
            captured.add(captureNested(Array.get(source, index), budget, depth, budget.tolerateCallbacks));
        }
        return InternalDiagValue.array(captured);
    }

    /**
     * Accounts for each traversed value, even when a source repeats objects or never terminates.
     */
    private static final class CaptureBudget {
        /**
         * Values still permitted under the current root.
         */
        private int remaining = MAX_CONTAINER_VALUES;

        /**
         * Keeps diagnostic callback recovery consistent throughout one container.
         */
        private final boolean tolerateCallbacks;

        /**
         * Creates a fresh budget when capture encounters its first container.
         *
         * @param tolerateCallbacks whether callback failures may be replaced
         */
        private CaptureBudget(final boolean tolerateCallbacks) {
            this.tolerateCallbacks = tolerateCallbacks;
        }

        /**
         * Charges one value before descending into it or retaining it.
         */
        private void consume() {
            if (remaining == 0) {
                throw new IllegalArgumentException("diagnostic container contains too many values");
            }
            remaining--;
        }
    }
}
