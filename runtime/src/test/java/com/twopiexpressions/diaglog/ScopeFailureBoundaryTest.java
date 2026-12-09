// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Verifies scope lifecycle and ownership when a diagnostic callback or destination fails.
 */
final class ScopeFailureBoundaryTest {
    /**
     * Creates the fixture used by JUnit.
     */
    ScopeFailureBoundaryTest() {
    }

    /**
     * A scope failure stands when its record cannot be delivered: the destination's failure is reported instead of
     * thrown, and the scope may not report a second failure.
     */
    @Test
    void scopeFailureRemainsCommittedWhenDeliveryThrows() {
        final IllegalStateException unavailable = new IllegalStateException("failed downstream write");
        final RecordingErrorManager reports = new RecordingErrorManager();
        final DiagLogger log = DiagLogManager.create(
            DiagLoggingConfiguration.builder().errorManager(reports).build(),
            record -> {
                if (record.kind() == DiagRecordKind.SCOPE_FAILED) throw unavailable;
            }
        ).logger(getClass());
        try (DiagScope request = log.openScope("operation"); DiagScope scope = log.openScope("write")) {
            scope.failure(new IllegalArgumentException("failed"));
            assertEquals(List.of(unavailable), reports.failures(), "the failed destination is reported");
            final IllegalStateException refused = assertThrows(
                IllegalStateException.class,
                () -> scope.failure(new IllegalArgumentException("duplicate")),
                "a failed write must not permit another scope failure"
            );
            assertTrue(refused.getMessage().contains("already reported"), "the exception must identify the duplicate");
            assertTrue(request.isActivated(), "selecting an exceptional scope activates its request");
        }
    }

    /**
     * Failed scope names leave a recoverable diagnostic rather than corrupting request state.
     */
    @Test
    void blankDeferredScopeNameLeavesASafeRecord() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = (
            DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add)
            .logger(getClass())
        );
        try (DiagScope scope = log.openScope(() -> " ")) {
            log.info("ordinary event");
            assertEquals(
                scope.sequence(), records.getLast().scopeSequence(), "the blank name does not retire the scope"
            );
        }
        final DiagRecord opened = (
            records.stream().filter(record -> record.kind() == DiagRecordKind.SCOPE_OPENED)
            .findFirst().orElseThrow()
        );
        assertTrue(opened.message().contains("IllegalArgumentException"), "the record must expose the failure type");
    }

    /**
     * A scope close stands when its record cannot be delivered: the destination's failure is reported instead of
     * thrown, and the request root is restored.
     */
    @Test
    @SuppressWarnings("PMD.CloseResource") // This case asserts the first close and repeated-close reporting.
    void failingScopeCloseLeavesAnExplicitRequestUsable() {
        final List<DiagRecord> records = new ArrayList<>();
        final IllegalStateException unavailable = new IllegalStateException("scope close delivery failed");
        final RecordingErrorManager reports = new RecordingErrorManager();
        final DiagLogger log = DiagLogManager.create(
            DiagLoggingConfiguration.builder().errorManager(reports).build(),
            record -> {
                if (record.kind() == DiagRecordKind.SCOPE_CLOSED) throw unavailable;
                records.add(record);
            }
        ).logger(getClass());
        final DiagScope scope;
        try (DiagScope request = log.openScope("operation")) {
            scope = log.with("stage", "inner").openScope("unfinished write");
            log.info("emit opening");
            scope.close();
            assertEquals(List.of(unavailable), reports.failures(), "the failed destination is reported");
            scope.close();
            log.info("request root");
            assertEquals(request.sequence(), records.getLast().requestSequence(), "the request must still be bound");
            assertEquals(
                request.sequence(), records.getLast().scopeSequence(), "the failed scope write must release its frame"
            );
        }
        try (DiagScope unrelated = log.openScope("operation")) {
            scope.close();
            assertFalse(unrelated.isActivated(), "repeated close must not activate the unrelated request");
        }
        scope.close();
        assertEquals(
            3L,
            records.stream().filter(record -> record.message().contains("was closed again")).count(),
            "duplicates are diagnosed in the owning request, in an unrelated request, and with no request"
        );
    }
}
