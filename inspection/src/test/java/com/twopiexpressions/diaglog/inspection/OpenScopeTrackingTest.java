// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static com.twopiexpressions.diaglog.inspection.InspectionFixture.event;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagRecordKind;
import org.junit.jupiter.api.Test;

/**
 * Checks the live opening state maintained by streaming inspection.
 */
final class OpenScopeTrackingTest {
    /**
     * Keeps the same-length runtime identifiers within the same per-opening budget.
     */
    private static final String WEST = "west";

    /**
     * Independent producer whose sequence space overlaps the first.
     */
    private static final String EAST = "east";

    /**
     * Creates the JUnit fixture.
     */
    OpenScopeTrackingTest() {
    }

    @Test
    void retainsOnlyLiveScopesAndReusesTheBudgetAfterClose() {
        final DiagScopeCheck check = new DiagScopeCheck(272);
        check.accept(event(WEST, 1, 1, 1, DiagRecordKind.SCOPE_OPENED, "request"));
        check.accept(event(WEST, 2, 1, 2, DiagRecordKind.SCOPE_OPENED, "first scope"));
        final DiagEvent next = event(WEST, 3, 1, 3, DiagRecordKind.SCOPE_OPENED, "second scope");

        final DiagInspectionException limit = assertThrows(DiagInspectionException.class, () -> check.accept(next));
        assertTrue(limit.getMessage().contains("increase --memory-budget"), "the failed budget must be actionable");

        check.accept(event(WEST, 4, 1, 2, DiagRecordKind.SCOPE_CLOSED, "scope done"));
        assertDoesNotThrow(() -> check.accept(next), "another scope fits when the first allocation is released");
        assertThrows(
            DiagInspectionException.class,
            () -> check.accept(event(WEST, 5, 1, 2, DiagRecordKind.MESSAGE, "stale scope")),
            "an ended scope is no longer a valid reference"
        );
    }

    @Test
    void closingAnOutermostScopePreservesOtherRuntimeScopes() {
        final DiagScopeCheck check = new DiagScopeCheck(4096);
        check.accept(event(WEST, 1, 1, 1, DiagRecordKind.SCOPE_OPENED, "first"));
        check.accept(event(EAST, 1, 1, 1, DiagRecordKind.SCOPE_OPENED, "second runtime"));
        check.accept(event(WEST, 2, 2, 2, DiagRecordKind.SCOPE_OPENED, "second request"));
        check.accept(event(WEST, 3, 1, 3, DiagRecordKind.SCOPE_OPENED, "failed scope"));
        check.accept(event(WEST, 4, 1, 3, DiagRecordKind.SCOPE_FAILED, "failure"));
        check.accept(event(WEST, 5, 1, 3, DiagRecordKind.MESSAGE, "cleanup"));
        check.accept(event(WEST, 6, 1, 1, DiagRecordKind.SCOPE_CLOSED, "done"));
        assertThrows(
            DiagInspectionException.class,
            () -> check.accept(event(WEST, 7, 1, 3, DiagRecordKind.MESSAGE, "late")),
            "outermost scope closure retires residual failed scopes"
        );
        assertDoesNotThrow(
            () -> check.accept(event(EAST, 2, 1, 1, DiagRecordKind.MESSAGE, "active")),
            "closing the same coordinate in another runtime must not retire this scope"
        );
        assertDoesNotThrow(
            () -> check.accept(event(WEST, 8, 2, 2, DiagRecordKind.MESSAGE, "still active")),
            "another outermost scope in the same runtime remains active"
        );
    }
}
