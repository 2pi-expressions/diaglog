// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * Immutable JSON-like scalar or structure retained in diagnostic context.
 *
 * <p>Factories hide primitive-specialized implementations so integral and floating values do not require callers to
 * allocate {@link BigDecimal}. Native codecs box a primitive only when a selected destination needs an object.
 * Text factories reject null: use {@link #nullValue()} for the null scalar and {@link #text(String)} for literal
 * text, including the literal text {@code "null"}.</p>
 */
public sealed interface DiagValue permits InternalDiagValue, DeferredDiagValue {
    /**
     * Supported value shapes.
     */
    enum Kind {
        /**
         * Null scalar.
         */
        NULL,

        /**
         * Text scalar.
         */
        TEXT,

        /**
         * Boolean scalar.
         */
        BOOLEAN,

        /**
         * Exact or finite numeric scalar.
         */
        NUMBER,

        /**
         * Ordered array.
         */
        ARRAY,

        /**
         * Insertion-ordered object.
         */
        OBJECT,
    }

    /**
     * Captures a Java value immediately as detached immutable diagnostic data.
     *
     * @param value source value, including null
     *
     * @return immutable diagnostic value
     */
    static DiagValue capture(@Nullable final Object value) {
        return DiagValueFactory.capture(value, /* tolerateCallbacks= */ false);
    }

    /**
     * Returns the shared null scalar.
     *
     * @return null diagnostic scalar, distinct from text {@code "null"}
     */
    static DiagValue nullValue() {
        return InternalDiagValue.nullValue();
    }

    /**
     * Creates a non-null text scalar from unescaped logical text.
     *
     * @param value non-null text; each destination owns its required escaping
     *
     * @return immutable text value
     */
    static DiagValue text(final String value) {
        return InternalDiagValue.text(value);
    }

    /**
     * Creates a Boolean scalar.
     *
     * @param value Boolean content
     *
     * @return immutable Boolean value
     */
    static DiagValue bool(final boolean value) {
        return InternalDiagValue.bool(value);
    }

    /**
     * Creates an integral scalar from a byte without an intermediate numeric allocation.
     *
     * @param value integral content
     *
     * @return immutable numeric value
     */
    static DiagValue number(final byte value) {
        return InternalDiagValue.number(value);
    }

    /**
     * Creates an integral scalar from a short without an intermediate numeric allocation.
     *
     * @param value integral content
     *
     * @return immutable numeric value
     */
    static DiagValue number(final short value) {
        return InternalDiagValue.number(value);
    }

    /**
     * Creates an integral scalar from an int without an intermediate numeric allocation.
     *
     * @param value integral content
     *
     * @return immutable numeric value
     */
    static DiagValue number(final int value) {
        return InternalDiagValue.number(value);
    }

    /**
     * Creates an integral scalar from a long without an intermediate numeric allocation.
     *
     * @param value integral content
     *
     * @return immutable numeric value
     */
    static DiagValue number(final long value) {
        return InternalDiagValue.number(value);
    }

    /**
     * Creates a finite single-precision scalar without constructing a decimal object.
     *
     * @param value finite floating content
     *
     * @return immutable numeric value
     *
     * @throws IllegalArgumentException when the value is not finite
     */
    static DiagValue number(final float value) {
        return InternalDiagValue.number(value);
    }

    /**
     * Creates a finite double-precision scalar without constructing a decimal object.
     *
     * @param value finite floating content
     *
     * @return immutable numeric value
     *
     * @throws IllegalArgumentException when the value is not finite
     */
    static DiagValue number(final double value) {
        return InternalDiagValue.number(value);
    }

    /**
     * Creates a numeric scalar from a non-null boxed or arbitrary-precision number.
     *
     * @param value non-null number
     *
     * @return immutable numeric value
     *
     * @throws IllegalArgumentException when the number is non-finite or has no valid decimal representation
     */
    static DiagValue number(final Number value) {
        return InternalDiagValue.number(value);
    }

    /**
     * Returns this value's shape.
     *
     * @return value shape
     */
    Kind getKind();

    /**
     * Returns the native scalar or immutable collection required by a structured sink.
     *
     * <p>Primitive numeric implementations box only at this selected-output boundary.</p>
     *
     * @return null, String, Boolean, Number, immutable List, or immutable Map
     */
    @Nullable Object toNativeValue();

    /**
     * Returns this value as text, for a logging library whose context holds only text.
     *
     * @return unescaped text for a text scalar, or compact JSON for another shape
     */
    default String toLogString() {
        if (getKind() == Kind.TEXT) return (String) toNativeValue();
        return DiagValueRenderer.render(this);
    }

    /**
     * Tests a simple textual query criterion against the provider projection.
     *
     * @param expected expected text
     *
     * @return whether the projected value equals the expected text
     */
    default boolean hasLogString(final String expected) {
        return toLogString().equals(java.util.Objects.requireNonNull(expected, "expected"));
    }
}
