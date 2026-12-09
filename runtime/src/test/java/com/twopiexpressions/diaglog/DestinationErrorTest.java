// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

/**
 * A Java {@link Error} raised by the destination is not one of the destination failures that DiagLog reports: it
 * propagates to the caller. When it ends a call that would have returned a handle, DiagLog releases the thread, so
 * that the thread is not left bound to a block nobody can close.
 */
final class DestinationErrorTest {
    /**
     * Name of the outer block used by the fixture.
     */
    private static final String OPERATION_SCOPE = "operation";

    /**
     * Assertion message for an error that reached the caller unchanged.
     */
    private static final String PROPAGATES = "the error propagates";

    /**
     * Creates the fixture for JUnit.
     */
    DestinationErrorTest() {
    }

    /**
     * Records delivered successfully, in order.
     */
    private final List<DiagRecord> written = new CopyOnWriteArrayList<>();

    /**
     * Error to raise for the next record of this kind, or {@code null}.
     */
    private final AtomicReference<DiagRecordKind> failing = new AtomicReference<>();

    /**
     * The error the destination raises.
     */
    private final StackOverflowError error = new StackOverflowError("destination overflowed its stack");

    /**
     * Creates a logger whose destination raises {@link #error} once for the kind set in {@link #failing}.
     *
     * @param configuration logging settings
     *
     * @return logger writing to that destination
     */
    private DiagLogger logger(final DiagLoggingConfiguration configuration) {
        return DiagLogManager.create(
            configuration,
            record -> {
                if (failing.compareAndSet(record.kind(), null)) {
                    throw error;
                }
                written.add(record);
            }
        ).logger(getClass());
    }

    /**
     * Deferred writes use the error manager in force when each message was created.
     */
    @Test
    void routesDeferredFailuresToTheOriginalBlockReporter() {
        final RecordingErrorManager global = new RecordingErrorManager();
        final RecordingErrorManager outerErrors = new RecordingErrorManager();
        final RecordingErrorManager innerErrors = new RecordingErrorManager();
        final IllegalStateException inheritedFailure = new IllegalStateException("inherited reporter");
        final IllegalStateException namedFailure = new IllegalStateException("inner reporter");
        final DiagLoggingConfiguration configuration = DiagLoggingConfiguration.builder().errorManager(global).build();
        final DiagLogger log = DiagLogManager.create(
            configuration,
            record -> {
                if (record.kind() == DiagRecordKind.MESSAGE) {
                    throw "inherited".equals(record.message()) ? inheritedFailure : namedFailure;
                }
            }
        ).logger(getClass());

        try (DiagScope outer = log.openScope(OPERATION_SCOPE); DiagScope inner = outer.openScope("item")) {
            outer.setErrorManager(outerErrors);
            log.debug("inherited");
            inner.setErrorManager(innerErrors);
            log.debug("local");
            assertTrue(outerErrors.failures().isEmpty(), "buffering delays writes");
            inner.flush();
            assertEquals(
                List.of(inheritedFailure), outerErrors.failures(), "the first record inherits the outer handler"
            );
            assertEquals(List.of(namedFailure), innerErrors.failures(), "the second record uses the new handler");
            assertEquals(
                List.of(DiagErrorManager.Failure.WRITE), innerErrors.kinds(), "the manager sees a write failure"
            );
            assertTrue(global.failures().isEmpty(), "the configured fallback receives neither record");
        }
    }

    /**
     * The default reporter emits the first failure with its cause and suppresses repeated failures.
     */
    @Test
    @ResourceLock(Resources.SYSTEM_ERR)
    @SuppressWarnings("SystemOut") // The default reporter uses standard error and the test restores it.
    void defaultReporterWritesTheFirstFailureOnce() {
        final DiagErrorManager reporter = DiagErrorManager.reportingFirstFailure();
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        final PrintStream originalError = System.err;
        try (PrintStream captured = new PrintStream(output, /* autoFlush= */ true, StandardCharsets.UTF_8)) {
            try {
                System.setErr(captured);
                reporter.error(
                    DiagErrorManager.Failure.WRITE, "first write", new IllegalStateException("original cause")
                );
                reporter.error(
                    DiagErrorManager.Failure.WRITE, "second write", new IllegalStateException("later cause")
                );
            } finally {
                System.setErr(originalError);
            }
        }

        final String diagnostic = output.toString(StandardCharsets.UTF_8);
        assertTrue(diagnostic.contains("first write"), "the error identifies the first failed operation");
        assertTrue(diagnostic.contains("IllegalStateException: original cause"), "the stack trace preserves the cause");
        assertFalse(diagnostic.contains("later cause"), "repeated failures do not flood standard error");
    }

    @Test
    void anErrorWhileOpeningARequestReleasesTheThread() {
        final DiagLogger log = logger(
            DiagLoggingConfiguration.builder().activationThreshold(DiagLevelCriteria.TRACE).build()
        );
        failing.set(DiagRecordKind.SCOPE_OPENED);
        assertSame(error, assertThrows(StackOverflowError.class, () -> log.openScope(OPERATION_SCOPE)), PROPAGATES);
        try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
            log.info("next request");
            assertEquals(request.sequence(), written.getLast().requestSequence(), "the thread is free");
        }
    }

    @Test
    void anErrorWhileOpeningAScopeRestoresTheOuterBlock() {
        final DiagLogger log = logger(DiagLoggingConfiguration.defaults());
        try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
            request.activate();
            failing.set(DiagRecordKind.SCOPE_OPENED);
            assertSame(
                error,
                assertThrows(StackOverflowError.class, () -> log.openScope("interrupted")),
                PROPAGATES
            );
            log.info("at the root");
            assertEquals(request.sequence(), written.getLast().scopeSequence(), "the outer scope is current again");
        }
    }

    @Test
    @SuppressWarnings("PMD.CloseResource") // The close under test is called explicitly.
    void anErrorWhileClosingAnImplicitScopeEndsItsRequest() {
        final DiagLogger log = logger(DiagLoggingConfiguration.defaults());
        final DiagScope scope = log.openScope("implicit operation");
        log.error("activate before closing");
        failing.set(DiagRecordKind.SCOPE_CLOSED);
        assertSame(error, assertThrows(StackOverflowError.class, scope::close), PROPAGATES);
        log.info("outside");
        assertEquals(0L, written.getLast().requestSequence(), "the implicit request has ended");
    }

    @Test
    void anErrorWhileReportingAScopeFailureStillCountsAsReported() {
        final DiagLogger log = logger(DiagLoggingConfiguration.defaults());
        try (DiagScope request = log.openScope(OPERATION_SCOPE); DiagScope scope = log.openScope("failing operation")) {
            request.activate();
            failing.set(DiagRecordKind.SCOPE_FAILED);
            final IllegalArgumentException cause = new IllegalArgumentException("operation failed");
            assertSame(error, assertThrows(StackOverflowError.class, () -> scope.failure(cause)), PROPAGATES);
            final IllegalStateException repeated = assertThrows(
                IllegalStateException.class, () -> scope.failure(cause), "the failure was already reported"
            );
            assertTrue(repeated.getMessage().contains("already reported"), "the refusal names the reason");
        }
    }

    @Test
    @SuppressWarnings("PMD.CloseResource") // The close under test is called explicitly.
    void anErrorWhileClosingAnExplicitScopeStillClosesIt() {
        final DiagLogger log = logger(DiagLoggingConfiguration.defaults());
        try (DiagScope request = log.openScope(OPERATION_SCOPE)) {
            request.activate();
            final DiagScope scope = log.openScope("explicit operation");
            failing.set(DiagRecordKind.SCOPE_CLOSED);
            assertSame(error, assertThrows(StackOverflowError.class, scope::close), PROPAGATES);
            log.info("at the root");
            assertEquals(request.sequence(), written.getLast().scopeSequence(), "the inner scope is closed");
        }
    }

    /**
     * An error while a scope's opening is delivered, after a worker has attached inside that scope, abandons the
     * request, which no thread could otherwise close; the worker can still detach and start its own request.
     *
     * @throws InterruptedException when the test thread is interrupted
     * @throws ExecutionException when the worker fails
     * @throws TimeoutException when the worker does not finish
     */
    @Test
    void anErrorWhileAWorkerHoldsTheOpeningScopeAbandonsTheRequest()
    throws InterruptedException, ExecutionException, TimeoutException {
        final CountDownLatch attached = new CountDownLatch(1);
        final CountDownLatch abandoned = new CountDownLatch(1);
        final AtomicReference<Future<?>> worker = new AtomicReference<>();
        final AtomicReference<DiagScope> owner = new AtomicReference<>();
        final AtomicReference<DiagLogger> shared = new AtomicReference<>();
        try (ExecutorService workers = Executors.newSingleThreadExecutor()) {
            shared.set(DiagLogManager.create(
                DiagLoggingConfiguration.defaults(),
                record -> {
                    if (
                        record.outerScopeSequence() != 0 && record.kind() == DiagRecordKind.SCOPE_OPENED
                        && worker.get() == null
                    ) {
                        // While its opening is delivered, the new scope is already the owner's current block.
                        final DiagContextSnapshot opening = owner.get().capture();
                        worker.set(
                            workers.submit(() -> holdTheOpeningScope(shared.get(), opening, attached, abandoned))
                        );
                        await(attached);
                        throw error;
                    }
                }
            ).logger(getClass()));
            final DiagLogger log = shared.get();
            owner.set(log.openScope(OPERATION_SCOPE));
            owner.get().activate();
            assertSame(
                error, assertThrows(StackOverflowError.class, () -> log.openScope("held")), PROPAGATES
            );
            abandoned.countDown();
            worker.get().get(10, TimeUnit.SECONDS);
            owner.get().close();
            try (DiagScope fresh = log.openScope(OPERATION_SCOPE)) {
                assertFalse(fresh.isActivated(), "the owner's thread is free");
            }
        }
    }

    /**
     * Attaches inside the scope being opened, waits until the owner has failed, and detaches.
     *
     * @param log logger of the shared manager
     * @param opening snapshot of the scope being opened
     * @param attached signal that the worker holds the scope
     * @param abandoned signal that the owner's opening has failed
     *
     * @return nothing
     *
     * @throws InterruptedException when the worker is interrupted
     */
    private static @Nullable Void holdTheOpeningScope(
        final DiagLogger log,
        final DiagContextSnapshot opening,
        final CountDownLatch attached,
        final CountDownLatch abandoned
    ) throws InterruptedException {
        try (DiagAttachment _ = opening.attach()) {
            attached.countDown();
            assertTrue(abandoned.await(10, TimeUnit.SECONDS), "the owner must fail the opening");
        }
        try (DiagScope own = log.openScope(OPERATION_SCOPE)) {
            assertFalse(own.isActivated(), "the worker's thread is free");
        }
        return null;
    }

    /**
     * Waits inside the destination for the worker to attach.
     *
     * @param signal the worker's signal
     */
    private static void await(final CountDownLatch signal) {
        try {
            assertTrue(signal.await(10, TimeUnit.SECONDS), "the worker must attach");
        } catch (final InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted waiting for the worker", interrupted);
        }
    }
}
