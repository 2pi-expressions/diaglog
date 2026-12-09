// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static com.twopiexpressions.diaglog.inspection.InspectionFixture.event;
import static com.twopiexpressions.diaglog.inspection.InspectionFixture.message;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.twopiexpressions.diaglog.DiagRecordKind;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Verifies merge tie-breaking and the state after a consumer fails during a drain.
 */
final class ReorderBoundaryTest {
    /**
     * Creates the JUnit fixture.
     */
    ReorderBoundaryTest() {
        super();
    }

    @Test
    void mergesEqualTimestampsFromIndependentRuntimesDeterministically() {
        final DiagEvent west = event("west", 1, 0, 0, DiagRecordKind.MESSAGE, "west event");
        final DiagEvent east = event("east", 1, 0, 0, DiagRecordKind.MESSAGE, "east event");
        assertEquals(
            List.of(east, west),
            DiagReorderer.reorder(List.of(west, east), Duration.ofSeconds(1), 8192),
            "the same timestamp and sequence do not collapse independent runtime heads"
        );
    }

    @Test
    void drainCanResumeWithoutRedeliveringAHandedOffEvent() {
        final DiagEvent earlier = message(1, "destination throws");
        final DiagEvent later = message(2, "still queued");
        final List<DiagEvent> attempted = new ArrayList<>();
        final IllegalStateException destination = new IllegalStateException("writer unavailable");
        final DiagReorderer reorderer = new DiagReorderer(
            Duration.ofSeconds(3),
            8192,
            record -> {
                attempted.add(record);
                if (record.getSequence() == earlier.getSequence()) throw destination;
            }
        );
        reorderer.accept(earlier);
        reorderer.accept(later);

        assertSame(
            destination,
            assertThrows(IllegalStateException.class, reorderer::finish),
            "the reporting failure must reach the caller"
        );
        assertEquals(List.of(earlier), attempted, "a failing destination stops the current attempt");
        reorderer.finish();
        assertEquals(List.of(earlier, later), attempted, "the next attempt drains only the events still queued");
        assertThrows(
            DiagInspectionException.class,
            () -> reorderer.accept(earlier),
            "a subsequent occurrence of a handed-off sequence remains a duplicate"
        );
    }
}
