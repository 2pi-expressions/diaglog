// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * Exercises requests and scopes whose context, reporting, or delivery crosses an error boundary.
 */
final class LifecycleBoundaryTest {
    /**
     * Name of the outer block used by the fixture.
     */
    private static final String OPERATION_SCOPE = "operation";

    private static final String JOB_KEY = "job";
    private static final String STAGE_KEY = "stage";

    /**
     * Creates the test fixture used by JUnit.
     */
    LifecycleBoundaryTest() {
    }

    /**
     * A closed request handle is inert even when a later request uses the manager on the same thread.
     */
    @Test
    @SuppressWarnings("PMD.CloseResource") // The first handle is deliberately closed before testing its lifetime.
    void closedRequestCannotAffectTheNextRequest() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = (
            DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add)
            .logger(getClass())
        );
        final DiagScope closed = log.openScope(OPERATION_SCOPE);
        closed.close();
        try (DiagScope next = log.openScope(OPERATION_SCOPE)) {
            closed.close();
            final IllegalStateException failure = assertThrows(
                IllegalStateException.class, closed::activate, "an old handle cannot activate a later request"
            );
            assertTrue(failure.getMessage().contains("scope is closed"), "the error must identify the expired handle");
            log.info("current request");
            assertEquals(
                next.sequence(), records.getLast().requestSequence(), "the new request must remain bound"
            );
        }
    }

    /**
     * A provider can emit a second event synchronously while forwarding the first one.
     */
    @Test
    void nestedProviderFailureRestoresTheOuterForwardingRecord() {
        final List<DiagRecord> selected = new ArrayList<>();
        final DiagLogManager manager = DiagLogManager.create(DiagLoggingConfiguration.defaults(), selected::add);
        manager.providerCapture();
        final DiagLogger outer = manager.logger("test.outer");
        final DiagLogger inner = manager.logger("test.inner");
        outer.info("first");
        inner.info("second");
        final DiagRecord outerRecord = selected.getFirst();
        final DiagRecord innerRecord = selected.getLast();
        final IllegalStateException refused = new IllegalStateException("nested provider refusal");
        ProviderForwarding.write(
            outerRecord,
            () -> {
                assertSame(
                    outerRecord, ProviderForwarding.record(outer.category()), "the outer write owns attribution"
                );
                assertSame(
                    refused,
                    assertThrows(
                        IllegalStateException.class,
                        () -> ProviderForwarding.write(
                            innerRecord,
                            () -> {
                                assertSame(
                                    innerRecord,
                                    ProviderForwarding.record(
                                        inner.category()
                                    ),
                                    "the nested write owns attribution"
                                );
                                assertNull(
                                    ProviderForwarding.record(outer.category()),
                                    "a different category cannot reuse attribution"
                                );
                                throw refused;
                            }
                        ),
                        "the nested failure remains visible"
                    ),
                    "provider forwarding must keep the original failure"
                );
                assertSame(
                    outerRecord, ProviderForwarding.record(outer.category()), "the outer record must be restored"
                );
            }
        );
        assertNull(ProviderForwarding.record(outer.category()), "the next write must start with no attribution");
    }

    /**
     * A request whose opening cannot be delivered still opens: the failure is reported, the request is used and
     * closed normally, and the thread is free for the next request.
     */
    @Test
    void requestWhoseOpeningCannotBeDeliveredStillOpens() {
        final List<DiagRecord> records = new ArrayList<>();
        final AtomicBoolean refuse = new AtomicBoolean(true);
        final IllegalStateException failure = new IllegalStateException("request destination refused the opening");
        final RecordingErrorManager reports = new RecordingErrorManager();
        final DiagLoggingConfiguration settings = (
            DiagLoggingConfiguration.builder().activationThreshold(DiagLevelCriteria.TRACE).errorManager(
                reports
            ).build()
        );
        final DiagLogger log = DiagLogManager.create(
            settings,
            record -> {
                if (record.kind() == DiagRecordKind.SCOPE_OPENED && refuse.getAndSet(false)) throw failure;
                records.add(record);
            }
        ).logger(getClass());
        {
            try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
                assertEquals(List.of(failure), reports.failures(), "the failed delivery is reported");
                log.info("in the request");
                assertEquals(request.sequence(), records.getLast().requestSequence(), "the request is open");
            }
            assertEquals(DiagRecordKind.SCOPE_CLOSED, records.getLast().kind(), "the request closes normally");
        }
        try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
            log.info("new request");
            assertEquals(request.sequence(), records.getLast().requestSequence(), "a new request can bind the thread");
        }
    }

    /**
     * Copying a contextual logger leaves its predecessor unchanged, and applying no additions retains its values.
     */
    @Test
    void loggerContextCanBeMergedWithoutChangingTheOriginal() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = (
            DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add)
            .logger(getClass())
        );
        final DiagLogger original = log.with(JOB_KEY, "before");
        original.withContext(DiagContext.of(JOB_KEY, "after")).info("derived");
        original.withContext(DiagContext.empty()).info("original");
        assertEquals(
            List.of(DiagValue.text("after"), DiagValue.text("before")),
            records.stream().map(record -> record.context().values().get(JOB_KEY)).toList(),
            "deriving a logger must never overwrite its predecessor context"
        );
    }

    @Test
    void onlyInnermostHandleCanChangeContextAndClosingRestoresTheRoot() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add).logger(
            getClass()
        );
        final DiagContext initial = DiagContext.of(JOB_KEY, "original").with(STAGE_KEY, "outer");
        final DiagContextChange change = DiagContextChange.of(DiagContext.of(JOB_KEY, "updated"), Set.of(STAGE_KEY));
        try (DiagScope request = log.withContext(initial).openScope(OPERATION_SCOPE)) {
            request.changeContext(change);
            request.changeContext(DiagContextChange.empty());
            try (DiagScope scope = log.with(STAGE_KEY, "inner").openScope("reconcile {}", 42)) {
                assertThrows(
                    IllegalStateException.class,
                    () -> request.changeContext(change),
                    "the root may not change context under an active inner scope"
                );
                log.info("inside");
                assertTrue(scope.sequence() > request.sequence(), "formatted name must open an inner scope");
            }
            log.info("outside");
        }
        final List<Map<String, DiagValue>> messageContexts = (
            records.stream()
            .filter(record -> record.kind() == DiagRecordKind.MESSAGE).map(record -> record.context().values()).toList()
        );
        assertEquals(
            List.of(
                Map.of(JOB_KEY, DiagValue.text("updated"), STAGE_KEY, DiagValue.text("inner")),
                Map.of(JOB_KEY, DiagValue.text("updated"))
            ),
            messageContexts,
            "scope exit restores the changed root and does not reintroduce removed keys"
        );
        assertEquals(
            1L,
            records.stream().filter(record -> record.kind() == DiagRecordKind.CONTEXT_CHANGED).count(),
            "a no-op change must emit no structural event"
        );
        assertTrue(
            records.stream().anyMatch(record -> "scope opened: reconcile 42".equals(record.message())),
            "the formatted scope name must survive delivery"
        );
    }

    @Test
    void droppedScopeNamesAreNeverEvaluatedAndFailureIsReportedAtMostOnce() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add).logger(
            getClass()
        );
        final AtomicInteger evaluations = new AtomicInteger();
        try (DiagScope silent = log.openScope(() -> {
            evaluations.incrementAndGet();
            return "unused";
        })) {
            assertTrue(silent.sequence() > 0, "the silent scope must have been opened");
        }
        assertEquals(0, evaluations.get(), "discarding a scope must not evaluate its deferred name");
        final IllegalStateException cause = new IllegalStateException("operation failed");
        final DiagScope failed = log.openScope("failure path");
        try (failed) {
            failed.failure(cause);
            assertThrows(
                IllegalStateException.class,
                () -> failed.failure(cause),
                "a second failure must not produce another structural close"
            );
        }
        assertThrows(
            IllegalStateException.class,
            () -> failed.changeContext(DiagContextChange.empty()),
            "a closed handle must refuse context updates"
        );
        assertEquals(
            List.of(cause),

            records.stream()
            .filter(record -> record.kind() == DiagRecordKind.SCOPE_FAILED).map(DiagRecord::throwable).toList(),

            "the sole exceptional ending must carry the original cause"
        );
    }

    @Test
    void scopeWhoseOpeningCannotBeDeliveredStillOpens() {
        final IllegalStateException deliveryFailure = new IllegalStateException("destination refused the scope");
        final AtomicBoolean refuseOpen = new AtomicBoolean(true);
        final List<DiagRecord> records = new ArrayList<>();
        final RecordingErrorManager reports = new RecordingErrorManager();
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.builder().errorManager(reports).build(),
            record -> {
                if (
                    record.outerScopeSequence() != 0 && record.kind() == DiagRecordKind.SCOPE_OPENED
                    && refuseOpen.getAndSet(/* newValue= */ false)
                ) {
                    throw deliveryFailure;
                }
                records.add(record);
            }
        );
        final DiagLogger log = manager.logger(getClass());
        try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
            request.activate();
            try (DiagScope scope = log.with("failed", true).openScope("opening that cannot be delivered")) {
                assertEquals(List.of(deliveryFailure), reports.failures(), "the failed delivery is reported");
                log.info("in the scope");
                assertEquals(scope.sequence(), records.getLast().scopeSequence(), "the scope is open");
            }
            log.info("still at root");
            final DiagRecord recovered = records.getLast();
            assertEquals(request.sequence(), recovered.scopeSequence(), "closing restores the outermost block");
            assertTrue(recovered.context().values().isEmpty(), "closing the scope restores the outer context");
        }
    }

    @Test
    void implicitScopeWhoseCloseCannotBeDeliveredStillEndsTheRequest() {
        final IllegalStateException deliveryFailure = new IllegalStateException("destination refused the close");
        final List<DiagRecord> records = new ArrayList<>();
        final RecordingErrorManager reports = new RecordingErrorManager();
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.builder().errorManager(reports).build(),
            record -> {
                if (record.kind() == DiagRecordKind.SCOPE_CLOSED) {
                    throw deliveryFailure;
                }
                records.add(record);
            }
        );
        final DiagLogger log = manager.logger(getClass());
        {
            try (DiagScope _ = log.with("scopeOnly", true).openScope("implicit operation")) {
                log.error("activate before closing");
            }
            assertEquals(List.of(deliveryFailure), reports.failures(), "the failed delivery is reported");
        }
        log.info("outside the ended request");
        final DiagRecord recovered = records.getLast();
        assertEquals(0L, recovered.requestSequence(), "an implicit request must still end upon scope close");
        assertEquals(0L, recovered.scopeSequence(), "an ended scope must not capture further logs");
        assertTrue(recovered.context().values().isEmpty(), "ended context must not leak to unrelated logs");
    }

    @Test
    void closePassthroughKeepsItsStructuralContextAndSkipsFinerRecords() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLoggingConfiguration settings = (
            DiagLoggingConfiguration.builder()
            .immediateThreshold(DiagLevelCriteria.ERROR)
            .closePassthroughThreshold(DiagLevelCriteria.WARN)
            .build()
        );
        final DiagLogger log = DiagLogManager.create(settings, records::add).logger(getClass());
        final AtomicInteger debugEvaluations = new AtomicInteger();
        try (
            DiagScope request = log.openScope(OPERATION_SCOPE); DiagScope scope = log.openScope("reconcile inventory")
        ) {
            log.debugLazy(() -> {
                debugEvaluations.incrementAndGet();
                return "discarded detail";
            });
            log.warn("retained warning");
            assertTrue(records.isEmpty(), "the threshold must postpone delivery until close");
            assertTrue(scope.sequence() > request.sequence(), "the warning must occur inside the scope");
        }
        assertEquals(0, debugEvaluations.get(), "closing must leave discarded messages unevaluated");
        assertEquals(
            List.of(
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.MESSAGE,
                DiagRecordKind.SCOPE_CLOSED,
                DiagRecordKind.SCOPE_CLOSED
            ),
            records.stream().map(DiagRecord::kind).toList(),
            "a warning kept at close must retain both its request and scope boundaries"
        );
        assertEquals("retained warning", records.get(2).message(), "the configured warning must be delivered");
    }
}
