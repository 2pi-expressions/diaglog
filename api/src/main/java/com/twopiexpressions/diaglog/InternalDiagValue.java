// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Hidden primitive-specialized implementation family behind {@link DiagValue}.
 */
@PackageAccess(
    reason = "DiagValue factories construct this hidden implementation family; private nesting would mix public "
    + "contract and storage, while protected or public access would leak concrete representations."
)
abstract sealed class InternalDiagValue implements DiagValue {
    /**
     * Shared null scalar because it carries no state.
     */
    private static final DiagValue NULL = new NullValue();

    /**
     * Final boxed integral types whose values fit the primitive long representation exactly.
     */
    private static final Set<Class<?>> LONG_BACKED_NUMBER_TYPES = Set.of(
        Byte.class, Short.class, Integer.class, Long.class
    );

    /**
     * Value shape fixed by the hidden implementation.
     */
    private final Kind kind;

    /**
     * Creates one hidden value of the stated shape.
     *
     * @param kind retained value shape
     */
    private InternalDiagValue(final Kind kind) {
        this.kind = Objects.requireNonNull(kind, "kind");
    }

    /**
     * Returns the stateless shared null representation.
     *
     * @return shared null diagnostic scalar
     */
    @PackageAccess(reason = "DiagValue owns the public factory; wider visibility would leak implementation storage.")
    static DiagValue nullValue() {
        return NULL;
    }

    /**
     * Creates one immutable text representation.
     *
     * @param value logical text
     *
     * @return hidden immutable text value
     */
    @PackageAccess(reason = "DiagValue owns the public factory; wider visibility would leak implementation storage.")
    static DiagValue text(final String value) {
        return new TextValue(Objects.requireNonNull(value, "value"));
    }

    /**
     * Creates one immutable Boolean representation.
     *
     * @param value Boolean content
     *
     * @return hidden immutable Boolean value
     */
    @PackageAccess(reason = "DiagValue owns the public factory; wider visibility would leak implementation storage.")
    static DiagValue bool(final boolean value) {
        return new BooleanValue(value);
    }

    /**
     * Creates one primitive-backed integral representation.
     *
     * @param value integral content
     *
     * @return primitive-backed numeric value
     */
    @PackageAccess(reason = "DiagValue owns the public factory; wider visibility would leak implementation storage.")
    static DiagValue number(final long value) {
        return new IntegralValue(value);
    }

    /**
     * Creates one primitive-backed finite float representation.
     *
     * @param value finite floating content
     *
     * @return primitive-backed numeric value
     */
    @PackageAccess(reason = "DiagValue owns the public factory; wider visibility would leak implementation storage.")
    static DiagValue number(final float value) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException("diagnostic number must be finite");
        return new FloatValue(value);
    }

    /**
     * Creates one primitive-backed finite double representation.
     *
     * @param value finite floating content
     *
     * @return primitive-backed numeric value
     */
    @PackageAccess(reason = "DiagValue owns the public factory; wider visibility would leak implementation storage.")
    static DiagValue number(final double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("diagnostic number must be finite");
        return new DoubleValue(value);
    }

    /**
     * Creates the narrowest lossless representation supported for a number implementation.
     *
     * @param value non-null number
     *
     * @return hidden immutable numeric value
     */
    @PackageAccess(reason = "DiagValue owns the public factory; wider visibility would leak implementation storage.")
    static DiagValue number(final Number value) {
        final Number required = Objects.requireNonNull(value, "value");
        if (LONG_BACKED_NUMBER_TYPES.contains(required.getClass())) {
            return number(required.longValue());
        }
        if (required instanceof Float floating) return number(floating.floatValue());
        if (required instanceof Double floating) return number(floating.doubleValue());
        if (required instanceof BigInteger || required instanceof BigDecimal) {
            return new ArbitraryNumberValue(required);
        }
        try {
            return new ArbitraryNumberValue(new BigDecimal(required.toString()));
        } catch (final NumberFormatException failure) {
            throw new IllegalArgumentException("diagnostic number has no decimal representation", failure);
        }
    }

    /**
     * Freezes captured items as an immutable ordered array.
     *
     * @param values captured items
     *
     * @return hidden immutable array
     */
    @PackageAccess(reason = "DiagValue owns the public factory; wider visibility would leak implementation storage.")
    static DiagValue array(final List<DiagValue> values) {
        return new ArrayValue(List.copyOf(values));
    }

    /**
     * Freezes captured fields as an immutable insertion-ordered object.
     *
     * @param values captured fields
     *
     * @return hidden immutable object
     */
    @PackageAccess(reason = "DiagValue owns the public factory; wider visibility would leak implementation storage.")
    static DiagValue object(final Map<String, DiagValue> values) {
        return new ObjectValue(Collections.unmodifiableMap(new LinkedHashMap<>(values)));
    }

    /**
     * Validates one logical, unescaped diagnostic object field name.
     *
     * <p>Escaping belongs to the selected output destination, not to the retained field identity.</p>
     *
     * @param value candidate field name
     *
     * @return validated field name
     *
     * @throws IllegalArgumentException when the field name is empty
     */
    @PackageAccess(
        reason = "Object capture and ordinary-map capture share field-name validation; private would duplicate the "
        + "rule, while protected or public access would expose an internal capture invariant."
    )
    static String requireFieldName(final String value) {
        final String required = Objects.requireNonNull(value, "field name");
        if (required.isEmpty()) throw new IllegalArgumentException("diagnostic field name must not be empty");
        return required;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final Kind getKind() {
        return kind;
    }

    /**
     * Returns the stable provider projection rather than an implementation identity string.
     *
     * @return stable provider projection useful during debugging
     */
    @Override
    public final String toString() {
        return toLogString();
    }

    /**
     * Null scalar implementation.
     */
    private static final class NullValue extends InternalDiagValue {
        /**
         * Creates the singleton null value.
         */
        private NullValue() {
            super(Kind.NULL);
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public @Nullable Object toNativeValue() {
            return null;
        }

        /**
         * Null values are represented by the shared singleton.
         */
        @Override
        public boolean equals(@Nullable final Object other) {
            return this == other;
        }

        /**
         * Returns a stable hash for the only null representation.
         *
         * @return stable null-value hash
         */
        @Override
        public int hashCode() {
            return Kind.NULL.hashCode();
        }
    }

    /**
     * Text scalar implementation.
     */
    private static final class TextValue extends InternalDiagValue {
        /**
         * Retained logical text.
         */
        private final String value;

        /**
         * Creates a text value from validated logical text.
         *
         * @param value retained text
         */
        private TextValue(final String value) {
            super(Kind.TEXT);
            this.value = value;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public String toNativeValue() {
            return value;
        }

        /**
         * Compares logical text content.
         */
        @Override
        public boolean equals(@Nullable final Object other) {
            return other instanceof TextValue text && value.equals(text.value);
        }

        /**
         * Returns the logical text-content hash.
         *
         * @return logical text hash
         */
        @Override
        public int hashCode() {
            return value.hashCode();
        }
    }

    /**
     * Boolean scalar implementation.
     */
    private static final class BooleanValue extends InternalDiagValue {
        /**
         * Retained primitive value.
         */
        private final boolean value;

        /**
         * Creates a Boolean value without boxed retained state.
         *
         * @param value retained Boolean
         */
        private BooleanValue(final boolean value) {
            super(Kind.BOOLEAN);
            this.value = value;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Boolean toNativeValue() {
            return value;
        }

        /**
         * Compares primitive Boolean content.
         */
        @Override
        public boolean equals(@Nullable final Object other) {
            return other instanceof BooleanValue bool && value == bool.value;
        }

        /**
         * Returns the primitive Boolean hash.
         *
         * @return primitive Boolean hash
         */
        @Override
        public int hashCode() {
            return Boolean.hashCode(value);
        }
    }

    /**
     * Long-backed integral scalar implementation.
     */
    private static final class IntegralValue extends InternalDiagValue {
        /**
         * Retained primitive value.
         */
        private final long value;

        /**
         * Creates an integral value without boxed retained state.
         *
         * @param value retained integer
         */
        private IntegralValue(final long value) {
            super(Kind.NUMBER);
            this.value = value;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Long toNativeValue() {
            return value;
        }

        /**
         * Compares primitive integral content.
         */
        @Override
        public boolean equals(@Nullable final Object other) {
            return other instanceof IntegralValue integral && value == integral.value;
        }

        /**
         * Returns the primitive integral hash.
         *
         * @return primitive integral hash
         */
        @Override
        public int hashCode() {
            return Long.hashCode(value);
        }
    }

    /**
     * Float-backed numeric scalar implementation.
     */
    private static final class FloatValue extends InternalDiagValue {
        /**
         * Retained primitive value.
         */
        private final float value;

        /**
         * Creates a finite float value without boxed retained state.
         *
         * @param value retained finite float
         */
        private FloatValue(final float value) {
            super(Kind.NUMBER);
            this.value = value;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Float toNativeValue() {
            return value;
        }

        /**
         * Compares exact primitive float content.
         */
        @Override
        public boolean equals(@Nullable final Object other) {
            return other instanceof FloatValue floating && Float.compare(value, floating.value) == 0;
        }

        /**
         * Returns the primitive float hash.
         *
         * @return primitive float hash
         */
        @Override
        public int hashCode() {
            return Float.hashCode(value);
        }
    }

    /**
     * Double-backed numeric scalar implementation.
     */
    private static final class DoubleValue extends InternalDiagValue {
        /**
         * Retained primitive value.
         */
        private final double value;

        /**
         * Creates a finite double value without boxed retained state.
         *
         * @param value retained finite double
         */
        private DoubleValue(final double value) {
            super(Kind.NUMBER);
            this.value = value;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Double toNativeValue() {
            return value;
        }

        /**
         * Compares exact primitive double content.
         */
        @Override
        public boolean equals(@Nullable final Object other) {
            return other instanceof DoubleValue floating && Double.compare(value, floating.value) == 0;
        }

        /**
         * Returns the primitive double hash.
         *
         * @return primitive double hash
         */
        @Override
        public int hashCode() {
            return Double.hashCode(value);
        }
    }

    /**
     * Arbitrary-precision numeric scalar implementation.
     */
    private static final class ArbitraryNumberValue extends InternalDiagValue {
        /**
         * Retained immutable arbitrary-precision number.
         */
        private final Number value;

        /**
         * Creates a value retaining an immutable arbitrary-precision number.
         *
         * @param value retained number
         */
        private ArbitraryNumberValue(final Number value) {
            super(Kind.NUMBER);
            this.value = value;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Number toNativeValue() {
            return value;
        }

        /**
         * Compares number implementation and content to preserve exact representation.
         */
        @Override
        public boolean equals(@Nullable final Object other) {
            return other instanceof ArbitraryNumberValue numeric && value.equals(numeric.value);
        }

        /**
         * Returns the retained arbitrary-precision representation's hash.
         *
         * @return arbitrary-precision number hash
         */
        @Override
        public int hashCode() {
            return value.hashCode();
        }
    }

    /**
     * Ordered array implementation.
     */
    private static final class ArrayValue extends InternalDiagValue {
        /**
         * Immutable retained items.
         */
        private final List<DiagValue> values;

        /**
         * Creates an ordered array around an immutable item snapshot.
         *
         * @param values retained items
         */
        private ArrayValue(final List<DiagValue> values) {
            super(Kind.ARRAY);
            this.values = values;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public List<DiagValue> toNativeValue() {
            return values;
        }

        /**
         * Compares ordered retained items.
         */
        @Override
        public boolean equals(@Nullable final Object other) {
            return other instanceof ArrayValue array && values.equals(array.values);
        }

        /**
         * Returns the ordered item hash.
         *
         * @return ordered item hash
         */
        @Override
        public int hashCode() {
            return values.hashCode();
        }
    }

    /**
     * Insertion-ordered object implementation.
     */
    private static final class ObjectValue extends InternalDiagValue {
        /**
         * Immutable retained fields.
         */
        private final Map<String, DiagValue> values;

        /**
         * Creates an object around an immutable insertion-ordered field snapshot.
         *
         * @param values retained fields
         */
        private ObjectValue(final Map<String, DiagValue> values) {
            super(Kind.OBJECT);
            this.values = values;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Map<String, DiagValue> toNativeValue() {
            return values;
        }

        /**
         * Compares retained field names, values and iteration-independent map content.
         */
        @Override
        public boolean equals(@Nullable final Object other) {
            return other instanceof ObjectValue object && values.equals(object.values);
        }

        /**
         * Returns the field-map hash.
         *
         * @return retained field-map hash
         */
        @Override
        public int hashCode() {
            return values.hashCode();
        }
    }
}
