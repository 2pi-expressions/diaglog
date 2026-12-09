// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Selects which event levels may satisfy a delivery, activation or query criterion.
 *
 * <p>A named severity includes that level and every higher one. {@link #ALL} and {@link #FINEST} select the
 * same set. {@link #OFF} selects no events.</p>
 */
public enum DiagLevelCriteria {
    /**
     * Selects every severity without setting a minimum explicitly.
     */
    ALL(DiagLevel.FINEST),

    /**
     * Selects FINEST or above.
     */
    FINEST(DiagLevel.FINEST),

    /**
     * Selects TRACE or above.
     */
    TRACE(DiagLevel.TRACE),

    /**
     * Selects DEBUG or above.
     */
    DEBUG(DiagLevel.DEBUG),

    /**
     * Selects CONFIG or above.
     */
    CONFIG(DiagLevel.CONFIG),

    /**
     * Selects INFO or above.
     */
    INFO(DiagLevel.INFO),

    /**
     * Selects WARN or above.
     */
    WARN(DiagLevel.WARN),

    /**
     * Selects ERROR or above.
     */
    ERROR(DiagLevel.ERROR),

    /**
     * Selects the highest severity only.
     */
    FATAL(DiagLevel.FATAL),

    /**
     * Selects no severity.
     */
    OFF;

    /**
     * Least severe accepted level, or null when the criterion is disabled.
     */
    private final @Nullable DiagLevel leastSevere;

    /**
     * Creates the empty selection.
     */
    DiagLevelCriteria() {
        leastSevere = null;
    }

    /**
     * Creates an inclusive threshold.
     *
     * @param minimum least severe event to include
     */
    DiagLevelCriteria(final DiagLevel minimum) {
        leastSevere = minimum;
    }

    /**
     * Returns the levels selected by this criterion.
     *
     * @return immutable set of accepted event severities
     */
    public Set<DiagLevel> includedLevels() {
        return (
            leastSevere == null
            ? Set.of()
            : Collections.unmodifiableSet(EnumSet.range(leastSevere, DiagLevel.FATAL))
        );
    }

    /**
     * Tests whether this criterion admits one concrete event severity.
     *
     * @param level severity to test
     *
     * @return true if the event severity is selected
     */
    public boolean includes(final DiagLevel level) {
        return leastSevere != null && level.compareTo(leastSevere) >= 0;
    }
}
