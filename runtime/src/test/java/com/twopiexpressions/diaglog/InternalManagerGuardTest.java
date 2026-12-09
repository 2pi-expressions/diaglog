// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/**
 * Exercises coordinates and identity guards at the runtime's internal caller boundary.
 */
final class InternalManagerGuardTest {
    /**
     * Creates the JUnit fixture.
     */
    InternalManagerGuardTest() {
    }

    @Test
    void aWrongCoordinateLeavesTheActualBlockLive() {
        final InternalDiagLogManager manager = new InternalDiagLogManager(
            DiagLoggingConfiguration.defaults(),
            _ -> { /* No output is needed for this ownership case. */ },
            Clock.systemUTC()
        );
        try (DiagScope block = manager.openScope("operation", DiagContext.empty())) {
            final InternalDiagContextSnapshot snapshot = (InternalDiagContextSnapshot) block.capture();
            assertFalse(
                manager.closeScope(snapshot.state(), Long.MAX_VALUE, () -> "unknown"),
                "an unknown coordinate retires no block"
            );
            assertEquals(
                block.sequence(),
                ((InternalDiagContextSnapshot) block.capture()).scopeSequence(),
                "the actual block remains bound and usable"
            );
        }
    }

    @Test
    void providerCoordinatesCarryNoRenderedProviderMessage() {
        final InternalDiagLogManager manager = new InternalDiagLogManager(
            DiagLoggingConfiguration.defaults(),
            _ -> { /* Native dispatch is owned by the provider. */ },
            Clock.systemUTC()
        );
        final DiagRecord observation = manager.observeProvider(
            "native.logger",
            DiagLevel.INFO,
            Instant.EPOCH,
            _ -> {
            // There are no pending prerequisites outside a request.
            },
            () -> "",
            null
        );
        assertEquals("native.logger", observation.category(), "the category comes from the provider");
        assertEquals("", observation.message(), "the coordinate record carries an empty message");
    }

    /**
     * Moves an isolated real counter to the last positive value to exercise rollover at public submission.
     *
     * @throws IllegalAccessException when the JVM denies lookup of the isolated test subject's counter
     * @throws NoSuchFieldException when the internal counter has moved
     */
    @Test
    void exhaustedSequenceNeverReachesTheSink() throws IllegalAccessException, NoSuchFieldException {
        final List<DiagRecord> records = new ArrayList<>();
        final InternalDiagLogManager manager = new InternalDiagLogManager(
            DiagLoggingConfiguration.defaults(), records::add, Clock.systemUTC()
        );
        final MethodHandles.Lookup internal = MethodHandles.privateLookupIn(
            InternalDiagLogManager.class, MethodHandles.lookup()
        );
        final VarHandle counter = internal.findVarHandle(InternalDiagLogManager.class, "sequences", AtomicLong.class);
        ((AtomicLong) counter.get(manager)).set(Long.MAX_VALUE - 1);
        final DiagLogger logger = manager.logger(getClass());
        logger.info("last available coordinate");
        assertEquals(Long.MAX_VALUE, records.getFirst().sequence(), "the final positive sequence is valid");
        assertThrows(IllegalStateException.class, () -> logger.info("overflow"), "rollover cannot publish a record");
        assertEquals(1, records.size(), "the sink must never observe a wrapped sequence");
    }
}
