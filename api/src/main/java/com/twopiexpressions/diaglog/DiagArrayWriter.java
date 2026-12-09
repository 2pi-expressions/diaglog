// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.google.errorprone.annotations.CanIgnoreReturnValue;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Objects;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Receives ordered items while DiagLog captures one diagnostic array.
 *
 * <p>Every method returns this same callback-bound writer for fluent construction. Bulk methods append each source
 * element in encounter order and flatten only the supplied container; use {@link #addArray(Consumer)} to create a
 * nested diagnostic array. Text is logical and unescaped. A writer must not be retained after its callback
 * returns.</p>
 */
public interface DiagArrayWriter {
    /**
     * Adds the null scalar.
     *
     * @return this same writer
     */
    DiagArrayWriter addNull();

    /**
     * Adds a non-null text scalar.
     *
     * @param value unescaped logical text
     *
     * @return this same writer
     */
    DiagArrayWriter add(String value);

    /**
     * Adds a Boolean scalar.
     *
     * @param value item value
     *
     * @return this same writer
     */
    DiagArrayWriter add(boolean value);

    /**
     * Adds a byte-valued numeric scalar without an intermediate numeric allocation.
     *
     * @param value item value
     *
     * @return this same writer
     */
    default DiagArrayWriter add(final byte value) {
        return add((long) value);
    }

    /**
     * Adds a short-valued numeric scalar without an intermediate numeric allocation.
     *
     * @param value item value
     *
     * @return this same writer
     */
    default DiagArrayWriter add(final short value) {
        return add((long) value);
    }

    /**
     * Adds one character as a one-character text scalar.
     *
     * @param value item value
     *
     * @return this same writer
     */
    default DiagArrayWriter add(final char value) {
        return add(String.valueOf(value));
    }

    /**
     * Adds an int-valued numeric scalar without an intermediate numeric allocation.
     *
     * @param value item value
     *
     * @return this same writer
     */
    default DiagArrayWriter add(final int value) {
        return add((long) value);
    }

    /**
     * Adds a long-valued numeric scalar without an intermediate numeric allocation.
     *
     * @param value item value
     *
     * @return this same writer
     */
    DiagArrayWriter add(long value);

    /**
     * Adds a finite float-valued numeric scalar without an intermediate numeric allocation.
     *
     * @param value finite item value
     *
     * @return this same writer
     */
    DiagArrayWriter add(float value);

    /**
     * Adds a finite double-valued numeric scalar without an intermediate numeric allocation.
     *
     * @param value finite item value
     *
     * @return this same writer
     */
    DiagArrayWriter add(double value);

    /**
     * Adds a non-null boxed or arbitrary-precision numeric scalar.
     *
     * @param value non-null item value
     *
     * @return this same writer
     */
    DiagArrayWriter add(Number value);

    /**
     * Adds one non-null boxed byte through primitive storage.
     *
     * @param value non-null boxed byte
     *
     * @return this same writer
     */
    default DiagArrayWriter add(final Byte value) {
        return add(Objects.requireNonNull(value).byteValue());
    }

    /**
     * Adds one non-null boxed short through primitive storage.
     *
     * @param value non-null boxed short
     *
     * @return this same writer
     */
    default DiagArrayWriter add(final Short value) {
        return add(Objects.requireNonNull(value).shortValue());
    }

    /**
     * Adds one non-null boxed integer through primitive storage.
     *
     * @param value non-null boxed integer
     *
     * @return this same writer
     */
    default DiagArrayWriter add(final Integer value) {
        return add(Objects.requireNonNull(value).intValue());
    }

    /**
     * Adds one non-null boxed long through primitive storage.
     *
     * @param value non-null boxed long
     *
     * @return this same writer
     */
    default DiagArrayWriter add(final Long value) {
        return add(Objects.requireNonNull(value).longValue());
    }

    /**
     * Adds one non-null boxed finite float through primitive storage.
     *
     * @param value non-null boxed finite float
     *
     * @return this same writer
     */
    default DiagArrayWriter add(final Float value) {
        return add(Objects.requireNonNull(value).floatValue());
    }

    /**
     * Adds one non-null boxed finite double through primitive storage.
     *
     * @param value non-null boxed finite double
     *
     * @return this same writer
     */
    default DiagArrayWriter add(final Double value) {
        return add(Objects.requireNonNull(value).doubleValue());
    }

    /**
     * Adds one non-null arbitrary-precision integer without conversion.
     *
     * @param value non-null arbitrary-precision integer
     *
     * @return this same writer
     */
    default DiagArrayWriter add(final BigInteger value) {
        return add((Number) Objects.requireNonNull(value));
    }

    /**
     * Adds one non-null arbitrary-precision decimal without conversion.
     *
     * @param value non-null arbitrary-precision decimal
     *
     * @return this same writer
     */
    default DiagArrayWriter add(final BigDecimal value) {
        return add((Number) Objects.requireNonNull(value));
    }

    /**
     * Adds a value by immediately detaching the supported Java value.
     *
     * @param value source value, including null
     *
     * @return this same writer
     */
    DiagArrayWriter add(@Nullable Object value);

    /**
     * Adds an object that controls its diagnostic representation.
     *
     * @param value loggable item value
     *
     * @return this same writer
     */
    DiagArrayWriter add(Loggable value);

    /**
     * Adds a controlled value accompanied by its fully qualified Java class name.
     *
     * @param instanceClass class of the represented application instance
     * @param value loggable item value
     *
     * @return this same writer
     */
    DiagArrayWriter addTyped(Class<?> instanceClass, Loggable value);

    /**
     * Adds a callback-controlled value accompanied by its fully qualified Java class name.
     *
     * @param instanceClass class of the represented application instance
     * @param value immediate single-value producer
     *
     * @return this same writer
     */
    DiagArrayWriter addTyped(Class<?> instanceClass, Consumer<DiagValueWriter> value);

    /**
     * Adds a controlled value accompanied by its concise Java class name.
     *
     * @param instanceClass class of the represented application instance
     * @param value loggable item value
     *
     * @return this same writer
     */
    DiagArrayWriter addConciseTyped(Class<?> instanceClass, Loggable value);

    /**
     * Adds a callback-controlled value accompanied by its concise Java class name.
     *
     * @param instanceClass class of the represented application instance
     * @param value immediate single-value producer
     *
     * @return this same writer
     */
    DiagArrayWriter addConciseTyped(Class<?> instanceClass, Consumer<DiagValueWriter> value);

    /**
     * Adds a nested object.
     *
     * @param fields immediate nested-field producer
     *
     * @return this same writer
     */
    DiagArrayWriter addObject(Consumer<DiagObjectWriter> fields);

    /**
     * Adds a callback-built object accompanied by its fully qualified Java class name.
     *
     * @param instanceClass class of the represented application instance
     * @param fields immediate nested-field producer
     *
     * @return this same writer
     */
    DiagArrayWriter addTypedObject(
        Class<?> instanceClass,
        Consumer<DiagObjectWriter> fields
    );

    /**
     * Adds a callback-built object accompanied by its concise Java class name.
     *
     * @param instanceClass class of the represented application instance
     * @param fields immediate nested-field producer
     *
     * @return this same writer
     */
    DiagArrayWriter addConciseTypedObject(
        Class<?> instanceClass,
        Consumer<DiagObjectWriter> fields
    );

    /**
     * Adds a nested array.
     *
     * @param items immediate nested-item producer
     *
     * @return this same writer
     */
    DiagArrayWriter addArray(Consumer<DiagArrayWriter> items);

    /**
     * Appends every value from an iterable in encounter order.
     *
     * @param values source values, including null elements
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagArrayWriter addAll(final Iterable<?> values) {
        for (final Object value : values) add(value);
        return this;
    }

    /**
     * Appends every value from an object array in index order.
     *
     * @param values source values, including null elements
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagArrayWriter addAll(final Object[] values) {
        for (final Object value : values) add(value);
        return this;
    }

    /**
     * Appends every Boolean from a primitive array in index order.
     *
     * @param values source values
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagArrayWriter addAll(final boolean[] values) {
        for (final boolean value : values) add(value);
        return this;
    }

    /**
     * Appends every byte from a primitive array in index order.
     *
     * @param values source values
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagArrayWriter addAll(final byte[] values) {
        for (final byte value : values) add(value);
        return this;
    }

    /**
     * Appends every short from a primitive array in index order.
     *
     * @param values source values
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagArrayWriter addAll(final short[] values) {
        for (final short value : values) add(value);
        return this;
    }

    /**
     * Appends every character as a one-character text value in index order.
     *
     * @param values source values
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagArrayWriter addAll(final char[] values) {
        for (final char value : values) add(value);
        return this;
    }

    /**
     * Appends every int from a primitive array in index order.
     *
     * @param values source values
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagArrayWriter addAll(final int[] values) {
        for (final int value : values) add(value);
        return this;
    }

    /**
     * Appends every long from a primitive array in index order.
     *
     * @param values source values
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagArrayWriter addAll(final long[] values) {
        for (final long value : values) add(value);
        return this;
    }

    /**
     * Appends every finite float from a primitive array in index order.
     *
     * @param values finite source values
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagArrayWriter addAll(final float[] values) {
        for (final float value : values) add(value);
        return this;
    }

    /**
     * Appends every finite double from a primitive array in index order.
     *
     * @param values finite source values
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagArrayWriter addAll(final double[] values) {
        for (final double value : values) add(value);
        return this;
    }
}
