// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Protects the logging boundary from hostile value shapes, forged context, and lost structural prerequisites.
 */
final class RuntimeSafetyTest {
    /**
     * Creates the test with isolated logging state.
     */
    RuntimeSafetyTest() {
    }

    /**
     * Rejects cyclic and oversized ordinary values in a controlled way before they enter the history.
     */
    @Test
    @SuppressFBWarnings(value = "IL_CONTAINER_ADDED_TO_ITSELF", justification = "Deliberately exercises cyclic input.")
    void rejectsUnboundedOrdinaryContainers() {
        final List<Object> cycle = new ArrayList<>();
        cycle.add(cycle);
        final IllegalArgumentException depth = assertThrows(
            IllegalArgumentException.class, () -> DiagValue.capture(cycle)
        );
        assertTrue(depth.getMessage().contains("nested"), "The controlled fault should identify nesting");
        final List<Object> large = Collections.nCopies(100_000, "repeated");
        final IllegalArgumentException size = assertThrows(
            IllegalArgumentException.class, () -> DiagValue.capture(large)
        );
        assertTrue(size.getMessage().contains("many values"), "The controlled fault should identify the entry limit");
    }

    /**
     * A forged field name cannot inject provider metadata or an extra physical line.
     */
    @Test
    void protectsReservedAndUnsafeContextKeys() {
        assertThrows(IllegalArgumentException.class, () -> DiagContext.of("diaglog.scope", "injected"));
        assertThrows(IllegalArgumentException.class, () -> DiagContext.of("host\nkey", "value"));
        assertThrows(IllegalArgumentException.class, () -> DiagContext.of("host\u202ekey", "value"));
        assertEquals(
            "a\\u{202e}b\\u{1b}", DiagProviderCapture.lineText("a\u202eb\u001b"), "Display controls must be inert"
        );
    }

    /**
     * Explicit reset after activation must retain visibility of the original request and close it once.
     */
    @Test
    void activatedRequestCanResumeBuffering() {
        final List<DiagRecordKind> delivered = new ArrayList<>();
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.defaults(), record -> delivered.add(record.kind())
        );
        final DiagLogger log = manager.logger(RuntimeSafetyTest.class);
        try (DiagScope request = manager.openScope("operation", DiagContext.empty())) {
            request.activate();
            try (DiagScope scope = log.openScope("before reset")) {
                assertTrue(scope.sequence() > 0, "Opened scopes must have an original coordinate");
                log.debug("active debug");
            }
            request.reset();
            assertFalse(request.isActivated(), "Reset should restore history buffering");
            log.debug("discarded debug");
            log.info("retained info");
        }
        assertEquals(
            List.of(
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.EXPLICIT_ACTIVATION,
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.MESSAGE,
                DiagRecordKind.SCOPE_CLOSED,
                DiagRecordKind.MESSAGE,
                DiagRecordKind.SCOPE_CLOSED
            ),
            delivered,
            "Reset must preserve the original opening and closing pair"
        );
    }

    /**
     * Omission wins over conflicting application methods, including inside deferred template arguments.
     */
    @Test
    void omissionAppliesInsideCapturedArguments() {
        final List<String> messages = new ArrayList<>();
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.defaults(), record -> messages.add(record.message())
        );
        final Secret value = new Secret();
        assertEquals(
            DiagValue.text("<<omitted:Secret>>"),
            DiagValue.capture(value),
            "Direct capture must use the declared omission marker"
        );
        final List<Secret> nested = List.of(value);
        manager.logger(RuntimeSafetyTest.class).info("state {}", nested);
        assertTrue(
            messages.getFirst().contains("<<omitted:Secret>>"),
            "Structured formatting must preserve omission inside containers"
        );
    }

    /**
     * Deliberately supplies conflicting hooks to prove that explicit omission always takes precedence.
     */
    private static final class Secret implements ConciseOmittedLoggable, LoggableSnapshotSource {
        /**
         * Creates the omission witness.
         */
        private Secret() {
        }

        /**
         * Fails the test if the source is asked for a snapshot.
         *
         * @return no snapshot can be produced
         */
        @Override
        public Loggable snapshotForLogging() {
            throw new AssertionError("omitted snapshot invoked");
        }

        /**
         * Fails the test if custom value writing is invoked.
         *
         * @param writer value writer that must not receive any protected state
         */
        @Override
        public void writeLogValue(final DiagValueWriter writer) {
            throw new AssertionError("omitted writer invoked");
        }

        /**
         * Fails the test if formatting calls ordinary string conversion.
         *
         * @return no string can be produced
         */
        @Override
        public String toString() {
            throw new AssertionError("omitted string conversion invoked");
        }
    }
}
