// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * Checks isolation between scheduled retention batches and the deadline thread's handling of destination failures.
 */
final class RetentionDeadlineTest {
    /**
     * Creates the test fixture used by JUnit.
     */
    RetentionDeadlineTest() {
    }

    /**
     * A failed delivery on the deadline thread is audited without preventing a later deadline.
     *
     * @throws InterruptedException when the test thread stops waiting
     */
    @Test
    void deadlineDeliveryFailureDoesNotStopTheScheduler() throws InterruptedException {
        final CountDownLatch audited = new CountDownLatch(1);
        final CountDownLatch nextDelivered = new CountDownLatch(1);
        final AtomicBoolean reject = new AtomicBoolean(true);
        final IllegalStateException unavailable = new IllegalStateException("expired destination failure");
        final AtomicReference<Exception> reported = new AtomicReference<>();
        final DiagLoggingConfiguration settings = (
            DiagLoggingConfiguration.builder()
            .perThreadLimits(DiagBufferLimits.of(100, Duration.ofMillis(100), 8))
            .overflowPolicy(BufferOverflowPolicy.ACTIVATE)
            .errorManager((kind, message, failure) -> {
                reported.set(failure);
                audited.countDown();
            })
            .build()
        );
        final DiagLogger log = DiagLogManager.create(
            settings,
            record -> {
                if (record.kind() == DiagRecordKind.SCOPE_OPENED) {
                    if (reject.getAndSet(false)) throw unavailable;
                    nextDelivered.countDown();
                }
            }
        ).logger(getClass());

        try (DiagScope failed = log.openScope("first block")) {
            log.debug("failed block");
            assertTrue(audited.await(10, TimeUnit.SECONDS), "the deadline must report failed delivery");
            assertSame(unavailable, reported.get(), "the original destination failure remains available");
            assertTrue(failed.isActivated(), "the deadline still activates the block");
        }
        try (DiagScope next = log.openScope("next block")) {
            log.debug("next block");
            assertTrue(nextDelivered.await(10, TimeUnit.SECONDS), "the scheduler must process the next block");
            assertTrue(next.isActivated(), "a later deadline must still take effect");
        }
    }

    /**
     * An explicit drain releases a pending deadline and keeps the next batch independent.
     */
    @Test
    void drainingBeforeTheDeadlineKeepsBatchesIndependent() {
        final List<DiagRecord> events = new CopyOnWriteArrayList<>();
        final DiagLoggingConfiguration settings = (
            DiagLoggingConfiguration.builder()
            .perThreadLimits(DiagBufferLimits.of(100, Duration.ofDays(1), 8))
            .overflowPolicy(BufferOverflowPolicy.ACTIVATE)
            .build()
        );
        final DiagLogger log = DiagLogManager.create(settings, events::add).logger(getClass());
        try (DiagScope request = log.openScope("operation")) {
            log.debug("first batch");
            request.flush();
            assertEquals(List.of("first batch"), messages(events), "the first batch must be selected exactly once");
            log.debug("second batch");
            assertFalse(request.isActivated(), "a drain does not change the activation policy");
            assertEquals(1, messages(events).size(), "the second batch should still be retained");
            request.flush();
            assertEquals(
                List.of("first batch", "second batch"), messages(events), "a later drain selects only new data"
            );
        }
    }

    /**
     * Delivers a superseded callback in each cancellation state without waiting for a scheduler race.
     *
     * @throws IllegalAccessException when JVM lookup of the timer callback is unavailable
     * @throws NoSuchMethodException when the callback signature changes
     * @throws NoSuchFieldException when the ticket field moves
     */
    @Test
    void anObsoleteCallbackCannotActivateAnEmptyOrReplacementBatch()
    throws IllegalAccessException, NoSuchMethodException, NoSuchFieldException {
        final List<DiagRecord> published = new CopyOnWriteArrayList<>();
        final DiagLoggingConfiguration settings = (
            DiagLoggingConfiguration.builder()
            .perThreadLimits(DiagBufferLimits.of(100, Duration.ofDays(1), 8)).build()
        );
        final BlockHistory state = new BlockHistory(
            new BlockHistoryRecords(() -> 100L, Clock.systemUTC()),
            DiagContext.empty(),
            settings,
            published::add,
            new RetentionBudget()
        );
        final MethodHandles.Lookup internal = MethodHandles.privateLookupIn(BlockHistory.class, MethodHandles.lookup());
        final VarHandle ticket = internal.findVarHandle(BlockHistory.class, "deadlineTicket", long.class);
        final MethodHandle expire = internal.findVirtual(
            BlockHistory.class, "expire", MethodType.methodType(void.class, long.class)
        );
        try {
            state.accept(retained(1));
            final long obsolete = (long) ticket.get(state);
            state.flush();
            assertDoesNotThrow(
                () -> { expire.invokeExact(state, obsolete); }, "drained state ignores its old deadline"
            );
            state.accept(retained(2));
            assertDoesNotThrow(() -> { expire.invokeExact(state, obsolete); }, "a replacement keeps its own ticket");
            assertFalse(state.activated(), "a stale callback must not activate a batch");
            assertEquals(List.of(), published, "a stale callback must publish nothing");
            assertEquals(
                List.of(2L), state.flush().stream().map(DiagRecord::sequence).toList(), "the new batch remains live"
            );
        } finally {
            state.abandon();
        }
    }

    /**
     * Makes one selectable record for a timer batch.
     * @param sequence record order
     *
     * @return ordinary retained event
     */
    private static DiagRecord retained(final long sequence) {
        return new InternalDiagRecord(
            sequence,
            Instant.EPOCH,
            new DiagTextToken("deadline.fixture"),
            DiagLevel.DEBUG,
            DiagRecordKind.MESSAGE,
            1,
            0,
            0,
            DiagContext.empty(),
            DiagContextChange.empty(),
            null,
            () -> "pending",
            null,
            DiagErrorManager.reportingFirstFailure()
        );
    }

    /**
     * Extracts application messages from one delivery recording.
     * @param records recorded events
     *
     * @return delivered application messages
     */
    private static List<String> messages(final List<DiagRecord> records) {
        return (
            records.stream().filter(record -> record.kind() == DiagRecordKind.MESSAGE)
            .map(DiagRecord::message).toList()
        );
    }
}
