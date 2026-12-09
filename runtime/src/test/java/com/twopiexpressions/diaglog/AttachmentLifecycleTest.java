// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Checks exact attachment ownership and orderly release of shared requests across threads.
 */
final class AttachmentLifecycleTest {
    /**
     * Name of the outer block used by the fixture.
     */
    private static final String OPERATION_SCOPE = "operation";

    /**
     * Separator of the per-thread context operations that a test destination fails, as in {@code replace+restore}.
     */
    private static final Pattern OPERATIONS = Pattern.compile("\\+");

    /**
     * The per-thread context operation that saves the context preceding a binding.
     */
    private static final String SAVE = "save";

    /**
     * The per-thread context operation that sets a binding's entries.
     */
    private static final String REPLACE = "replace";

    /**
     * The per-thread context operation that restores the saved context.
     */
    private static final String RESTORE = "restore";

    /**
     * A replacement with no entries, which removes a binding's entries when nothing could be saved.
     */
    private static final String REMOVE = "remove";

    /**
     * Creates the test fixture used by JUnit.
     */
    AttachmentLifecycleTest() {
    }

    /**
     * A failed attempt to detach must leave ownership intact until the attached scope can close.
     *
     * @throws InterruptedException when the test thread is interrupted
     * @throws ExecutionException when the attached worker fails
     * @throws TimeoutException when the attached worker does not finish
     */
    @Test
    @SuppressWarnings("try") // This case explicitly exercises a failed close and its retry.
    void canCloseScopesAndRetryAnEarlyDetach()
    throws InterruptedException, ExecutionException, TimeoutException {
        final List<DiagRecord> records = new CopyOnWriteArrayList<>();
        final DiagLogManager manager = DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add);
        final DiagLogger log = manager.logger(getClass());
        try (
            ExecutorService workers = Executors.newSingleThreadExecutor();
            DiagScope request = log.openScope(
                OPERATION_SCOPE
            )
        ) {
            final DiagContextSnapshot snapshot = request.capture();
            workers.submit(() -> {
                try (DiagAttachment attachment = snapshot.attach()) {
                    try (DiagScope scope = log.openScope("attached operation")) {
                        assertThrows(
                            IllegalStateException.class,
                            attachment::close,
                            "detachment must wait for owned scopes to close"
                        );
                        log.info("still attached");
                        assertEquals(scope.sequence(), records.getLast().scopeSequence(), "failed detach keeps scope");
                    }
                    attachment.close();
                    attachment.close();
                    log.info("detached");
                    assertEquals(0L, records.getLast().requestSequence(), "reattempt and duplicate close must be safe");
                }
            }).get(10, TimeUnit.SECONDS);
            log.info("root remains");
            assertEquals(request.sequence(), records.getLast().requestSequence(), "the root can still end normally");
        }
        assertEquals(
            1L,
            records.stream().filter(
                record -> record.kind() == DiagRecordKind.SCOPE_CLOSED && record.outerScopeSequence() == 0
            ).count(),
            "the recovered attachment must release its original request slot"
        );
    }

    /**
     * Scope and request handles cannot act on a different thread's active operation.
     *
     * @throws InterruptedException when the test thread is interrupted
     * @throws ExecutionException when the unrelated worker fails
     * @throws TimeoutException when the unrelated worker does not finish
     */
    @Test
    void handlesRefuseAForeignBinding()
    throws InterruptedException, ExecutionException, TimeoutException {
        final List<DiagRecord> records = new CopyOnWriteArrayList<>();
        final DiagLogger log = DiagLogManager.create(
            DiagLoggingConfiguration.defaults(), records::add
        ).logger(getClass());
        try (
            ExecutorService workers = Executors.newSingleThreadExecutor();
            DiagScope request = log.openScope(OPERATION_SCOPE);
            DiagScope scope = request.openScope("owned scope")
        ) {
            final DiagContextSnapshot owned = request.capture();
            workers.submit(() -> {
                assertThrows(IllegalStateException.class, request::flush, "a request handle requires a live binding");
                assertThrows(IllegalStateException.class, scope::close, "only the owner may close an active scope");
                try (DiagScope foreign = log.openScope(OPERATION_SCOPE)) {
                    assertThrows(IllegalStateException.class, owned::attach, "an occupied binding cannot be replaced");
                    assertThrows(
                        IllegalStateException.class, scope::close, "a foreign request cannot close this scope"
                    );
                    assertTrue(
                        records.stream().map(DiagRecord::message)
                        .anyMatch(message -> message.contains("without its diagnostic binding")),

                        "the diagnostic must distinguish a wrong thread from an already-retired scope"
                    );
                    assertThrows(IllegalStateException.class, request::clear, "the foreign binding must be refused");
                    assertFalse(foreign.isActivated(), "the failure must leave the unrelated operation alone");
                }
            }).get(10, TimeUnit.SECONDS);
            try (DiagScope nested = log.openScope("additional block")) {
                assertTrue(nested.sequence() > scope.sequence(), "the same entry point opens a nested block");
            }
            log.info("owned record");
            assertEquals(scope.sequence(), records.getLast().scopeSequence(), "the original scope remains usable");
        }
    }

    /**
     * An attachment holds when its destination fails to save, set or restore the per-thread context: each failure is
     * reported, the worker logs under the request and detaches, and the owner then closes the request. When the
     * context could not be saved, detaching removes the entries the attachment set instead of restoring.
     *
     * @throws InterruptedException when the test thread is interrupted
     * @throws ExecutionException when the worker fails
     * @throws TimeoutException when the worker does not finish
     */
    @Test
    void anAttachmentHoldsWhenTheDestinationsPerThreadContextFails()
    throws InterruptedException, ExecutionException, TimeoutException {
        assertEquals(
            new AttachmentOutcome(List.of("save unavailable"), List.of(SAVE, REPLACE, REMOVE)),
            attachWhileTheDestinationFails(SAVE),
            "an unsaved context is cleared of the attachment's entries"
        );
        assertEquals(
            new AttachmentOutcome(List.of("replace unavailable"), List.of(SAVE, REPLACE, RESTORE)),
            attachWhileTheDestinationFails(REPLACE),
            "a context that could not be set is still restored"
        );
        assertEquals(
            new AttachmentOutcome(
                List.of("replace unavailable", "restore unavailable"), List.of(SAVE, REPLACE, RESTORE)
            ),
            attachWhileTheDestinationFails(REPLACE + "+" + RESTORE),
            "every failure is reported"
        );
    }

    /**
     * A close from a thread that does not own a live request is refused and changes nothing, whether that thread
     * has no request or a request of its own; the owner then closes the request once.
     *
     * @throws InterruptedException when the test thread is interrupted
     * @throws ExecutionException when the other thread fails
     * @throws TimeoutException when the other thread does not finish
     */
    @Test
    @SuppressWarnings("PMD.CloseResource") // The refused closes and the owner's close are asserted explicitly.
    void aCloseFromAnotherThreadIsRefusedAndChangesNothing()
    throws InterruptedException, ExecutionException, TimeoutException {
        final List<DiagRecord> records = new CopyOnWriteArrayList<>();
        final DiagLogger log = DiagLogManager.create(
            DiagLoggingConfiguration.builder().closePassthroughThreshold(DiagLevelCriteria.ALL).build(), records::add
        ).logger(getClass());
        final DiagScope request = log.openScope(OPERATION_SCOPE);
        try (ExecutorService others = Executors.newSingleThreadExecutor()) {
            others.submit(() -> {
                final IllegalStateException unbound = assertThrows(
                    IllegalStateException.class, request::close, "a thread without a request cannot close it"
                );
                assertTrue(unbound.getMessage().contains("not bound"), "the refusal names the reason");
                try (DiagScope own = log.openScope(OPERATION_SCOPE)) {
                    assertFalse(own.isActivated(), "the other thread runs its own request");
                    assertThrows(
                        IllegalStateException.class, request::close, "a thread with its own request cannot close it"
                    );
                }
                return null;
            }).get(10, TimeUnit.SECONDS);
        }
        final long requestSequence = request.sequence();
        request.close();
        assertEquals(
            1,
            records.stream().filter(
                record -> record.kind() == DiagRecordKind.SCOPE_CLOSED
                && record.requestSequence() == requestSequence
            ).count(),
            "the owner closes the request once"
        );
    }

    /**
     * What an attachment whose destination failed produced.
     *
     * @param reported messages of the destination failures that DiagLog reported
     * @param workerCalls per-thread context operations performed on the worker's thread, in order
     */
    private record AttachmentOutcome(List<String> reported, List<String> workerCalls) {
    }

    /**
     * Attaches a worker while the destination's per-thread context fails, logs under the request, detaches, and
     * closes the request.
     *
     * @param failing the per-thread context operations that fail, joined by {@code +}
     *
     * @return the reported failures and the worker's per-thread context operations
     *
     * @throws InterruptedException when the test thread is interrupted
     * @throws ExecutionException when the worker fails
     * @throws TimeoutException when the worker does not finish
     */
    private AttachmentOutcome attachWhileTheDestinationFails(final String failing)
    throws InterruptedException, ExecutionException, TimeoutException {
        final AtomicReference<String> failure = new AtomicReference<>();
        final FailingAmbientSink sink = new FailingAmbientSink(failure);
        final RecordingErrorManager reports = new RecordingErrorManager();
        final DiagLogger log = DiagLogManager.create(
            DiagLoggingConfiguration.builder()
            .closePassthroughThreshold(DiagLevelCriteria.ALL)
            .errorManager(reports)
            .build(),

            sink
        ).logger(getClass());
        try (ExecutorService workers = Executors.newSingleThreadExecutor()) {
            final long requestSequence;
            final List<String> workerCalls;
            try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
                requestSequence = request.sequence();
                final DiagContextSnapshot snapshot = request.capture();
                sink.calls.clear();
                failure.set(failing);
                workers.submit(() -> {
                    try (DiagAttachment _ = snapshot.attach()) {
                        log.info("worker work");
                    }
                    return null;
                }).get(10, TimeUnit.SECONDS);
                failure.set(null);
                workerCalls = List.copyOf(sink.calls);
            }
            assertTrue(
                sink.records.stream().anyMatch(
                    record -> "worker work".equals(record.message()) && record.requestSequence() == requestSequence
                ),
                failing + ": the worker logged under the request"
            );
            assertEquals(
                DiagRecordKind.SCOPE_CLOSED, sink.records.getLast().kind(), failing + ": the request closed"
            );
            return new AttachmentOutcome(reports.failures().stream().map(Throwable::getMessage).toList(), workerCalls);
        }
    }

    /**
     * Destination whose per-thread context fails on demand.
     */
    private static final class FailingAmbientSink implements DiagSink, DiagAmbientContext {
        /**
         * Records written, in order.
         */
        private final List<DiagRecord> records = new CopyOnWriteArrayList<>();

        /**
         * Per-thread context operations performed, in order; {@code remove} is a replacement with no entries.
         */
        private final List<String> calls = new CopyOnWriteArrayList<>();

        /**
         * The operations that fail, joined by {@code +}, or {@code null}.
         */
        private final AtomicReference<String> failure;

        /**
         * Creates the destination.
         *
         * @param failure the operations that fail, joined by {@code +}, or {@code null}
         */
        private FailingAmbientSink(final AtomicReference<String> failure) {
            this.failure = failure;
        }

        @Override
        public void write(final DiagRecord record) {
            records.add(record);
        }

        @Override
        public @Nullable Object save() {
            calls.add(SAVE);
            fail(SAVE);
            return null;
        }

        @Override
        public void replace(final Set<String> previous, final Map<String, String> entries) {
            calls.add(entries.isEmpty() ? REMOVE : REPLACE);
            fail(REPLACE);
        }

        @Override
        public void restore(@Nullable final Object saved) {
            calls.add(RESTORE);
            fail(RESTORE);
        }

        /**
         * Throws when the named operation is among those set to fail.
         *
         * @param operation the operation being performed
         */
        private void fail(final String operation) {
            final String failing = failure.get();
            if (failing != null && OPERATIONS.splitAsStream(failing).anyMatch(operation::equals)) {
                throw new IllegalStateException(operation + " unavailable");
            }
        }
    }

    /**
     * A root close refused while a worker is attached changes nothing: the worker keeps working under its captured
     * coordinates, detaches, and the owner's repeated close then ends the request once.
     *
     * @throws InterruptedException when the test thread is interrupted
     * @throws ExecutionException when the worker fails
     * @throws TimeoutException when coordination does not finish
     */
    @Test
    @SuppressWarnings("PMD.CloseResource") // The close refusal and the repeated close are asserted explicitly.
    void refusedRootCloseKeepsTheRequestLiveUntilTheWorkerDetaches()
    throws InterruptedException, ExecutionException, TimeoutException {
        final List<DiagRecord> records = new CopyOnWriteArrayList<>();
        final DiagLogger log = DiagLogManager.create(
            DiagLoggingConfiguration.builder().closePassthroughThreshold(DiagLevelCriteria.ALL).build(), records::add
        ).logger(getClass());
        final CountDownLatch attached = new CountDownLatch(1);
        final CountDownLatch refusedOnce = new CountDownLatch(1);
        final CountDownLatch detached = new CountDownLatch(1);
        final AtomicReference<DiagAttachment> workerBinding = new AtomicReference<>();
        try (ExecutorService workers = Executors.newSingleThreadExecutor()) {
            final DiagScope request = log.openScope(OPERATION_SCOPE);
            final DiagContextSnapshot snapshot = request.capture();
            final Future<?> worker = workers.submit(() -> {
                try (DiagAttachment lifetime = snapshot.attach()) {
                    workerBinding.set(lifetime);
                    attached.countDown();
                    assertTrue(refusedOnce.await(10, TimeUnit.SECONDS), "the owner must attempt completion");
                    log.info("work after the refused close");
                    assertThrows(
                        IllegalStateException.class, request::close, "a worker cannot close the owner's request"
                    );
                }
                detached.countDown();
                try (DiagScope replacement = log.openScope(OPERATION_SCOPE)) {
                    assertFalse(replacement.isActivated(), "the detached attachment must release its thread");
                }
                return null;
            });
            try {
                assertTrue(attached.await(10, TimeUnit.SECONDS), "the worker must acquire its binding");
                final DiagAttachment foreign = workerBinding.get();
                assertNotNull(foreign, "the published handle belongs to the worker");
                assertThrows(
                    IllegalStateException.class, foreign::close, "the root thread cannot detach the worker's binding"
                );
                final IllegalStateException refused = assertThrows(
                    IllegalStateException.class, request::close, "the root cannot close over a worker"
                );
                assertTrue(
                    refused.getMessage().contains("attached binding"),
                    "the refusal must identify the outstanding binding"
                );
            } finally {
                refusedOnce.countDown();
            }
            assertTrue(detached.await(10, TimeUnit.SECONDS), "the worker must detach");
            log.info("owner work after the worker detached");
            final long requestSequence = request.sequence();
            request.close();
            worker.get(10, TimeUnit.SECONDS);
            assertEquals(
                1,
                records.stream().filter(
                    record -> record.kind() == DiagRecordKind.SCOPE_CLOSED
                    && record.requestSequence() == requestSequence
                ).count(),
                "the repeated close ends the request once"
            );
            assertTrue(
                records.stream().anyMatch(
                    record -> record.requestSequence() == requestSequence
                    && "work after the refused close".equals(record.message())
                ),
                "the worker's work after the refusal belongs to the live request"
            );
        }
    }
}
