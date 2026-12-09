// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * Unit evidence for the single-root, structured, primitive, bulk, null and escaping value-writer contracts.
 */
final class DiagValueWriterTest {
    /**
     * Creates one JUnit-owned test instance.
     */
    DiagValueWriterTest() {
    }

    /**
     * A root writer requires one value-producing operation and rejects every later attempt.
     */
    @Test
    void requiresExactlyOneRootValue() {
        assertThrows(
            IllegalStateException.class,
            () -> DiagValue.capture(new MissingRootValue()),
            "capture must reject a missing root value"
        );
        assertThrows(
            IllegalStateException.class,
            () -> DiagValue.capture(new RepeatedRootValue()),
            "capture must reject a second root value"
        );
    }

    /**
     * Primitive overloads avoid decimal conversion while fluent maps and arrays preserve source order.
     *
     * <p>The maps are method-confined and their insertion order is part of the oracle, so replacing them with a
     * concurrent map would weaken the test.</p>
     */
    @Test
    @SuppressWarnings("PMD.UseConcurrentHashMap")
    void preservesPrimitiveAndBulkValues() {
        final Map<String, String> text = new LinkedHashMap<>();
        text.put("first", "one");
        text.put("second", "two");
        final Map<String, Number> numbers = new LinkedHashMap<>();
        numbers.put("bigInteger", new BigInteger("9223372036854775808"));
        numbers.put("bigDecimal", new BigDecimal("1.250"));

        final DiagValue value = DiagValue.capture(new PrimitiveBulkValue(text, numbers));

        assertEquals(
            "{\"byte\":1,\"short\":2,\"character\":\"A\",\"integer\":4,\"long\":5,"
            + "\"float\":6.5,\"double\":7.5,\"first\":\"one\",\"second\":\"two\","
            + "\"bigInteger\":9223372036854775808,\"bigDecimal\":1.250,"
            + "\"items\":[8,9,\"ten\",null,true]}",

            value.toLogString(),
            "primitive and bulk writers must preserve types and insertion order"
        );
    }

    /**
     * Root map and container conveniences delegate to the same structured writer semantics.
     *
     * <p>The map is method-confined and its insertion order is part of the oracle, so replacing it with a
     * concurrent map would weaken the test.</p>
     */
    @Test
    @SuppressWarnings("PMD.UseConcurrentHashMap")
    void writesRootMapsAndContainers() {
        final Map<String, Object> general = new LinkedHashMap<>();
        general.put("text", "value");
        general.put("absent", null);

        final List<String> actual = List.of(
            capture(writer -> writer.writeMap(general)).toLogString(),
            capture(writer -> writer.writeTextMap(Map.of("text", "value"))).toLogString(),
            capture(writer -> writer.writeBooleanMap(Map.of("flag", true))).toLogString(),
            capture(writer -> writer.writeNumberMap(Map.of("count", 2))).toLogString(),
            capture(writer -> writer.writeCharacterMap(Map.of("letter", 'A'))).toLogString(),
            capture(writer -> writer.writeLoggableMap(Map.of("safe", new TextLoggable()))).toLogString(),
            capture(writer -> writer.writeArray(List.of("a", "b"))).toLogString(),
            capture(writer -> writer.writeArray(new Object[] { "a", null })).toLogString(),
            capture(writer -> writer.writeArray(new boolean[] { true, false })).toLogString(),
            capture(writer -> writer.writeArray(new byte[] { 1, 2 })).toLogString(),
            capture(writer -> writer.writeArray(new short[] { 3, 4 })).toLogString(),
            capture(writer -> writer.writeArray(new char[] { 'A', 'B' })).toLogString(),
            capture(writer -> writer.writeArray(new int[] { 5, 6 })).toLogString(),
            capture(writer -> writer.writeArray(new long[] { 7, 8 })).toLogString(),
            capture(writer -> writer.writeArray(new float[] { 1.5F, 2.5F })).toLogString(),
            capture(writer -> writer.writeArray(new double[] { 3.5D, 4.5D })).toLogString()
        );

        assertEquals(
            List.of(
                "{\"text\":\"value\",\"absent\":null}",
                "{\"text\":\"value\"}",
                "{\"flag\":true}",
                "{\"count\":2}",
                "{\"letter\":\"A\"}",
                "{\"safe\":\"safe summary\"}",
                "[\"a\",\"b\"]",
                "[\"a\",null]",
                "[true,false]",
                "[1,2]",
                "[3,4]",
                "[\"A\",\"B\"]",
                "[5,6]",
                "[7,8]",
                "[1.5,2.5]",
                "[3.5,4.5]"
            ),
            actual,
            "each map and array convenience must retain the common structured-value semantics"
        );
    }

    /**
     * Root, object and array writers capture loggable values and apply one class/value envelope convention.
     */
    // Repeated field and JSON fragments keep this exact rendering oracle local.
    @Test
    @SuppressWarnings("PMD.AvoidDuplicateLiterals")
    void writesLoggableAndTypedValuesAtEveryWriterLevel() {
        final String qualifiedTextType = TextLoggable.class.getName();
        final String qualifiedObjectType = TypedOwner.class.getName();
        final String qualifiedTypedType = FullyTypedValue.class.getName();
        final List<String> actual = List.of(
            capture(writer -> writer.write(new TextLoggable())).toLogString(),
            capture(writer -> writer.writeTyped(TextLoggable.class, new TextLoggable())).toLogString(),
            capture(writer -> writer.writeConciseTyped(TextLoggable.class, new TextLoggable())).toLogString(),
            capture(
                writer -> writer.writeTypedObject(
                    TypedOwner.class,
                    fields -> fields.put("answer", 42)
                )
            ).toLogString(),
            capture(
                writer -> writer.writeConciseTypedObject(
                    TypedOwner.class,
                    fields -> fields.put("answer", 42)
                )
            ).toLogString(),
            capture(
                writer -> writer.writeObject(
                    fields -> fields
                    .put("plain", new TextLoggable())
                    .putTyped("typed", TextLoggable.class, new TextLoggable())
                    .putConciseTyped("concise", TextLoggable.class, new TextLoggable())
                    .putTypedObject("object", TypedOwner.class, nested -> nested.put("answer", 42))
                    .putConciseTypedObject("conciseObject", TypedOwner.class, nested -> nested.put("answer", 42))
                )
            ).toLogString(),
            capture(
                writer -> writer.writeArray(
                    items -> items
                    .add(new TextLoggable())
                    .addTyped(TextLoggable.class, new TextLoggable())
                    .addConciseTyped(TextLoggable.class, new TextLoggable())
                    .addTypedObject(TypedOwner.class, fields -> fields.put("answer", 42))
                    .addConciseTypedObject(TypedOwner.class, fields -> fields.put("answer", 42))
                )
            ).toLogString(),
            DiagValue.capture(new FullyTypedValue()).toLogString(),
            DiagValue.capture(new ConciselyTypedValue()).toLogString()
        );

        assertEquals(
            List.of(
                "safe summary",
                "{\"$class\":\"" + qualifiedTextType + "\",\"$value\":\"safe summary\"}",
                "{\"$class\":\"TextLoggable\",\"$value\":\"safe summary\"}",
                "{\"$class\":\"" + qualifiedObjectType + "\",\"$value\":{\"answer\":42}}",
                "{\"$class\":\"TypedOwner\",\"$value\":{\"answer\":42}}",

                "{\"plain\":\"safe summary\","
                + "\"typed\":{\"$class\":\""
                + qualifiedTextType
                + "\",\"$value\":\"safe summary\"},"
                + "\"concise\":{\"$class\":\"TextLoggable\",\"$value\":\"safe summary\"},"
                + "\"object\":{\"$class\":\""
                + qualifiedObjectType
                + "\",\"$value\":{\"answer\":42}},"
                + "\"conciseObject\":{\"$class\":\"TypedOwner\",\"$value\":{\"answer\":42}}}",

                "[\"safe summary\",{\"$class\":\""
                + qualifiedTextType
                + "\",\"$value\":\"safe summary\"},"
                + "{\"$class\":\"TextLoggable\",\"$value\":\"safe summary\"},"
                + "{\"$class\":\""
                + qualifiedObjectType
                + "\",\"$value\":{\"answer\":42}},"
                + "{\"$class\":\"TypedOwner\",\"$value\":{\"answer\":42}}]",

                "{\"$class\":\"" + qualifiedTypedType + "\",\"$value\":{\"answer\":42}}",
                "{\"$class\":\"ConciselyTypedValue\",\"$value\":{\"answer\":42}}"
            ),
            actual,
            "every writer level must retain controlled values and the common typed envelope"
        );
    }

    /**
     * Snapshot detachment remains authoritative even through explicitly loggable writer overloads.
     */
    @Test
    void preservesSnapshotPrecedenceForLoggableOverloads() {
        final SnapshotPreferredValue value = new SnapshotPreferredValue();

        assertEquals(
            List.of(
                "snapshot",
                "{\"nested\":\"snapshot\"}",
                "[\"snapshot\"]"
            ),
            List.of(
                capture(writer -> writer.write(value)).toLogString(),
                capture(writer -> writer.writeObject(fields -> fields.put("nested", value))).toLogString(),
                capture(writer -> writer.writeArray(items -> items.add(value))).toLogString()
            ),
            "snapshot sources must detach their selected logging value before direct Loggable rendering"
        );
    }

    /**
     * Convenience contracts expose either deliberate omission or process-local identity without object state.
     */
    @Test
    void writesStateFreeConvenienceRepresentations() {
        final IdentityOnlyValue identityOnly = new IdentityOnlyValue();
        final String expectedIdentityHash = Integer.toUnsignedString(System.identityHashCode(identityOnly), 16);
        final ConciseIdentityOnlyValue conciseIdentityOnly = new ConciseIdentityOnlyValue();
        final String expectedConciseIdentityHash = Integer.toUnsignedString(
            System.identityHashCode(conciseIdentityOnly),
            16
        );

        assertEquals(
            "<<omitted:" + OmittedValue.class.getName() + ">>",

            DiagValue.capture(new OmittedValue()).toLogString(),
            "omitted values must identify omission and type without exposing state"
        );
        assertEquals(
            "<<omitted:ConciseOmittedValue>>",
            DiagValue.capture(new ConciseOmittedValue()).toLogString(),
            "concise omitted values must expose only the omission marker and simple type name"
        );
        assertEquals(
            "<<"
            + IdentityOnlyValue.class.getName()
            + ':'
            + expectedIdentityHash
            + ">>",

            DiagValue.capture(identityOnly).toLogString(),
            "identity-only values must expose only type and process-local identity hash"
        );
        assertEquals(
            "<<ConciseIdentityOnlyValue:" + expectedConciseIdentityHash + ">>",
            DiagValue.capture(conciseIdentityOnly).toLogString(),
            "concise identity-only values must expose only simple type and process-local identity hash"
        );
    }

    /**
     * Null and literal null text remain distinct while the compact JSON boundary escapes names and values.
     */
    @Test
    void escapesOnlyAtRenderingBoundary() {
        final DiagValue value = DiagValue.capture(new EscapedStructuredValue());

        assertEquals(
            "{\"absent\":null,\"literal\":\"null\","
            + "\"quote\\\"\\\\\\n\":\"line\\n\\\"quoted\\\"\\\\tab\\t\"}",

            value.toLogString(),
            "rendering must escape logical field names and values only at the text boundary"
        );
        assertEquals(
            DiagValue.Kind.NULL,
            DiagValue.nullValue().getKind(),
            "the null scalar must retain its distinct kind"
        );
        assertEquals(
            DiagValue.Kind.TEXT,
            DiagValue.text("null").getKind(),
            "the literal text null must remain text"
        );
        assertThrows(
            NullPointerException.class,
            () -> DiagValue.text(null),
            "the text factory must not collapse Java null into the diagnostic null scalar"
        );
    }

    /**
     * Captures one root-writer action through the public loggable-object boundary.
     *
     * @param action root write operation
     *
     * @return captured immutable value
     */
    private static DiagValue capture(final Consumer<DiagValueWriter> action) {
        return DiagValue.capture(new WriterActionValue(action));
    }

    /**
     * Negative fixture that violates the required root-value lower bound.
     */
    private static final class MissingRootValue implements Loggable {
        /**
         * Creates one stateless negative fixture.
         */
        private MissingRootValue() {
        }

        /**
         * Deliberately writes no value for negative evidence.
         *
         * @param writer writer whose presence proves the callback ran
         */
        @Override
        public void writeLogValue(final DiagValueWriter writer) {
            assertNotNull(writer, "capture must invoke the value writer callback");
        }
    }

    /**
     * Secret-like fixture whose state is intentionally absent from diagnostics.
     */
    private static final class OmittedValue implements OmittedLoggable {
        /**
         * Creates one state-free omission fixture.
         */
        private OmittedValue() {
        }
    }

    /**
     * Secret-like fixture using the shorter simple-type omission marker.
     */
    private static final class ConciseOmittedValue implements ConciseOmittedLoggable {
        /**
         * Creates one concise state-free omission fixture.
         */
        private ConciseOmittedValue() {
        }
    }

    /**
     * Generic-instance fixture represented only by type and process-local identity.
     */
    private static final class IdentityOnlyValue implements IdentityLoggable {
        /**
         * Creates one state-free process-identity fixture.
         */
        private IdentityOnlyValue() {
        }
    }

    /**
     * Generic-instance fixture using the shorter simple-type process identity marker.
     */
    private static final class ConciseIdentityOnlyValue implements ConciseIdentityLoggable {
        /**
         * Creates one concise state-free process-identity fixture.
         */
        private ConciseIdentityOnlyValue() {
        }
    }

    /**
     * Negative fixture that violates the required root-value upper bound.
     */
    private static final class RepeatedRootValue implements Loggable {
        /**
         * Creates one stateless negative fixture.
         */
        private RepeatedRootValue() {
        }

        /**
         * Deliberately attempts two root writes.
         *
         * @param writer single-root writer under test
         */
        @Override
        public void writeLogValue(final DiagValueWriter writer) {
            writer.writeNull();
            writer.write("second");
        }
    }

    /**
     * Fixture exercising every primitive family and the fluent bulk contracts.
     */
    private static final class PrimitiveBulkValue implements Loggable {
        /**
         * Ordered text fields supplied to a typed map convenience method.
         */
        private final Map<String, String> text;

        /**
         * Ordered arbitrary-precision fields supplied to a typed map convenience method.
         */
        private final Map<String, Number> numbers;

        /**
         * Creates one structured fixture.
         *
         * @param text ordered text fields
         * @param numbers ordered numeric fields
         */
        private PrimitiveBulkValue(final Map<String, String> text, final Map<String, Number> numbers) {
            this.text = Collections.unmodifiableMap(new LinkedHashMap<>(text));
            this.numbers = Collections.unmodifiableMap(new LinkedHashMap<>(numbers));
        }

        /**
         * Writes primitive scalars, map fields and bulk array values.
         *
         * @param writer single-root writer under test
         */
        @Override
        public void writeLogValue(final DiagValueWriter writer) {
            writer.writeObject(
                fields -> fields
                .put("byte", (byte) 1)
                .put("short", (short) 2)
                .put("character", 'A')
                .put("integer", 4)
                .put("long", 5L)
                .put("float", 6.5F)
                .put("double", 7.5D)
                .putTextFields(text)
                .putNumberFields(numbers)
                .putArray(
                    "items",
                    items -> items.addAll(new int[] { 8, 9 }).addAll(Arrays.asList("ten", null, true))
                )
            );
        }
    }

    /**
     * Fixture proving logical values are escaped by the selected rendering boundary.
     */
    private static final class EscapedStructuredValue implements Loggable {
        /**
         * Creates one stateless escaping fixture.
         */
        private EscapedStructuredValue() {
        }

        /**
         * Supplies deliberately unescaped logical field names and values.
         *
         * @param writer single-root writer under test
         */
        @Override
        public void writeLogValue(final DiagValueWriter writer) {
            writer.writeObject(
                fields -> fields
                .putNull("absent")
                .put("literal", "null")
                .put("quote\"\\\n", "line\n\"quoted\"\\tab\t")
            );
        }
    }

    /**
     * Test adapter making one root writer operation reusable across convenience cases.
     */
    private static final class WriterActionValue implements Loggable {
        /**
         * Root write operation selected by the test case.
         */
        private final Consumer<DiagValueWriter> action;

        /**
         * Creates one operation-backed value.
         *
         * @param action root write operation
         */
        private WriterActionValue(final Consumer<DiagValueWriter> action) {
            this.action = action;
        }

        /**
         * Runs the selected root write operation.
         *
         * @param writer writer under test
         */
        @Override
        public void writeLogValue(final DiagValueWriter writer) {
            action.accept(writer);
        }
    }

    /**
     * Text-only value used by the root loggable-map convenience.
     */
    private static final class TextLoggable implements Loggable {
        /**
         * Creates one stateless text value.
         */
        private TextLoggable() {
        }

        /**
         * Returns the safe diagnostic text selected by this object.
         *
         * @return safe text
         */
        @Override
        public String toLoggableString() {
            return "safe summary";
        }
    }

    /**
     * Marker type used when a lambda-built value needs an explicit represented class.
     */
    private static final class TypedOwner {
        /**
         * Prevents construction of the marker type.
         */
        private TypedOwner() {
        }
    }

    /**
     * Fixture whose typed convention uses a fully qualified class name.
     */
    private static final class FullyTypedValue implements TypedLoggable {
        /**
         * Creates one stateless typed fixture.
         */
        private FullyTypedValue() {
        }

        /**
         * Writes content without manually repeating the fixture class.
         *
         * @param writer content writer
         */
        @Override
        public void writeLogContent(final DiagValueWriter writer) {
            writer.writeObject(fields -> fields.put("answer", 42));
        }
    }

    /**
     * Fixture whose typed convention uses a concise class name.
     */
    private static final class ConciselyTypedValue implements ConciseTypedLoggable {
        /**
         * Creates one stateless concise typed fixture.
         */
        private ConciselyTypedValue() {
        }

        /**
         * Writes content without manually repeating the fixture class.
         *
         * @param writer content writer
         */
        @Override
        public void writeLogContent(final DiagValueWriter writer) {
            writer.writeObject(fields -> fields.put("answer", 42));
        }
    }

    /**
     * Mutable-source analogue proving that snapshot selection precedes direct Loggable rendering.
     */
    private static final class SnapshotPreferredValue implements Loggable, LoggableSnapshotSource {
        /**
         * Creates one stateless precedence fixture.
         */
        private SnapshotPreferredValue() {
        }

        /**
         * Supplies the direct value that must lose to the snapshot contract.
         *
         * @return direct representation
         */
        @Override
        public String toLoggableString() {
            return "direct";
        }

        /**
         * Supplies the authoritative detached representation.
         *
         * @return detached snapshot
         */
        @Override
        public Loggable snapshotForLogging() {
            return new SnapshotValue();
        }
    }

    /**
     * Detached snapshot selected by {@link SnapshotPreferredValue}.
     */
    private static final class SnapshotValue implements Loggable {
        /**
         * Creates one stateless snapshot.
         */
        private SnapshotValue() {
        }

        /**
         * Returns the snapshot oracle text.
         *
         * @return snapshot text
         */
        @Override
        public String toLoggableString() {
            return "snapshot";
        }
    }
}
