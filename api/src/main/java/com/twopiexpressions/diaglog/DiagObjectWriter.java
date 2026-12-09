// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.google.errorprone.annotations.CanIgnoreReturnValue;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Receives uniquely named fields while DiagLog captures one diagnostic object.
 *
 * <p>Every method returns this same callback-bound writer for fluent construction. Names and text are logical,
 * unescaped values; the selected output boundary performs its own escaping. A writer must not be retained after
 * its callback returns.</p>
 */
public interface DiagObjectWriter {
    /**
     * Adds a null field.
     *
     * @param name unescaped field name
     *
     * @return this same writer
     */
    DiagObjectWriter putNull(String name);

    /**
     * Adds a non-null text field.
     *
     * @param name unescaped field name
     * @param value unescaped logical text
     *
     * @return this same writer
     */
    DiagObjectWriter put(String name, String value);

    /**
     * Adds a Boolean field.
     *
     * @param name unescaped field name
     * @param value field value
     *
     * @return this same writer
     */
    DiagObjectWriter put(String name, boolean value);

    /**
     * Adds a byte-valued numeric field without an intermediate numeric allocation.
     *
     * @param name unescaped field name
     * @param value field value
     *
     * @return this same writer
     */
    default DiagObjectWriter put(final String name, final byte value) {
        return put(name, (long) value);
    }

    /**
     * Adds a short-valued numeric field without an intermediate numeric allocation.
     *
     * @param name unescaped field name
     * @param value field value
     *
     * @return this same writer
     */
    default DiagObjectWriter put(final String name, final short value) {
        return put(name, (long) value);
    }

    /**
     * Adds one character as a one-character text field.
     *
     * @param name unescaped field name
     * @param value field value
     *
     * @return this same writer
     */
    default DiagObjectWriter put(final String name, final char value) {
        return put(name, String.valueOf(value));
    }

    /**
     * Adds an int-valued numeric field without an intermediate numeric allocation.
     *
     * @param name unescaped field name
     * @param value field value
     *
     * @return this same writer
     */
    default DiagObjectWriter put(final String name, final int value) {
        return put(name, (long) value);
    }

    /**
     * Adds a long-valued numeric field without an intermediate numeric allocation.
     *
     * @param name unescaped field name
     * @param value field value
     *
     * @return this same writer
     */
    DiagObjectWriter put(String name, long value);

    /**
     * Adds a finite float-valued numeric field without an intermediate numeric allocation.
     *
     * @param name unescaped field name
     * @param value finite field value
     *
     * @return this same writer
     */
    DiagObjectWriter put(String name, float value);

    /**
     * Adds a finite double-valued numeric field without an intermediate numeric allocation.
     *
     * @param name unescaped field name
     * @param value finite field value
     *
     * @return this same writer
     */
    DiagObjectWriter put(String name, double value);

    /**
     * Adds a non-null boxed or arbitrary-precision numeric field.
     *
     * @param name unescaped field name
     * @param value non-null field value
     *
     * @return this same writer
     */
    DiagObjectWriter put(String name, Number value);

    /**
     * Adds one non-null boxed byte through primitive storage.
     *
     * @param name unescaped field name
     * @param value non-null boxed byte
     *
     * @return this same writer
     */
    default DiagObjectWriter put(final String name, final Byte value) {
        return put(name, Objects.requireNonNull(value).byteValue());
    }

    /**
     * Adds one non-null boxed short through primitive storage.
     *
     * @param name unescaped field name
     * @param value non-null boxed short
     *
     * @return this same writer
     */
    default DiagObjectWriter put(final String name, final Short value) {
        return put(name, Objects.requireNonNull(value).shortValue());
    }

    /**
     * Adds one non-null boxed integer through primitive storage.
     *
     * @param name unescaped field name
     * @param value non-null boxed integer
     *
     * @return this same writer
     */
    default DiagObjectWriter put(final String name, final Integer value) {
        return put(name, Objects.requireNonNull(value).intValue());
    }

    /**
     * Adds one non-null boxed long through primitive storage.
     *
     * @param name unescaped field name
     * @param value non-null boxed long
     *
     * @return this same writer
     */
    default DiagObjectWriter put(final String name, final Long value) {
        return put(name, Objects.requireNonNull(value).longValue());
    }

    /**
     * Adds one non-null boxed finite float through primitive storage.
     *
     * @param name unescaped field name
     * @param value non-null boxed finite float
     *
     * @return this same writer
     */
    default DiagObjectWriter put(final String name, final Float value) {
        return put(name, Objects.requireNonNull(value).floatValue());
    }

    /**
     * Adds one non-null boxed finite double through primitive storage.
     *
     * @param name unescaped field name
     * @param value non-null boxed finite double
     *
     * @return this same writer
     */
    default DiagObjectWriter put(final String name, final Double value) {
        return put(name, Objects.requireNonNull(value).doubleValue());
    }

    /**
     * Adds one non-null arbitrary-precision integer without conversion.
     *
     * @param name unescaped field name
     * @param value non-null integer
     *
     * @return this same writer
     */
    default DiagObjectWriter put(final String name, final BigInteger value) {
        return put(name, (Number) Objects.requireNonNull(value));
    }

    /**
     * Adds one non-null arbitrary-precision decimal without conversion.
     *
     * @param name unescaped field name
     * @param value non-null decimal
     *
     * @return this same writer
     */
    default DiagObjectWriter put(final String name, final BigDecimal value) {
        return put(name, (Number) Objects.requireNonNull(value));
    }

    /**
     * Adds a field by immediately detaching the supported Java value.
     *
     * @param name unescaped field name
     * @param value source value, including null
     *
     * @return this same writer
     */
    DiagObjectWriter put(String name, @Nullable Object value);

    /**
     * Adds a field whose object controls its diagnostic representation.
     *
     * @param name unescaped field name
     * @param value loggable field value
     *
     * @return this same writer
     */
    DiagObjectWriter put(String name, Loggable value);

    /**
     * Adds a field whose controlled value is accompanied by its fully qualified Java class name.
     *
     * @param name unescaped field name
     * @param instanceClass class of the represented application instance
     * @param value loggable field value
     *
     * @return this same writer
     */
    DiagObjectWriter putTyped(String name, Class<?> instanceClass, Loggable value);

    /**
     * Adds a callback-controlled field value accompanied by its fully qualified Java class name.
     *
     * @param name unescaped field name
     * @param instanceClass class of the represented application instance
     * @param value immediate single-value producer
     *
     * @return this same writer
     */
    DiagObjectWriter putTyped(
        String name,
        Class<?> instanceClass,
        Consumer<DiagValueWriter> value
    );

    /**
     * Adds a field whose controlled value is accompanied by its concise Java class name.
     *
     * @param name unescaped field name
     * @param instanceClass class of the represented application instance
     * @param value loggable field value
     *
     * @return this same writer
     */
    DiagObjectWriter putConciseTyped(String name, Class<?> instanceClass, Loggable value);

    /**
     * Adds a callback-controlled field value accompanied by its concise Java class name.
     *
     * @param name unescaped field name
     * @param instanceClass class of the represented application instance
     * @param value immediate single-value producer
     *
     * @return this same writer
     */
    DiagObjectWriter putConciseTyped(
        String name,
        Class<?> instanceClass,
        Consumer<DiagValueWriter> value
    );

    /**
     * Adds a nested object field.
     *
     * @param name unescaped field name
     * @param fields immediate nested-field producer
     *
     * @return this same writer
     */
    DiagObjectWriter putObject(String name, Consumer<DiagObjectWriter> fields);

    /**
     * Adds a callback-built object accompanied by its fully qualified Java class name.
     *
     * @param name unescaped field name
     * @param instanceClass class of the represented application instance
     * @param fields immediate nested-field producer
     *
     * @return this same writer
     */
    DiagObjectWriter putTypedObject(
        String name,
        Class<?> instanceClass,
        Consumer<DiagObjectWriter> fields
    );

    /**
     * Adds a callback-built object accompanied by its concise Java class name.
     *
     * @param name unescaped field name
     * @param instanceClass class of the represented application instance
     * @param fields immediate nested-field producer
     *
     * @return this same writer
     */
    DiagObjectWriter putConciseTypedObject(
        String name,
        Class<?> instanceClass,
        Consumer<DiagObjectWriter> fields
    );

    /**
     * Adds a nested array field.
     *
     * @param name unescaped field name
     * @param items immediate nested-item producer
     *
     * @return this same writer
     */
    DiagObjectWriter putArray(String name, Consumer<DiagArrayWriter> items);

    /**
     * Adds every entry from a map by immediately detaching each supported Java value.
     *
     * @param fields source fields, including null values
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagObjectWriter putAll(final Map<String, ?> fields) {
        fields.forEach(this::put);
        return this;
    }

    /**
     * Adds every non-null text entry from a map in its iteration order.
     *
     * @param fields source text fields
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagObjectWriter putTextFields(final Map<String, String> fields) {
        fields.forEach(this::put);
        return this;
    }

    /**
     * Adds every non-null Boolean entry from a map in its iteration order.
     *
     * @param fields source Boolean fields
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagObjectWriter putBooleanFields(final Map<String, Boolean> fields) {
        fields.forEach(this::put);
        return this;
    }

    /**
     * Adds every non-null numeric entry from a map in its iteration order.
     *
     * @param fields source numeric fields
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagObjectWriter putNumberFields(final Map<String, ? extends Number> fields) {
        fields.forEach(this::put);
        return this;
    }

    /**
     * Adds every non-null character entry as a one-character text field.
     *
     * @param fields source character fields
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagObjectWriter putCharacterFields(final Map<String, Character> fields) {
        fields.forEach(this::put);
        return this;
    }

    /**
     * Adds every entry whose value controls its diagnostic representation.
     *
     * @param fields source loggable fields
     *
     * @return this same writer
     */
    @CanIgnoreReturnValue
    default DiagObjectWriter putLoggableFields(final Map<String, ? extends Loggable> fields) {
        fields.forEach(this::put);
        return this;
    }
}
