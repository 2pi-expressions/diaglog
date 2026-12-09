// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Verifies what a destination can reconstruct after a request's buffer is cleared or selectively delivered.
 */
final class RetainedStructureTest {
    /**
     * Name of the outer block used by the fixture.
     */
    private static final String OPERATION_SCOPE = "operation";

    private static final String STEP = "step";

    /**
     * Creates the fixture for JUnit.
     */
    RetainedStructureTest() {
    }

    /**
     * A clear keeps pending root and live-scope changes that a later message depends on.
     */
    @Test
    void clearKeepsOnlyTheStructureOfLiveBlocks() {
        final List<DiagRecord> seen = new ArrayList<>();
        final DiagLogger log = (
            DiagLogManager.create(DiagLoggingConfiguration.defaults(), seen::add)
            .logger(getClass())
        );
        try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
            request.changeContext(DiagContextChange.adding(DiagContext.of(STEP, "root")));
            try (DiagScope discarded = log.openScope("discarded")) {
                discarded.changeContext(DiagContextChange.adding(DiagContext.of(STEP, "closed scope")));
            }
            try (DiagScope live = log.openScope("live scope")) {
                live.changeContext(DiagContextChange.adding(DiagContext.of(STEP, "current scope")));
                request.clear();
                log.info("visible work");
                assertEquals(live.sequence(), seen.getLast().scopeSequence(), "the live context must be attributable");
                assertEquals(
                    Map.of(STEP, DiagValue.text("current scope")),
                    seen.getLast().context().values(),
                    "clear must not alter the effective scope"
                );
            }
        }
        assertEquals(
            List.of(
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.CONTEXT_CHANGED,
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.CONTEXT_CHANGED,
                DiagRecordKind.MESSAGE,
                DiagRecordKind.SCOPE_CLOSED,
                DiagRecordKind.SCOPE_CLOSED
            ),
            seen.stream().map(DiagRecord::kind).toList(),
            "clear must discard the completed scope and preserve changes owned by the still-live blocks"
        );
    }

    /**
     * Native events below the activation threshold publish only the missing prerequisites.
     */
    @Test
    void nativeDeliveryDoesNotActivateOrRepeatPendingStructure() {
        final List<DiagRecord> prerequisites = new ArrayList<>();
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.defaults(), prerequisites::add
        );
        final DiagLogger log = manager.logger(getClass());
        final DiagProviderCapture capture = manager.providerCapture();
        try (DiagScope request = log.openScope(OPERATION_SCOPE); DiagScope scope = log.openScope("native work")) {
            log.debug("still pending");
            capture.capture("third.party", DiagLevel.INFO, Instant.EPOCH, prerequisites::add);
            assertEquals(
                List.of(request.sequence(), scope.sequence()),
                prerequisites.stream().map(DiagRecord::sequence).toList(),
                "the first native event requires its request and scope"
            );
            capture.capture("third.party", DiagLevel.INFO, Instant.EPOCH, prerequisites::add);
            assertEquals(2, prerequisites.size(), "already-visible openings must not be emitted again");
            assertFalse(request.isActivated(), "native INFO must not activate DEBUG history");
            request.activate();
            final int afterActivation = prerequisites.size();
            capture.capture("third.party", DiagLevel.INFO, Instant.EPOCH, prerequisites::add);
            assertEquals(afterActivation, prerequisites.size(), "activation already published every prerequisite");
        }
    }

    /**
     * Closing can select the gap independently of buffered ordinary entries.
     */
    @Test
    void closesWithOnlyGapEvidenceWhenNoRetainedEntryQualifies() {
        final List<DiagRecord> seen = new ArrayList<>();
        final DiagLoggingConfiguration settings = (
            DiagLoggingConfiguration.builder()
            .maxBufferedRecords(1)
            .overflowPolicy(BufferOverflowPolicy.DROP_OLDEST)
            .closePassthroughThreshold(DiagLevelCriteria.WARN)
            .build()
        );
        final DiagLogger log = DiagLogManager.create(settings, seen::add).logger(getClass());
        try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
            log.debug("evicted");
            log.debug("retained but below threshold");
            assertFalse(request.isActivated(), "the gap must be selected at close");
        }
        assertEquals(1, seen.size(), "only the dropped-record evidence qualifies");
        assertEquals(DiagRecordKind.BUFFER_GAP, seen.getFirst().kind(), "the admitted record must be gap evidence");
        assertTrue(seen.getFirst().message().contains("dropped 1 record"), "the exact eviction count must survive");
    }

    /**
     * A TRACE close policy can publish an envelope that contains no ordinary messages.
     */
    @Test
    void selectsStructuralHistoryOnClose() {
        final List<DiagRecord> seen = new ArrayList<>();
        final DiagLoggingConfiguration settings = (
            DiagLoggingConfiguration.builder().closePassthroughThreshold(DiagLevelCriteria.TRACE).build()
        );
        final DiagLogger log = DiagLogManager.create(settings, seen::add).logger(getClass());
        try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
            assertFalse(request.isActivated(), "ordinary delivery must remain inactive");
        }
        assertEquals(
            List.of(DiagRecordKind.SCOPE_OPENED, DiagRecordKind.SCOPE_CLOSED),
            seen.stream().map(DiagRecord::kind).toList(),
            "a close policy can select the request envelope by itself"
        );
    }

    /**
     * Structural pressure may clear ordinary history, while the entire block envelope remains publishable.
     */
    @Test
    void clearPolicyPreservesTopologyUnderStructuralPressure() {
        final List<DiagRecord> seen = new ArrayList<>();
        final DiagLoggingConfiguration settings = (
            DiagLoggingConfiguration.builder()
            .maxStructuralRecords(1)
            .overflowPolicy(BufferOverflowPolicy.CLEAR_BUFFER)
            .build()
        );
        final DiagLogger log = DiagLogManager.create(settings, seen::add).logger(getClass());
        try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
            log.debug("discard this history");
            try (DiagScope scope = log.openScope("structural overflow")) {
                assertTrue(request.isActivated(), "overflow at scope open must activate structural delivery");
                assertEquals(scope.sequence(), seen.get(seen.size() - 2).scopeSequence(), "the opening stays visible");
            }
        }
        assertEquals(
            List.of(
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.BUFFER_GAP,
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.AUTOMATIC_ACTIVATION,
                DiagRecordKind.SCOPE_CLOSED,
                DiagRecordKind.SCOPE_CLOSED
            ),
            seen.stream().map(DiagRecord::kind).toList(),
            "structure remains complete and clearing ordinary history leaves a gap"
        );
    }
}
