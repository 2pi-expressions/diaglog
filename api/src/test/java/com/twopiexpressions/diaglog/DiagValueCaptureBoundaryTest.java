// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.concurrent.atomic.DoubleAdder;
import org.junit.jupiter.api.Test;

/**
 * Verifies structural text output and refusal of input that cannot become a diagnostic value.
 */
final class DiagValueCaptureBoundaryTest {
    /**
     * Creates the test fixture for JUnit.
     */
    DiagValueCaptureBoundaryTest() {
    }

    /**
     * Invalid numeric representations and invalid object fields are rejected before publication.
     */
    @Test
    void rejectsInvalidCapturedObjectData() {
        final DoubleAdder unsupported = new DoubleAdder();
        unsupported.add(Double.NaN);
        final IllegalArgumentException badNumber = assertThrows(
            IllegalArgumentException.class,
            () -> DiagValue.number(unsupported),
            "an arbitrary Number must supply a valid decimal representation"
        );
        assertInstanceOf(NumberFormatException.class, badNumber.getCause(), "the caller must retain the cause");
        assertThrows(
            IllegalArgumentException.class,
            () -> DiagValue.capture(Map.of("", "value")),
            "automatic capture cannot create an empty field name"
        );
    }

    /**
     * Nested representation escapes JSON control characters while retaining ordinary text.
     */
    @Test
    void rendersOrdinaryObjectsAndControlCharactersInsideArrays() {
        final String controls = "😀\b\f\r\u001f";
        final Object[] input = { controls, 'Q', java.time.DayOfWeek.MONDAY, java.time.Instant.EPOCH, null };
        final DiagValue result = DiagValue.capture(input);
        assertEquals(
            "[\"😀\\b\\f\\r\\u001f\",\"Q\",\"MONDAY\",\"1970-01-01T00:00:00Z\",null]",
            result.toLogString(),
            "structured text must retain supplementary characters, control escapes and literal null"
        );
    }
}
