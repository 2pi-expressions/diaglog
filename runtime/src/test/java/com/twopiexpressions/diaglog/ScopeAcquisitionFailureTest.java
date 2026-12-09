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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * Exercises failures during scope acquisition and the cleanup of partially delivered openings.
 */
final class ScopeAcquisitionFailureTest {
    /**
     * Creates the fixture for JUnit.
     */
    ScopeAcquisitionFailureTest() {
    }

    @Test
    void scopeLimitRefusalRemainsPrimaryWhenItsBufferCannotBeDelivered() {
        final AtomicBoolean rejectFirst = new AtomicBoolean(true);
        final IllegalStateException unavailable = new IllegalStateException("unavailable destination");
        final RecordingErrorManager reports = new RecordingErrorManager();
        final DiagLoggingConfiguration settings = (
            DiagLoggingConfiguration.builder()
            .perThreadLimits(DiagBufferLimits.of(100, Duration.ZERO, 2))
            .overflowPolicy(BufferOverflowPolicy.ACTIVATE)
            .errorManager(reports)
            .build()
        );
        final DiagLogger log = DiagLogManager.create(
            settings,
            _ -> {
                if (rejectFirst.getAndSet(false)) throw unavailable;
            }
        ).logger(getClass());
        try (DiagScope request = log.openScope("operation"); DiagScope scope = request.openScope("active scope")) {
            final DiagScopeLimitException refusal = assertThrows(
                DiagScopeLimitException.class, () -> log.openScope("too deep"), "the scope limit is refused"
            );
            assertEquals(0, refusal.getSuppressed().length, "the destination's failure is not the caller's");
            assertEquals(List.of(unavailable), reports.failures(), "the failed delivery is reported");
            assertTrue(scope.sequence() > request.sequence(), "the successfully acquired scope still owns the depth");
            assertTrue(request.isActivated(), "the overflow policy was applied");
        }
    }

    /**
     * A scope whose opening cannot be delivered still opens, while a worker attaches to the request during that
     * delivery: the failure is reported, the worker keeps logging under the request, and every block then closes
     * normally.
     *
     * @throws InterruptedException when the test thread is interrupted
     * @throws ExecutionException when the worker fails
     * @throws TimeoutException when the worker cannot finish
     */
    @Test
    void aScopeWhoseOpeningCannotBeDeliveredStaysOpenBesideAnAttachedWorker()
    throws InterruptedException, ExecutionException, TimeoutException {
        final CountDownLatch joined = new CountDownLatch(1);
        final CountDownLatch openingFailed = new CountDownLatch(1);
        final IllegalStateException unavailable = new IllegalStateException("opening could not reach its destination");
        final AtomicReference<Consumer<DiagRecord>> onScopeOpening = new AtomicReference<>();
        final List<DiagRecord> written = new CopyOnWriteArrayList<>();
        final RecordingErrorManager reports = new RecordingErrorManager();
        final DiagLogger log = DiagLogManager.create(
            DiagLoggingConfiguration.builder().errorManager(reports).build(),
            event -> {
                if (event.kind() == DiagRecordKind.SCOPE_OPENED) {
                    final Consumer<DiagRecord> observer = onScopeOpening.get();
                    if (observer != null) observer.accept(event);
                }
                written.add(event);
            }
        ).logger(getClass());
        try (ExecutorService workers = Executors.newSingleThreadExecutor()) {
            try (DiagScope owner = log.openScope("operation")) {
                owner.activate();
                final AtomicReference<Future<?>> worker = new AtomicReference<>();
                onScopeOpening.set(_ -> {
                    worker.set(attachAgainstAnOpening(workers, log, owner.capture(), joined, openingFailed));
                    awaitWorker(joined);
                    throw unavailable;
                });
                try (DiagScope scope = log.openScope("opening that cannot be delivered")) {
                    onScopeOpening.set(null);
                    openingFailed.countDown();
                    assertEquals(List.of(unavailable), reports.failures(), "the failed delivery is reported");
                    worker.get().get(10, TimeUnit.SECONDS);
                    log.info("owner work");
                    assertEquals(scope.sequence(), written.getLast().scopeSequence(), "the scope stays open");
                }
            }
            assertTrue(
                written.stream().anyMatch(record -> record.kind() == DiagRecordKind.SCOPE_CLOSED),
                "the owner closes the request once the worker has detached"
            );
        }
    }

    /**
     * Attaches while the opening is being delivered and keeps logging under the request after that delivery fails.
     * @param workers executor for the simulated second producer
     * @param log logger from the same manager
     * @param snapshot captured request root
     * @param joined signal that the request has a live attachment
     * @param openingFailed signal that the opening's delivery has failed and the scope has opened
     *
     * @return worker completion
     */
    private static Future<?> attachAgainstAnOpening(
        final ExecutorService workers,
        final DiagLogger log,
        final DiagContextSnapshot snapshot,
        final CountDownLatch joined,
        final CountDownLatch openingFailed
    ) {
        return workers.submit(() -> {
            try (DiagAttachment attachment = snapshot.attach()) {
                assertNotNull(attachment, "the request is attachable while the opening is delivered");
                joined.countDown();
                assertTrue(openingFailed.await(10, TimeUnit.SECONDS), "the producer must finish the opening");
                log.info("worker work");
            }
            try (DiagScope independent = log.openScope("operation")) {
                assertFalse(independent.isActivated(), "the worker can detach and open another request");
            }
            return null;
        });
    }

    /**
     * Waits for the actual attach inside a synchronous sink callback.
     * @param joined signal published by the worker
     */
    private static void awaitWorker(final CountDownLatch joined) {
        try {
            assertTrue(joined.await(10, TimeUnit.SECONDS), "the worker must attach before the destination fails");
        } catch (final InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted waiting for the scope attachment", interrupted);
        }
    }
}
