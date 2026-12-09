// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Immediate single-root state machine backing {@link Loggable} capture.
 */
@PackageAccess(
    reason = "DiagValue delegates mutable capture to a separately testable package collaborator; private nesting "
    + "would couple value and builder concerns, while protected exposure would allow unsupported extension."
)
final class DiagValueCapture implements DiagValueWriter {
    /**
     * Reused argument label for writer values.
     */
    private static final String VALUE_ARGUMENT = "value";

    /**
     * Reserved field carrying a represented Java class name in a typed value envelope.
     */
    private static final String CLASS_FIELD = "$class";

    /**
     * Reserved field carrying the represented value in a typed value envelope.
     */
    private static final String VALUE_FIELD = "$value";

    /**
     * Captured root, null until the object writes it.
     */
    private @Nullable DiagValue root;

    /**
     * Whether the application has invoked its single permitted root-write operation.
     */
    private boolean rootWriteClaimed;

    /**
     * Creates an empty single-use capture state.
     */
    private DiagValueCapture() {
    }

    /**
     * Captures one object's synchronous immutable representation.
     *
     * @param value object controlling representation
     *
     * @return captured value
     */
    @PackageAccess(
        reason = "DiagValue is the sole capture entry point and needs this separate state machine; public or protected "
        + "access would expose incomplete writer lifecycle."
    )
    static DiagValue capture(final Loggable value) {
        final DiagValueCapture capture = new DiagValueCapture();
        Objects.requireNonNull(value, VALUE_ARGUMENT).writeLogValue(capture);
        return capture.requireRoot();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void writeNull() {
        claimRootWrite();
        root = DiagValue.nullValue();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void write(final String value) {
        claimRootWrite();
        root = DiagValue.text(value);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void write(final boolean value) {
        claimRootWrite();
        root = DiagValue.bool(value);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void write(final long value) {
        claimRootWrite();
        root = DiagValue.number(value);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void write(final float value) {
        claimRootWrite();
        root = DiagValue.number(value);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void write(final double value) {
        claimRootWrite();
        root = DiagValue.number(value);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void write(final Number value) {
        claimRootWrite();
        root = DiagValue.number(value);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void write(final Loggable value) {
        claimRootWrite();
        root = DiagValue.capture(Objects.requireNonNull(value, VALUE_ARGUMENT));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void writeTyped(final Class<?> instanceClass, final Loggable value) {
        claimRootWrite();
        root = captureTyped(instanceClass, DiagValue.capture(value), ClassNameForm.QUALIFIED);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void writeTyped(
        final Class<?> instanceClass,
        final Consumer<DiagValueWriter> value
    ) {
        claimRootWrite();
        root = captureTyped(instanceClass, captureValue(value), ClassNameForm.QUALIFIED);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void writeConciseTyped(final Class<?> instanceClass, final Loggable value) {
        claimRootWrite();
        root = captureTyped(instanceClass, DiagValue.capture(value), ClassNameForm.CONCISE);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void writeConciseTyped(
        final Class<?> instanceClass,
        final Consumer<DiagValueWriter> value
    ) {
        claimRootWrite();
        root = captureTyped(instanceClass, captureValue(value), ClassNameForm.CONCISE);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void writeObject(final Consumer<DiagObjectWriter> fields) {
        claimRootWrite();
        root = captureObject(fields);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void writeTypedObject(
        final Class<?> instanceClass,
        final Consumer<DiagObjectWriter> fields
    ) {
        claimRootWrite();
        root = captureTyped(instanceClass, captureObject(fields), ClassNameForm.QUALIFIED);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void writeConciseTypedObject(
        final Class<?> instanceClass,
        final Consumer<DiagObjectWriter> fields
    ) {
        claimRootWrite();
        root = captureTyped(instanceClass, captureObject(fields), ClassNameForm.CONCISE);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void writeArray(final Consumer<DiagArrayWriter> items) {
        claimRootWrite();
        root = captureArray(items);
    }

    /**
     * Claims the only root-write operation before application callback or value conversion executes.
     */
    private void claimRootWrite() {
        if (rootWriteClaimed) throw new IllegalStateException("Loggable wrote more than one diagnostic value");
        rootWriteClaimed = true;
    }

    /**
     * Returns the required captured root after a producer has completed.
     *
     * @return captured root
     *
     * @throws IllegalStateException when the producer did not write a value
     */
    private DiagValue requireRoot() {
        if (root == null) throw new IllegalStateException("Loggable did not write a diagnostic value");
        return root;
    }

    /**
     * Captures one callback-controlled scalar, array or object value.
     *
     * @param consumer immediate single-value producer
     *
     * @return immutable captured value
     */
    private static DiagValue captureValue(final Consumer<DiagValueWriter> consumer) {
        final DiagValueCapture capture = new DiagValueCapture();
        Objects.requireNonNull(consumer, VALUE_ARGUMENT).accept(capture);
        return capture.requireRoot();
    }

    /**
     * Captures one object callback and freezes its fields.
     *
     * @param consumer field producer
     *
     * @return immutable object
     */
    private static DiagValue captureObject(final Consumer<DiagObjectWriter> consumer) {
        final ObjectBuilder builder = new ObjectBuilder();
        try {
            Objects.requireNonNull(consumer, "fields").accept(builder);
            return InternalDiagValue.object(builder.values);
        } finally {
            builder.close();
        }
    }

    /**
     * Captures one array callback and freezes its items.
     *
     * @param consumer item producer
     *
     * @return immutable array
     */
    private static DiagValue captureArray(final Consumer<DiagArrayWriter> consumer) {
        final ArrayBuilder builder = new ArrayBuilder();
        try {
            Objects.requireNonNull(consumer, "items").accept(builder);
            return InternalDiagValue.array(builder.values);
        } finally {
            builder.close();
        }
    }

    /**
     * Wraps a captured value with an explicit Java class name without merging application fields.
     *
     * @param instanceClass represented application class
     * @param value already detached diagnostic value
     * @param classNameForm selected class-name representation
     *
     * @return immutable class/value envelope
     */
    // Immediate capture needs deterministic insertion order, not concurrency.
    @SuppressWarnings("PMD.UseConcurrentHashMap")
    private static DiagValue captureTyped(
        final Class<?> instanceClass,
        final DiagValue value,
        final ClassNameForm classNameForm
    ) {
        final Class<?> requiredClass = Objects.requireNonNull(instanceClass, "instanceClass");
        final String simpleName = requiredClass.getSimpleName();
        final String className = (
            classNameForm == ClassNameForm.CONCISE && !simpleName.isEmpty()
            ? simpleName
            : requiredClass.getName()
        );
        final Map<String, DiagValue> fields = new LinkedHashMap<>();
        fields.put(CLASS_FIELD, DiagValue.text(className));
        fields.put(VALUE_FIELD, Objects.requireNonNull(value, VALUE_ARGUMENT));
        return InternalDiagValue.object(fields);
    }

    /**
     * Selects the Java class-name representation in a typed diagnostic envelope.
     */
    private enum ClassNameForm {
        /**
         * Retains the fully qualified binary class name.
         */
        QUALIFIED,

        /**
         * Prefers the simple class name and falls back to the binary name when absent.
         */
        CONCISE,
    }

    /**
     * Shared use-after-callback guard for nested builders.
     */
    private abstract static class BuilderState {
        /**
         * Whether the owning callback has returned.
         */
        private boolean closed;

        /**
         * Creates an open callback-bound builder state.
         */
        @PackageAccess(
            reason = "Nested builders must invoke this inherited lifecycle constructor; private is not inherited, "
            + "while protected would overstate an extension surface beyond this package-owned capture machinery."
        )
        BuilderState() {
            super();
        }

        /**
         * Rejects a writer retained beyond its callback.
         */
        @PackageAccess(
            reason = "Nested builders share this inherited lifetime check; private is not inherited, while protected "
            + "would overstate an extension surface beyond this package-owned capture machinery."
        )
        final void requireOpen() {
            if (closed) throw new IllegalStateException("diagnostic value writer escaped its callback");
        }

        /**
         * Ends the callback lifetime.
         */
        @PackageAccess(
            reason = "The capture owner ends each nested builder callback through this inherited operation; private "
            + "is not inherited, while protected would overstate an extension surface."
        )
        final void close() {
            closed = true;
        }
    }

    /**
     * Mutable object state confined to one immediate callback.
     */
    private static final class ObjectBuilder extends BuilderState implements DiagObjectWriter {
        /**
         * Captured fields in declaration order.
         */
        @SuppressWarnings("PMD.UseConcurrentHashMap") // Immediate callback confinement is deliberately single-threaded.
        private final Map<String, DiagValue> values = new LinkedHashMap<>();

        /**
         * Creates an empty object builder.
         */
        private ObjectBuilder() {
            super();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter putNull(final String name) {
            return storeValue(name, DiagValue.nullValue());
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter put(final String name, final String value) {
            return storeValue(name, DiagValue.text(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter put(final String name, final boolean value) {
            return storeValue(name, DiagValue.bool(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter put(final String name, final long value) {
            return storeValue(name, DiagValue.number(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter put(final String name, final float value) {
            return storeValue(name, DiagValue.number(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter put(final String name, final double value) {
            return storeValue(name, DiagValue.number(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter put(final String name, final Number value) {
            return storeValue(name, DiagValue.number(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter put(final String name, @Nullable final Object value) {
            return storeValue(name, DiagValue.capture(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter put(final String name, final Loggable value) {
            return storeValue(name, DiagValue.capture(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter putTyped(
            final String name,
            final Class<?> instanceClass,
            final Loggable value
        ) {
            return storeValue(
                name,
                captureTyped(instanceClass, DiagValue.capture(value), ClassNameForm.QUALIFIED)
            );
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter putTyped(
            final String name,
            final Class<?> instanceClass,
            final Consumer<DiagValueWriter> value
        ) {
            return storeValue(name, captureTyped(instanceClass, captureValue(value), ClassNameForm.QUALIFIED));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter putConciseTyped(
            final String name,
            final Class<?> instanceClass,
            final Loggable value
        ) {
            return storeValue(
                name,
                captureTyped(instanceClass, DiagValue.capture(value), ClassNameForm.CONCISE)
            );
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter putConciseTyped(
            final String name,
            final Class<?> instanceClass,
            final Consumer<DiagValueWriter> value
        ) {
            return storeValue(name, captureTyped(instanceClass, captureValue(value), ClassNameForm.CONCISE));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter putObject(
            final String name,
            final Consumer<DiagObjectWriter> fields
        ) {
            return storeValue(name, captureObject(fields));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter putTypedObject(
            final String name,
            final Class<?> instanceClass,
            final Consumer<DiagObjectWriter> fields
        ) {
            return storeValue(name, captureTyped(instanceClass, captureObject(fields), ClassNameForm.QUALIFIED));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter putConciseTypedObject(
            final String name,
            final Class<?> instanceClass,
            final Consumer<DiagObjectWriter> fields
        ) {
            return storeValue(name, captureTyped(instanceClass, captureObject(fields), ClassNameForm.CONCISE));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagObjectWriter putArray(final String name, final Consumer<DiagArrayWriter> items) {
            return storeValue(name, captureArray(items));
        }

        /**
         * Adds one uniquely named field.
         *
         * @param name field name
         * @param value field value
         *
         * @return this same callback-bound writer
         */
        private DiagObjectWriter storeValue(final String name, final DiagValue value) {
            requireOpen();
            final String required = InternalDiagValue.requireFieldName(name);
            if (values.containsKey(required)) {
                throw new IllegalArgumentException("duplicate diagnostic field " + required);
            }
            values.put(required, Objects.requireNonNull(value, VALUE_ARGUMENT));
            return this;
        }
    }

    /**
     * Mutable array state confined to one immediate callback.
     */
    private static final class ArrayBuilder extends BuilderState implements DiagArrayWriter {
        /**
         * Captured items in encounter order.
         */
        private final List<DiagValue> values = new ArrayList<>();

        /**
         * Creates an empty array builder.
         */
        private ArrayBuilder() {
            super();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter addNull() {
            return storeValue(DiagValue.nullValue());
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter add(final String value) {
            return storeValue(DiagValue.text(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter add(final boolean value) {
            return storeValue(DiagValue.bool(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter add(final long value) {
            return storeValue(DiagValue.number(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter add(final float value) {
            return storeValue(DiagValue.number(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter add(final double value) {
            return storeValue(DiagValue.number(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter add(final Number value) {
            return storeValue(DiagValue.number(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter add(@Nullable final Object value) {
            return storeValue(DiagValue.capture(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter add(final Loggable value) {
            return storeValue(DiagValue.capture(value));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter addTyped(final Class<?> instanceClass, final Loggable value) {
            return storeValue(
                captureTyped(instanceClass, DiagValue.capture(value), ClassNameForm.QUALIFIED)
            );
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter addTyped(
            final Class<?> instanceClass,
            final Consumer<DiagValueWriter> value
        ) {
            return storeValue(captureTyped(instanceClass, captureValue(value), ClassNameForm.QUALIFIED));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter addConciseTyped(final Class<?> instanceClass, final Loggable value) {
            return storeValue(
                captureTyped(instanceClass, DiagValue.capture(value), ClassNameForm.CONCISE)
            );
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter addConciseTyped(
            final Class<?> instanceClass,
            final Consumer<DiagValueWriter> value
        ) {
            return storeValue(captureTyped(instanceClass, captureValue(value), ClassNameForm.CONCISE));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter addObject(final Consumer<DiagObjectWriter> fields) {
            return storeValue(captureObject(fields));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter addTypedObject(
            final Class<?> instanceClass,
            final Consumer<DiagObjectWriter> fields
        ) {
            return storeValue(captureTyped(instanceClass, captureObject(fields), ClassNameForm.QUALIFIED));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter addConciseTypedObject(
            final Class<?> instanceClass,
            final Consumer<DiagObjectWriter> fields
        ) {
            return storeValue(captureTyped(instanceClass, captureObject(fields), ClassNameForm.CONCISE));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DiagArrayWriter addArray(final Consumer<DiagArrayWriter> items) {
            return storeValue(captureArray(items));
        }

        /**
         * Adds one captured value after checking callback lifetime.
         *
         * @param value value to append
         *
         * @return this same callback-bound writer
         */
        private DiagArrayWriter storeValue(final DiagValue value) {
            requireOpen();
            values.add(Objects.requireNonNull(value, VALUE_ARGUMENT));
            return this;
        }
    }
}
