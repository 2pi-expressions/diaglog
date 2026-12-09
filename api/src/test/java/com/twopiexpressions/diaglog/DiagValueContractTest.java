// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * Verifies equality, lifetime, and typed overloads on the public captured value contract.
 */
final class DiagValueContractTest {
    /**
     * Creates the test fixture used by JUnit.
     */
    DiagValueContractTest() {
    }

    /**
     * Checks boxed scalars through all three public writer positions.
     */
    @Test
    void writesBoxedScalarsWithoutLosingWidthsOrKinds() {
        final Byte small = (byte) 3;
        final Short medium = (short) 320;
        final Integer integer = 6_000;
        final Long large = 4_000_000_000L;
        final Float single = 1.25F;
        final Double decimal = 2.5;
        final Boolean flag = Boolean.FALSE;
        final Character letter = 'λ';
        final List<DiagValue> expected = List.of(
            DiagValue.number((byte) 3),
            DiagValue.number((short) 320),
            DiagValue.number(6_000),
            DiagValue.number(4_000_000_000L),
            DiagValue.number(1.25F),
            DiagValue.number(2.5),
            DiagValue.bool(false),
            DiagValue.text("λ")
        );
        final List<DiagValue> roots = List.of(
            capture(writer -> writer.write(small)),
            capture(writer -> writer.write(medium)),
            capture(writer -> writer.write(integer)),
            capture(writer -> writer.write(large)),
            capture(writer -> writer.write(single)),
            capture(writer -> writer.write(decimal)),
            capture(writer -> writer.write(flag)),
            capture(writer -> writer.write(letter))
        );
        final DiagValue array = capture(writer -> writer.writeArray(
            items ->
            items.add(small).add(medium).add(integer).add(large).add(single).add(decimal).add(flag).add(letter)
        ));
        final DiagValue object = capture(writer -> writer.writeObject(
            fields ->
            fields.put("a", small).put("b", medium).put("c", integer).put("d", large).put("e", single)
            .put("f", decimal).put("g", flag).put("h", letter)
        ));
        assertEquals(expected, roots, "root overloads must preserve each scalar representation");
        assertEquals(expected, array.toNativeValue(), "array items must preserve the same scalar representations");
        assertEquals(
            DiagValue.capture(Map.of(
                "a", expected.get(0),
                "b", expected.get(1),
                "c", expected.get(2),
                "d", expected.get(3),
                "e", expected.get(4),
                "f", expected.get(5),
                "g", expected.get(6),
                "h", expected.get(7)
            )),
            object,
            "object fields must preserve the same scalar representations"
        );
    }

    /**
     * Checks equality as a contract across independently captured equal and unequal values.
     */
    @Test
    void preservesExactValueEqualityAndHashing() {
        final List<DiagValue> actual = List.of(
            DiagValue.nullValue(),
            DiagValue.text("λ"),
            DiagValue.bool(true),
            DiagValue.number((byte) 4),
            DiagValue.number(-0.0F),
            DiagValue.number(-0.0),
            DiagValue.number(new BigDecimal("4.50")),
            DiagValue.capture(List.of(1, 2)),
            DiagValue.capture(Map.of("a", 1, "b", 2))
        );
        final List<DiagValue> same = List.of(
            DiagValue.capture(null),
            DiagValue.capture("λ"),
            DiagValue.capture(true),
            DiagValue.number((short) 4),
            DiagValue.capture(-0.0F),
            DiagValue.capture(-0.0),
            DiagValue.capture(new BigDecimal("4.50")),
            DiagValue.capture(new int[] { 1, 2 }),
            DiagValue.capture(Map.of("b", 2, "a", 1))
        );
        final List<DiagValue> different = List.of(
            DiagValue.text("null"),
            DiagValue.text("other"),
            DiagValue.bool(false),
            DiagValue.number(5),
            DiagValue.number(0.0F),
            DiagValue.number(0.0),
            DiagValue.number(new BigDecimal("4.5")),
            DiagValue.capture(List.of(2, 1)),
            DiagValue.capture(Map.of("a", 1))
        );
        for (int index = 0; index < actual.size(); index++) {
            final DiagValue value = actual.get(index);
            final String kind = value.toString();
            assertEquals(same.get(index), value, kind);
            assertEquals(same.get(index).hashCode(), value.hashCode(), kind);
            assertNotEquals(different.get(index), value, kind);
            assertNotEquals(value, "unrelated carrier", kind);
        }
        assertNull(DiagValue.nullValue().toNativeValue(), "logical null has a native Java null representation");
        assertThrows(
            IllegalArgumentException.class,
            () -> DiagValue.number(Float.NaN),
            "nonfinite float cannot be represented as a native diagnostic number"
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> DiagValue.number(Double.POSITIVE_INFINITY),
            "nonfinite double cannot be represented as a native diagnostic number"
        );
    }

    /**
     * Distinguishes typed nested structures, explicit null, and writes attempted after a callback has ended.
     */
    @Test
    void expiresWritersAndPreservesNestedBuilderValues() {
        final AtomicReference<DiagArrayWriter> retained = new AtomicReference<>();
        final DiagValue value = capture(writer -> writer.writeArray(items -> {
            retained.set(items);

            items.addNull()
            .add((Object) new int[] { 2, 3 })
            .addTyped(String.class, nested -> nested.write("qualified"))
            .addConciseTyped(String.class, nested -> nested.write("concise"))
            .addArray(inner -> inner.add(true))
            .addObject(
                    fields -> fields.putObject("object", object -> object.put("value", 7))
                    .putTyped("typed", String.class, nested -> nested.write("qualified"))
                    .putConciseTyped("short", String.class, nested -> nested.write("concise"))
            );
        }));
        assertTrue(value.toLogString().startsWith("[null,[2,3]"), "explicit null and array retain distinct shapes");
        assertTrue(
            value.toLogString().contains("\"$class\":\"java.lang.String\""), "qualified callback must retain its type"
        );
        assertTrue(
            value.toLogString().contains("\"object\":{\"value\":7}"), "nested fields must retain their structure"
        );
        assertThrows(
            IllegalStateException.class,
            () -> retained.get().add(true),
            "a captured writer must reject use after its producing callback ends"
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> capture(writer -> writer.writeObject(
                fields ->
                fields.put("duplicate", true).put("duplicate", false)
            )),
            "duplicate field writes must fail rather than conceal the first value"
        );
    }

    /**
     * Checks deliberate omission through explicit writer dispatch as well as through generic capture.
     */
    @Test
    void explicitOmissionWritersMatchTheCapturePolicy() {
        final OmittedLoggable qualified = new OmittedLoggable() { };
        final ConciseOmittedLoggable concise = new ConciseOmittedLoggable() { };
        assertEquals(
            DiagValue.capture(qualified),
            capture(qualified::writeLogValue),
            "the qualified omission must survive invoking its writer directly"
        );
        assertEquals(
            DiagValue.capture(concise),
            capture(concise::writeLogValue),
            "the concise omission must survive invoking its writer directly"
        );
        assertSame(DiagValue.nullValue(), DiagValue.capture(null), "capturing Java null can reuse the null singleton");
    }

    /**
     * A diagnostic snapshot keeps exact numbers and explicitly renders non-finite inputs as text.
     */
    @Test
    void snapshotsNonStandardNumericInputs() {
        final LongAdder source = new LongAdder();
        source.add(9_007_199_254_740_993L);
        final DiagValue exact = DiagValue.capture(source);
        source.increment();

        assertEquals(
            new BigDecimal("9007199254740993"),
            exact.toNativeValue(),
            "custom Numbers must retain their exact decimal value after the source mutates"
        );
        assertEquals(
            List.of(DiagValue.text("NaN"), DiagValue.text("-Infinity")),
            DiagValue.capture(List.of(Float.NaN, Double.NEGATIVE_INFINITY)).toNativeValue(),
            "non-finite diagnostic values must survive as text in a structured array"
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> DiagValue.capture(Map.of(7, "invalid object key")),
            "automatic map capture must reject non-text keys without stringifying them"
        );
    }

    /**
     * Provider text escapes visual controls and preserves ordinary adjacent supplementary characters.
     */
    @Test
    void escapesLayoutAndTerminalControlsAtTheProviderBoundary() {
        final String logicalText = "before\r\u2028\u2066\u061c\u200e\u200f\u001b after 😀";
        assertEquals(
            "before\\r\\u{2028}\\u{2066}\\u{61c}\\u{200e}\\u{200f}\\u{1b} after 😀",
            DiagProviderCapture.lineText(logicalText),
            "physical line breaks and direction controls must be escaped without losing ordinary text"
        );
    }

    /**
     * The direct writer overloads retain exact arbitrary-precision values in all positions.
     */
    @Test
    void writesArbitraryPrecisionDirectlyInsideAndOutsideContainers() {
        final BigInteger integer = new BigInteger("9223372036854775809");
        final BigDecimal decimal = new BigDecimal("0.000001000000000000000001");
        assertEquals(integer, capture(writer -> writer.write(integer)).toNativeValue(), "exact integer root");
        assertEquals(decimal, capture(writer -> writer.write(decimal)).toNativeValue(), "exact decimal root");
        final DiagValue array = capture(writer -> writer.writeArray(
            items -> items.add(integer).add(decimal).add((Object) null)
        ));
        assertEquals(
            List.of(DiagValue.number(integer), DiagValue.number(decimal), DiagValue.nullValue()),
            array.toNativeValue(),
            "array writes must preserve numbers and null as their original kinds"
        );
        final DiagValue object = capture(
            writer -> writer.writeObject(fields -> fields.put("i", integer).put("d", decimal))
        );
        assertEquals(
            Map.of("i", DiagValue.number(integer), "d", DiagValue.number(decimal)),
            object.toNativeValue(),
            "object writes must retain the exact values"
        );
    }

    /**
     * An anonymous class has no short name and still gets the unambiguous type envelope.
     */
    @Test
    void capturesAnonymousLoggableWithItsFallbackTextAndType() {
        final Loggable value = new Loggable() {
            @Override
            public String toString() {
                return "diagnostic text";
            }
        };
        final DiagValue result = capture(writer -> writer.writeConciseTyped(value.getClass(), value));
        assertEquals(
            Map.of("$class", DiagValue.text(value.getClass().getName()), "$value", DiagValue.text("diagnostic text")),
            result.toNativeValue(),
            "the default writer and anonymous type fallback must remain usable together"
        );
    }

    private static DiagValue capture(final Consumer<DiagValueWriter> action) {
        return DiagValue.capture(new Loggable() {
            @Override
            public void writeLogValue(final DiagValueWriter writer) {
                action.accept(writer);
            }
        });
    }
}
