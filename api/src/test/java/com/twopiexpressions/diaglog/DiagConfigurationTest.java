// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Verifies that a misconfigured operation cannot silently turn off retention or lose inherited context.
 */
final class DiagConfigurationTest {
    /**
     * Creates the test fixture used by JUnit.
     */
    DiagConfigurationTest() {
    }

    /**
     * Explicitly requesting no context changes returns the shared empty value.
     */
    @Test
    void noContextChangeKeepsTheOriginalContext() {
        final DiagContext original = DiagContext.of("tenant", "north");
        final DiagContextChange change = DiagContextChange.of(DiagContext.empty(), Set.of());
        assertSame(original, change.applyTo(original), "an empty change must preserve the immutable context");
        assertThrows(
            IllegalArgumentException.class,
            () -> DiagContextChange.of(DiagContext.empty(), Set.of("  ")),
            "a blank removal key must be refused before changing the context"
        );
    }

    @Test
    void retainsTheExactRangeSupportedByTheRuntimeClock() {
        final Duration maximum = Duration.ofNanos(Long.MAX_VALUE);
        assertEquals(maximum, DiagBufferLimits.of(1, maximum, 1).maxAge(), "largest exact age remains legal");
        assertThrows(
            IllegalArgumentException.class,
            () -> DiagBufferLimits.of(1, maximum.plusNanos(1), 1),
            "an unrepresentable age cannot be installed"
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> DiagBufferLimits.of(1, Duration.ofNanos(-1), 1),
            "negative age cannot be installed"
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> DiagBufferLimits.of(0, Duration.ZERO, 1),
            "retention count must be positive"
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> DiagBufferLimits.of(1, Duration.ZERO, -1),
            "scope count must be positive"
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> DiagLoggingConfiguration.builder().maxBufferedRecords(0).build(),
            "ordinary request capacity must be positive"
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> DiagLoggingConfiguration.builder().maxStructuralRecords(-1).build(),
            "structural request capacity must be positive"
        );
    }

    @Test
    void contextChangesRefuseConflictAndDoNotInventAbsentFields() {
        final DiagContext empty = DiagContext.empty();
        assertSame(empty, DiagContextChange.empty().applyTo(empty), "a no-op must preserve the outer context");
        assertSame(
            empty,
            DiagContextChange.of(empty, Set.of("missing")).applyTo(empty),
            "removing absent fields from empty context leaves it unchanged"
        );
        final DiagContext outer = DiagContext.of("operation", "checkout");
        assertThrows(
            IllegalArgumentException.class,
            () -> DiagContextChange.of(outer, Set.of("operation")),
            "a single change cannot both add and remove the same field"
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> DiagContext.of(" ", "ambiguous"),
            "a blank key cannot be queried unambiguously"
        );
    }
}
