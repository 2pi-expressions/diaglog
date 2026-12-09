// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Receives exactly one JSON-like diagnostic value without requiring serialization or {@link Object#toString()}.
 *
 * <p>Calling more than one {@code write...} method is an error. Object and array callbacks are evaluated
 * immediately, so callers can redact secrets and detach bounded state at the logging boundary. Callers supply
 * logical, unescaped text and field names; the selected destination owns JSON, YAML, Markdown, terminal, database,
 * GUI or provider-specific escaping.</p>
 *
 * <p>Implementations are owned by DiagLog. Application objects normally receive a writer through
 * {@link Loggable#writeLogValue(DiagValueWriter)} and must not retain it or a nested writer after the callback
 * returns.</p>
 */
public interface DiagValueWriter {
    /**
     * Writes the null scalar.
     *
     * @throws IllegalStateException when a root value was already written
     */
    void writeNull();

    /**
     * Writes one non-null logical text scalar.
     *
     * @param value unescaped text, including the literal text {@code "null"}
     *
     * @throws NullPointerException when {@code value} is null; use {@link #writeNull()} for null
     * @throws IllegalStateException when a root value was already written
     */
    void write(String value);

    /**
     * Writes one Boolean scalar.
     *
     * @param value Boolean value
     *
     * @throws IllegalStateException when a root value was already written
     */
    void write(boolean value);

    /**
     * Writes one byte-valued numeric scalar without an intermediate numeric allocation.
     *
     * @param value numeric value
     *
     * @throws IllegalStateException when a root value was already written
     */
    default void write(final byte value) {
        write((long) value);
    }

    /**
     * Writes one short-valued numeric scalar without an intermediate numeric allocation.
     *
     * @param value numeric value
     *
     * @throws IllegalStateException when a root value was already written
     */
    default void write(final short value) {
        write((long) value);
    }

    /**
     * Writes one character as a one-character text scalar.
     *
     * @param value character value
     *
     * @throws IllegalStateException when a root value was already written
     */
    default void write(final char value) {
        write(String.valueOf(value));
    }

    /**
     * Writes one int-valued numeric scalar without an intermediate numeric allocation.
     *
     * @param value numeric value
     *
     * @throws IllegalStateException when a root value was already written
     */
    default void write(final int value) {
        write((long) value);
    }

    /**
     * Writes one long-valued numeric scalar without an intermediate numeric allocation.
     *
     * @param value numeric value
     *
     * @throws IllegalStateException when a root value was already written
     */
    void write(long value);

    /**
     * Writes one finite float-valued numeric scalar without an intermediate numeric allocation.
     *
     * @param value finite numeric value
     *
     * @throws IllegalArgumentException when {@code value} is not finite
     * @throws IllegalStateException when a root value was already written
     */
    void write(float value);

    /**
     * Writes one finite double-valued numeric scalar without an intermediate numeric allocation.
     *
     * @param value finite numeric value
     *
     * @throws IllegalArgumentException when {@code value} is not finite
     * @throws IllegalStateException when a root value was already written
     */
    void write(double value);

    /**
     * Writes one non-null boxed or arbitrary-precision numeric scalar.
     *
     * @param value numeric value
     *
     * @throws NullPointerException when {@code value} is null; use {@link #writeNull()} for null
     * @throws IllegalArgumentException when {@code value} is non-finite or has no supported representation
     * @throws IllegalStateException when a root value was already written
     */
    void write(Number value);

    /**
     * Writes one non-null boxed byte through primitive storage.
     *
     * @param value non-null boxed byte value
     */
    default void write(final Byte value) {
        write(Objects.requireNonNull(value).byteValue());
    }

    /**
     * Writes one non-null boxed short through primitive storage.
     *
     * @param value non-null boxed short value
     */
    default void write(final Short value) {
        write(Objects.requireNonNull(value).shortValue());
    }

    /**
     * Writes one non-null boxed integer through primitive storage.
     *
     * @param value non-null boxed integer value
     */
    default void write(final Integer value) {
        write(Objects.requireNonNull(value).intValue());
    }

    /**
     * Writes one non-null boxed long through primitive storage.
     *
     * @param value non-null boxed long value
     */
    default void write(final Long value) {
        write(Objects.requireNonNull(value).longValue());
    }

    /**
     * Writes one non-null boxed finite float through primitive storage.
     *
     * @param value non-null boxed finite float value
     */
    default void write(final Float value) {
        write(Objects.requireNonNull(value).floatValue());
    }

    /**
     * Writes one non-null boxed finite double through primitive storage.
     *
     * @param value non-null boxed finite double value
     */
    default void write(final Double value) {
        write(Objects.requireNonNull(value).doubleValue());
    }

    /**
     * Writes one non-null arbitrary-precision integer without conversion.
     *
     * @param value non-null arbitrary-precision integer
     */
    default void write(final BigInteger value) {
        write((Number) Objects.requireNonNull(value));
    }

    /**
     * Writes one non-null arbitrary-precision decimal without conversion.
     *
     * @param value non-null arbitrary-precision decimal
     */
    default void write(final BigDecimal value) {
        write((Number) Objects.requireNonNull(value));
    }

    /**
     * Writes one object-controlled diagnostic value.
     *
     * <p>If the value also implements {@link LoggableSnapshotSource}, its logging snapshot takes precedence over
     * its direct {@link Loggable} representation. An {@link OmittedLoggable} always stays omitted.</p>
     *
     * @param value object controlling its diagnostic representation
     *
     * @throws NullPointerException when {@code value} is null
     * @throws IllegalStateException when a root value was already written
     */
    void write(Loggable value);

    /**
     * Writes one object-controlled value together with its fully qualified Java class name.
     *
     * <p>The result is an object containing {@code "$class"} and {@code "$value"}. The envelope preserves a
     * consistent type convention even when the controlled value is a scalar or array.</p>
     *
     * @param instanceClass class of the represented application instance
     * @param value object controlling its diagnostic representation
     *
     * @throws NullPointerException when either argument is null
     * @throws IllegalStateException when a root value was already written
     */
    void writeTyped(Class<?> instanceClass, Loggable value);

    /**
     * Writes one callback-controlled value together with its fully qualified Java class name.
     *
     * <p>The callback receives a single-root writer and may therefore produce a scalar, array or object.</p>
     *
     * @param instanceClass class of the represented application instance
     * @param value immediate single-value producer
     *
     * @throws NullPointerException when either argument is null
     * @throws IllegalStateException when a root value was already written or the callback writes other than once
     */
    void writeTyped(Class<?> instanceClass, Consumer<DiagValueWriter> value);

    /**
     * Writes one object-controlled value together with its concise Java class name.
     *
     * <p>The result has the same {@code "$class"}/{@code "$value"} envelope as
     * {@link #writeTyped(Class, Loggable)}, but uses the simple class name when one exists.</p>
     *
     * @param instanceClass class of the represented application instance
     * @param value object controlling its diagnostic representation
     *
     * @throws NullPointerException when either argument is null
     * @throws IllegalStateException when a root value was already written
     */
    void writeConciseTyped(Class<?> instanceClass, Loggable value);

    /**
     * Writes one callback-controlled value together with its concise Java class name.
     *
     * @param instanceClass class of the represented application instance
     * @param value immediate single-value producer
     *
     * @throws NullPointerException when either argument is null
     * @throws IllegalStateException when a root value was already written or the callback writes other than once
     */
    void writeConciseTyped(Class<?> instanceClass, Consumer<DiagValueWriter> value);

    /**
     * Writes one object assembled during the callback.
     *
     * @param fields immediate object-field producer
     *
     * @throws NullPointerException when {@code fields} is null
     * @throws IllegalStateException when a root value was already written
     */
    void writeObject(Consumer<DiagObjectWriter> fields);

    /**
     * Writes one callback-built object together with its fully qualified Java class name.
     *
     * @param instanceClass class of the represented application instance
     * @param fields immediate object-field producer
     *
     * @throws NullPointerException when either argument is null
     * @throws IllegalStateException when a root value was already written
     */
    void writeTypedObject(Class<?> instanceClass, Consumer<DiagObjectWriter> fields);

    /**
     * Writes one callback-built object together with its concise Java class name.
     *
     * @param instanceClass class of the represented application instance
     * @param fields immediate object-field producer
     *
     * @throws NullPointerException when either argument is null
     * @throws IllegalStateException when a root value was already written
     */
    void writeConciseTypedObject(Class<?> instanceClass, Consumer<DiagObjectWriter> fields);

    /**
     * Writes one map as a diagnostic object by immediately detaching every value in iteration order.
     *
     * @param fields source fields, including null values
     */
    default void writeMap(final Map<String, ?> fields) {
        writeObject(writer -> writer.putAll(fields));
    }

    /**
     * Writes one text-valued map as a diagnostic object.
     *
     * @param fields source text fields
     */
    default void writeTextMap(final Map<String, String> fields) {
        writeObject(writer -> writer.putTextFields(fields));
    }

    /**
     * Writes one Boolean-valued map as a diagnostic object.
     *
     * @param fields source Boolean fields
     */
    default void writeBooleanMap(final Map<String, Boolean> fields) {
        writeObject(writer -> writer.putBooleanFields(fields));
    }

    /**
     * Writes one numeric-valued map as a diagnostic object.
     *
     * @param fields source numeric fields
     */
    default void writeNumberMap(final Map<String, ? extends Number> fields) {
        writeObject(writer -> writer.putNumberFields(fields));
    }

    /**
     * Writes one character-valued map as a diagnostic object containing one-character text fields.
     *
     * @param fields source character fields
     */
    default void writeCharacterMap(final Map<String, Character> fields) {
        writeObject(writer -> writer.putCharacterFields(fields));
    }

    /**
     * Writes one loggable-valued map as a diagnostic object.
     *
     * @param fields source loggable fields
     */
    default void writeLoggableMap(final Map<String, ? extends Loggable> fields) {
        writeObject(writer -> writer.putLoggableFields(fields));
    }

    /**
     * Writes one array assembled during the callback.
     *
     * @param items immediate array-item producer
     *
     * @throws NullPointerException when {@code items} is null
     * @throws IllegalStateException when a root value was already written
     */
    void writeArray(Consumer<DiagArrayWriter> items);

    /**
     * Writes one array by immediately detaching every iterable value in encounter order.
     *
     * @param values source values, including null elements
     */
    default void writeArray(final Iterable<?> values) {
        writeArray(writer -> writer.addAll(values));
    }

    /**
     * Writes one array by immediately detaching every object-array value in index order.
     *
     * @param values source values, including null elements
     */
    default void writeArray(final Object[] values) {
        writeArray(writer -> writer.addAll(values));
    }

    /**
     * Writes one Boolean array without boxing its elements.
     *
     * @param values source values
     */
    default void writeArray(final boolean[] values) {
        writeArray(writer -> writer.addAll(values));
    }

    /**
     * Writes one byte array as numeric values without boxing its elements.
     *
     * @param values source values
     */
    default void writeArray(final byte[] values) {
        writeArray(writer -> writer.addAll(values));
    }

    /**
     * Writes one short array as numeric values without boxing its elements.
     *
     * @param values source values
     */
    default void writeArray(final short[] values) {
        writeArray(writer -> writer.addAll(values));
    }

    /**
     * Writes one character array as one-character text values without boxing its elements.
     *
     * @param values source values
     */
    default void writeArray(final char[] values) {
        writeArray(writer -> writer.addAll(values));
    }

    /**
     * Writes one int array as numeric values without boxing its elements.
     *
     * @param values source values
     */
    default void writeArray(final int[] values) {
        writeArray(writer -> writer.addAll(values));
    }

    /**
     * Writes one long array as numeric values without boxing its elements.
     *
     * @param values source values
     */
    default void writeArray(final long[] values) {
        writeArray(writer -> writer.addAll(values));
    }

    /**
     * Writes one finite float array as numeric values without boxing its elements.
     *
     * @param values source values
     */
    default void writeArray(final float[] values) {
        writeArray(writer -> writer.addAll(values));
    }

    /**
     * Writes one finite double array as numeric values without boxing its elements.
     *
     * @param values source values
     */
    default void writeArray(final double[] values) {
        writeArray(writer -> writer.addAll(values));
    }
}
