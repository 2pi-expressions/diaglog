// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Exercises the inclusive threshold contract across the concrete severity order.
 */
final class DiagLevelCriteriaTest {
    /**
     * Creates a case instance for JUnit.
     */
    DiagLevelCriteriaTest() {
        // Each case computes its expected set independently.
    }

    /**
     * Checks every event level against every criterion, including the two selection controls.
     */
    @Test
    void selectsExactlyTheInclusiveSeverityRange() {
        final Set<DiagLevel> remaining = EnumSet.allOf(DiagLevel.class);
        check(DiagLevelCriteria.ALL, remaining);
        for (final DiagLevel level : DiagLevel.values()) {
            check(DiagLevelCriteria.valueOf(level.name()), remaining);
            remaining.remove(level);
        }
        check(DiagLevelCriteria.OFF, remaining);
        assertThrows(
            UnsupportedOperationException.class,
            () -> DiagLevelCriteria.ALL.includedLevels().clear(),
            "a caller must not change the global meaning of a criterion"
        );
    }

    /**
     * Proves that both public access paths express the same independently expected acceptance set.
     *
     * @param criterion selection to exercise
     * @param expected concrete expected acceptance set
     */
    private static void check(final DiagLevelCriteria criterion, final Set<DiagLevel> expected) {
        assertEquals(expected, criterion.includedLevels(), () -> criterion + " selected the wrong set");
        for (final DiagLevel level : DiagLevel.values()) {
            assertEquals(
                expected.contains(level), criterion.includes(level), () -> criterion + " misclassified " + level
            );
        }
    }
}
