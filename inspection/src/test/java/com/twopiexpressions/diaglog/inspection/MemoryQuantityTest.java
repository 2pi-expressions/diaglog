// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Covers the user-facing memory budget and refuses values that would silently disable its bound.
 */
final class MemoryQuantityTest {
    /**
     * Creates the test fixture used by JUnit.
     */
    MemoryQuantityTest() {
    }

    @ParameterizedTest
    @CsvSource(
        { "17,17", "' 3kIb ',3072", "7MiB,7340032", "2GiB,2147483648", "9223372036854775807,9223372036854775807" }
    )
    void parsesPositiveByteQuantities(final String quantity, final long expected) {
        assertEquals(expected, MemoryQuantity.parseBytes(quantity), "the capacity must be an exact byte count");
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "-1KiB", "2 MB", "MiB", "1.5GiB", "" })
    void refusesNonpositiveAndMalformedQuantities(final String quantity) {
        assertThrows(
            IllegalArgumentException.class,
            () -> MemoryQuantity.parseBytes(quantity),
            "the memory budget must be positive and have a supported integer format"
        );
    }

    @Test
    void refusesOverflowInsteadOfWrappingTheBudget() {
        assertThrows(
            ArithmeticException.class,
            () -> MemoryQuantity.parseBytes("8589934592GiB"),
            "a valid count that overflows after conversion must be refused"
        );
    }
}
