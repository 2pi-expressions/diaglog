// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

@SuppressWarnings("PMD.AtLeastOneConstructor") // JUnit uses the implicit test constructor.
final class RetentionLimitsTest {
    /**
     * Name of the outer block used by the fixture.
     */
    private static final String OPERATION_SCOPE = "operation";

    @Test
    void threadCountCanClearHistoryAndReleaseCapacityForLaterRequests() {
        final List<DiagRecord> records = new CopyOnWriteArrayList<>();
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.builder()
            .perThreadLimits(DiagBufferLimits.of(3, Duration.ZERO, 10))
            .overflowPolicy(BufferOverflowPolicy.CLEAR_BUFFER)
            .build(),

            records::add
        );
        final DiagLogger log = manager.logger(getClass());
        try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
            log.debug("one");
            log.debug("two");
            log.debug("over quota");
            log.debug("four");
            request.flush();
        }
        assertEquals(
            List.of("four"), messages(records), "overflow must remove prior ordinary history and the triggering entry"
        );
        assertTrue(
            records.stream().anyMatch(event -> event.kind() == DiagRecordKind.BUFFER_GAP),
            "discarded history must leave gap evidence"
        );

        records.clear();
        try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
            log.debug("capacity recycled");
            request.flush();
        }
        assertEquals(List.of("capacity recycled"), messages(records), "draining must free thread capacity");
    }

    @Test
    void globalCountAndScopeClaimsAreSharedAcrossConcurrentRequests()
    throws InterruptedException, ExecutionException, TimeoutException {
        final List<DiagRecord> records = new CopyOnWriteArrayList<>();
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.builder()
            .globalLimits(DiagBufferLimits.of(4, Duration.ZERO, 2))
            .overflowPolicy(BufferOverflowPolicy.ACTIVATE)
            .build(),

            records::add
        );
        final DiagLogger log = manager.logger(getClass());
        try (
            ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
            DiagScope scope = log.openScope(
                "outer"
            )
        ) {
            log.debug("held within the first request");
            final Future<?> competing = workers.submit(() -> {
                try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
                    assertThrows(
                        DiagScopeLimitException.class,
                        () -> log.openScope("globally too deep"),
                        "the second operation must respect global scope count"
                    );
                    request.clear();
                    log.debug("passed through after the global scope limit");
                }
            });
            competing.get(10, TimeUnit.SECONDS);
            assertEquals(
                List.of("passed through after the global scope limit"),
                messages(records),
                "scope refusal must activate only the second operation"
            );
            assertTrue(scope.sequence() > 0, "an admitted scope must have a sequence");
        }
        try (DiagScope scope = log.openScope("slot returned")) {
            assertTrue(scope.sequence() > 0, "an admitted scope must have a sequence");
        }
    }

    @Test
    void globalCountSelectsOnlyTheRequestThatCouldNotReserveCapacity()
    throws InterruptedException, ExecutionException, TimeoutException {
        final List<DiagRecord> records = new CopyOnWriteArrayList<>();
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.builder()
            .globalLimits(DiagBufferLimits.of(3, Duration.ZERO, 8))
            .overflowPolicy(BufferOverflowPolicy.ACTIVATE)
            .build(),

            records::add
        );
        final DiagLogger log = manager.logger(getClass());
        try (
            ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
            DiagScope first = log.openScope(
                OPERATION_SCOPE
            )
        ) {
            log.debug("held one");
            log.debug("held two");
            workers.submit(() -> {
                try (DiagScope second = log.openScope(OPERATION_SCOPE)) {
                    assertTrue(second.isActivated(), "the second operation must act on the shared count limit");
                    log.debug("second request");
                }
            }).get(10, TimeUnit.SECONDS);
            assertEquals(
                List.of("second request"), messages(records), "only the operation crossing the limit is activated"
            );
            assertFalse(first.isActivated(), "another operation cannot activate the first operation");
        }
    }

    /**
     * A producer over its quota replaces its own history without consuming another producer's records.
     *
     * @throws InterruptedException when the test thread stops waiting
     * @throws ExecutionException when the attached producer fails
     * @throws TimeoutException when the attached producer cannot finish
     */
    @Test
    void dropOldestRespectsTheProducingThreadWithinOneRequest()
    throws InterruptedException, ExecutionException, TimeoutException {
        final List<DiagRecord> records = new CopyOnWriteArrayList<>();
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.builder()
            .perThreadLimits(DiagBufferLimits.of(3, Duration.ZERO, 8))
            .overflowPolicy(BufferOverflowPolicy.DROP_OLDEST)
            .build(),

            records::add
        );
        final DiagLogger log = manager.logger(getClass());
        try (
            ExecutorService workers = Executors.newSingleThreadExecutor();
            DiagScope request = log.openScope(
                OPERATION_SCOPE
            )
        ) {
            log.debug("owner history");
            final DiagContextSnapshot snapshot = request.capture();
            workers.submit(() -> {
                try (DiagAttachment attachment = snapshot.attach()) {
                    assertNotNull(attachment, "the worker must join the original request");
                    log.debug("worker first");
                    log.debug("worker second");
                    log.debug("worker third");
                    log.debug("worker fourth");
                }
            }).get(10, TimeUnit.SECONDS);
            request.flush();
        }
        assertEquals(
            List.of("owner history", "worker second", "worker third", "worker fourth"),
            messages(records),
            "the worker's oldest record is the only ordinary record that may be evicted"
        );
        final List<String> gaps = (
            records.stream().filter(record -> record.kind() == DiagRecordKind.BUFFER_GAP)
            .map(DiagRecord::message).toList()
        );
        assertEquals(1, gaps.size(), "one eviction should produce one gap");
        assertTrue(gaps.getFirst().contains("dropped 1 record"), "the gap must describe the exact loss");
    }

    @Test
    void inheritedDepthCountsOnAnAttachedThreadAndDoesNotCorruptItsScope()
    throws InterruptedException, ExecutionException, TimeoutException {
        final List<DiagRecord> records = new CopyOnWriteArrayList<>();
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.builder()
            .perThreadLimits(DiagBufferLimits.of(40, Duration.ZERO, 2))
            .overflowPolicy(BufferOverflowPolicy.CLEAR_BUFFER)
            .build(),

            records::add
        );
        final DiagLogger log = manager.logger(getClass());
        try (
            ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
            DiagScope request = log.openScope(OPERATION_SCOPE);
            DiagScope outer = log.openScope("outer")
        ) {
            log.debug("discarded on depth refusal");
            final DiagContextSnapshot captured = request.capture();
            workers.submit(() -> {
                try (DiagAttachment attachment = captured.attach()) {
                    assertNotNull(attachment, "the captured context must still be attachable");
                    assertThrows(
                        DiagScopeLimitException.class,
                        () -> log.openScope("too deep"),
                        "the attached binding must include inherited depth"
                    );
                    log.info("still inside inherited scope");
                }
            }).get(10, TimeUnit.SECONDS);
            assertEquals(
                List.of("still inside inherited scope"),
                messages(records),
                "refusal must discard history and preserve the inherited scope"
            );
            assertEquals(
                outer.sequence(),
                records.getLast().scopeSequence(),
                "after refusal the earlier context must remain active"
            );
        }
    }

    @Test
    void timeoutActivatesIdleHistoryWithinEitherConfiguredAgeLimit() throws InterruptedException {
        checkDeadline(Duration.ofMillis(100), Duration.ZERO, BufferOverflowPolicy.ACTIVATE, DiagRecordKind.MESSAGE);
        checkDeadline(
            Duration.ofMillis(75), Duration.ofSeconds(30), BufferOverflowPolicy.ACTIVATE, DiagRecordKind.MESSAGE
        );
        checkDeadline(
            Duration.ZERO, Duration.ofMillis(100), BufferOverflowPolicy.CLEAR_BUFFER, DiagRecordKind.BUFFER_GAP
        );
    }

    /**
     * The worker exhausts the manager capacity with only another producer's records to consider for eviction.
     *
     * @throws InterruptedException when the test stops waiting
     * @throws ExecutionException when the attached worker fails
     * @throws TimeoutException when the worker cannot finish
     */
    @Test
    void globalOverflowKeepsOtherProducersRecords()
    throws InterruptedException, ExecutionException, TimeoutException {
        final List<DiagRecord> records = new CopyOnWriteArrayList<>();
        final DiagLoggingConfiguration settings = (
            DiagLoggingConfiguration.builder()
            .globalLimits(DiagBufferLimits.of(3, Duration.ZERO, 8))
            .overflowPolicy(BufferOverflowPolicy.DROP_OLDEST)
            .build()
        );
        final DiagLogger log = DiagLogManager.create(settings, records::add).logger(getClass());
        try (
            ExecutorService workers = Executors.newSingleThreadExecutor();
            DiagScope request = log.openScope(
                OPERATION_SCOPE
            )
        ) {
            log.debug("held first");
            log.debug("held second");
            final DiagContextSnapshot captured = request.capture();
            workers.submit(() -> {
                try (DiagAttachment attachment = captured.attach()) {
                    assertNotNull(attachment, "the limit must apply to a second producer of this request");
                    log.debug("new producer would exceed capacity");
                }
            }).get(10, TimeUnit.SECONDS);
            request.flush();
        }
        assertEquals(
            List.of("held first", "held second"), messages(records), "the retained producer owns both entries"
        );
        final List<DiagRecord> gaps = records.stream().filter(
            record -> record.kind() == DiagRecordKind.BUFFER_GAP
        ).toList();
        assertEquals(1, gaps.size(), "refusing the incoming message must report one gap");
    }

    private void checkDeadline(
        final Duration perThread,
        final Duration global,
        final BufferOverflowPolicy overflow,
        final DiagRecordKind expected
    ) throws InterruptedException {
        final CountDownLatch observed = new CountDownLatch(1);
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.builder()
            .perThreadLimits(DiagBufferLimits.of(100, perThread, 10))
            .globalLimits(DiagBufferLimits.of(1_000, global, 100))
            .overflowPolicy(overflow)
            .build(),

            record -> {
                if (record.kind() == expected) {
                    observed.countDown();
                }
            }
        );
        final DiagLogger log = manager.logger(getClass());
        try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
            log.debug("retained during an idle operation");
            assertTrue(
                observed.await(10, TimeUnit.SECONDS), "idle history should be selected without a subsequent log call"
            );
            assertEquals(
                overflow == BufferOverflowPolicy.ACTIVATE,
                request.isActivated(),
                "expiry must honor the selected overflow policy"
            );
        }
    }

    private static List<String> messages(final List<DiagRecord> records) {
        return records.stream().filter(record -> record.kind() == DiagRecordKind.MESSAGE).map(
            DiagRecord::message
        ).toList();
    }
}
