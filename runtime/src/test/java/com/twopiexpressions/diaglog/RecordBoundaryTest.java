// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * Checks the validation at the last boundary before record coordinates can enter retention.
 */
final class RecordBoundaryTest {
    /**
     * Creates the JUnit fixture.
     */
    RecordBoundaryTest() {
    }

    /**
     * All coordinate positions must reject invalid values independently.
     */
    @Test
    void validatesAllRecordCoordinates() {
        final String category = "validated";
        assertThrows(IllegalArgumentException.class, () -> record(category, 0, 0, 0, 0), "zero is unassigned");
        assertThrows(IllegalArgumentException.class, () -> record(category, 1, -1, 0, 0), "negative request");
        assertThrows(IllegalArgumentException.class, () -> record(category, 1, 0, -1, 0), "negative scope");
        assertThrows(IllegalArgumentException.class, () -> record(category, 1, 0, 0, -1), "negative outer scope");
        assertThrows(IllegalArgumentException.class, () -> record(" ", 1, 0, 0, 0), "blank category");
        assertEquals(category, record(category, 1, 0, 0, 0).category(), "valid unscoped record");
    }

    /**
     * A release returns exactly the capacity its reservation took.
     */
    @Test
    void releaseReturnsTheReservedCapacity() {
        final DiagRecord retained = record("capacity", 1, 0, 0, 0);
        final DiagBufferLimits single = DiagBufferLimits.of(1, Duration.ofMinutes(1), 1);
        final DiagLoggingConfiguration configuration = (
            DiagLoggingConfiguration.builder()
            .perThreadLimits(single)
            .globalLimits(single)
            .build()
        );
        final RetentionBudget budget = new RetentionBudget();
        assertTrue(budget.reserve(retained, configuration), "the first record fits the single slot");
        assertFalse(budget.reserve(retained, configuration), "the slot stays taken until it is released");
        budget.release(retained);
        assertTrue(budget.reserve(retained, configuration), "the release made the slot available again");
    }

    /**
     * Builds a record with explicit coordinates and otherwise fixed data.
     * @param category event category
     * @param sequence event identifier
     * @param request request identifier
     * @param scope current scope identifier
     * @param outer outer scope identifier
     *
     * @return validated record
     */
    private static DiagRecord record(
        final String category, final long sequence, final long request, final long scope, final long outer
    ) {
        return new InternalDiagRecord(
            sequence,
            Instant.EPOCH,
            new DiagTextToken(category),
            DiagLevel.INFO,
            DiagRecordKind.MESSAGE,
            request,
            scope,
            outer,
            DiagContext.empty(),
            DiagContextChange.empty(),
            null,
            () -> "validated",
            null,
            DiagErrorManager.reportingFirstFailure()
        );
    }
}
