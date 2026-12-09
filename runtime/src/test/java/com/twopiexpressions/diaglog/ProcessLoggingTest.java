// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

@SuppressWarnings("PMD.AtLeastOneConstructor") // JUnit uses the implicit test constructor.
final class ProcessLoggingTest {
    private record Owner(String application) {
    }

    @Test
    void concurrentFallbackAndExplicitOwnerUseOneManagerAndSealRegistration()
    throws InterruptedException, ExecutionException, TimeoutException {
        final DiagRuntimeProvider runtime = RuntimeRegistration.provider();
        RuntimeRegistration.useTemporarily(runtime);
        RuntimeRegistration.useTemporarily(runtime);
        final List<LogRecord> jdk = new CopyOnWriteArrayList<>();
        final List<DiagRecord> configured = new CopyOnWriteArrayList<>();
        final Logger initialization = Logger.getLogger("diaglog.initialization");
        final Logger application = Logger.getLogger(getClass().getName());
        final AtomicReference<IllegalStateException> auditFailure = new AtomicReference<>();
        final Handler recorder = new Handler() {
            @Override
            public void publish(final LogRecord record) {
                final IllegalStateException refusal = auditFailure.get();
                if (refusal != null && Level.SEVERE.equals(record.getLevel())) throw refusal;
                jdk.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        initialization.addHandler(recorder);
        application.addHandler(recorder);
        try {
            final DiagLogger early = acquireWhileInitializing(runtime);
            assertEquals(
                1,
                jdk.stream().filter(record -> Level.WARNING.equals(record.getLevel())).count(),
                "auto-initialization must emit one warning"
            );

            final Owner owner = new Owner("application");
            final Owner equivalent = new Owner("application");
            final DiagLogManager singleton = DiagLogging.manager(owner);
            try (DiagScope operation = early.openScope("before setup")) {
                assertTrue(operation.sequence() > 0, "the early operation must have a sequence");
                assertSame(
                    singleton,
                    DiagLogging.initialize(owner, DiagLoggingConfiguration.defaults(), configured::add),
                    "explicit setup must retain the manager"
                );
                early.info("old operation");
            }
            early.info("new operation");
            final DiagLogger categorized = DiagLogger.logger(getClass(), "primary");
            assertTrue(categorized.category().endsWith("[primary]"), "instance categories must be preserved");
            assertSame(singleton, DiagLogging.manager(owner), "the owner must recover the same manager");
            assertEquals(
                List.of(
                    "DiagLog applied explicit configuration after automatic initialization", "new operation"
                ),
                configured.stream().map(DiagRecord::message).toList(),
                "the new sink must receive the late warning and only new operations"
            );
            assertTrue(
                jdk.stream().anyMatch(record -> record.getMessage().endsWith(" old operation")),
                "the active operation must continue using its original sink"
            );
            assertEquals(owner, equivalent, "control test requires equal values on distinct owner objects");
            assertThrows(
                DiagManagerAccessException.class,
                () -> DiagLogging.manager(equivalent),
                "value equality must not grant control"
            );
            assertThrows(
                DiagManagerAccessException.class,

                () ->
                DiagLogging.initialize(equivalent, DiagLoggingConfiguration.defaults(), configured::add),

                "a different owner cannot configure the manager"
            );
            assertEquals(
                2,
                jdk.stream().filter(record -> Level.SEVERE.equals(record.getLevel())).count(),
                "both denied attempts must leave evidence"
            );
            final IllegalStateException sinkFailure = new IllegalStateException("audit handler unavailable");
            auditFailure.set(sinkFailure);
            final DiagManagerAccessException denied = assertThrows(
                DiagManagerAccessException.class,
                () -> DiagLogging.manager(equivalent),
                "a failing audit handler cannot grant or replace the refusal"
            );
            assertEquals(List.of(sinkFailure), List.of(denied.getSuppressed()), "the handler failure remains visible");
            auditFailure.set(null);
            assertRefusedWithDisabledAudit(initialization, equivalent, jdk);
            assertThrows(
                IllegalArgumentException.class,
                () -> DiagLogger.logger(getClass(), " "),
                "a blank instance label cannot create a logger coordinate"
            );
            assertThrows(
                DiagAlreadyInitializedException.class,

                () ->
                DiagLogging.initialize(owner, DiagLoggingConfiguration.defaults()),

                "the original owner cannot initialize twice"
            );
            assertThrows(
                DiagAlreadyInitializedException.class,
                () -> RuntimeRegistration.useTemporarily(runtime),
                "a sealed runtime rejects temporary use"
            );
            assertThrows(
                DiagAlreadyInitializedException.class,
                () -> RuntimeRegistration.use(runtime),
                "a sealed runtime rejects permanent use"
            );
        } finally {
            application.removeHandler(recorder);
            initialization.removeHandler(recorder);
        }
    }

    /**
     * Makes the second logger caller wait for the first to publish the process manager.
     * @param runtime runtime that supplies the actual application-wide manager
     *
     * @return first caller's logger
     *
     * @throws InterruptedException if the test thread is interrupted
     * @throws ExecutionException if a caller fails
     * @throws TimeoutException if a caller cannot finish
     */
    private DiagLogger acquireWhileInitializing(final DiagRuntimeProvider runtime)
    throws InterruptedException, ExecutionException, TimeoutException {
        final PausedStartup startup = new PausedStartup(runtime, new CountDownLatch(1), new CountDownLatch(1));
        final FutureTask<DiagLogger> first = new FutureTask<>(() -> DiagLogger.logger(getClass()));
        final FutureTask<DiagLogger> second = new FutureTask<>(() -> DiagLogger.logger(getClass()));
        RuntimeRegistration.useTemporarily(startup);
        try {
            final Thread initializer = Thread.ofPlatform().daemon().start(first);
            try {
                assertTrue(startup.entered().await(10, TimeUnit.SECONDS), "the first caller must enter initialization");
                final Thread waiter = Thread.ofPlatform().daemon().start(second);
                ThreadContention.await(initializer, waiter);
            } finally {
                startup.release().countDown();
            }
            final DiagLogger early = first.get(10, TimeUnit.SECONDS);
            assertEquals(
                early.category(), second.get(10, TimeUnit.SECONDS).category(), "class category must be stable"
            );
            return early;
        } finally {
            RuntimeRegistration.useTemporarily(runtime);
        }
    }

    /**
     * Delegates to the real runtime after pausing its first process-manager lookup inside the initialization lock.
     * @param runtime original registered runtime
     * @param entered signal that initialization holds the lock
     * @param release signal to finish initialization
     */
    private record PausedStartup(DiagRuntimeProvider runtime, CountDownLatch entered, CountDownLatch release)
    implements DiagRuntimeProvider {
        @Override
        public DiagLogManager process() {
            entered.countDown();
            try {
                assertTrue(release.await(15, TimeUnit.SECONDS), "the initializer must be released");
            } catch (final InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError("interrupted while initializing", interrupted);
            }
            return runtime.process();
        }

        @Override
        public DiagSink defaultSink() {
            return runtime.defaultSink();
        }

        @Override
        public void configure(final DiagLoggingConfiguration configuration, final DiagSink sink) {
            runtime.configure(configuration, sink);
        }

        @Override
        public void emitStartupWarning(final String message, final DiagSink sink) {
            runtime.emitStartupWarning(message, sink);
        }

        @Override
        public DiagLogManager create(
            final DiagLoggingConfiguration configuration, final DiagSink sink, final Clock clock
        ) {
            return runtime.create(configuration, sink, clock);
        }

        @Override
        public void forward(final DiagRecord record, final Runnable emission) {
            runtime.forward(record, emission);
        }
    }

    /**
     * Checks access control independently of the provider's audit threshold.
     *
     * @param initialization JUL category used for process setup and refusal reports
     * @param equivalent equal-valued object without the manager's ownership identity
     * @param records output observed by the installed JUL handler
     */
    private static void assertRefusedWithDisabledAudit(
        final Logger initialization, final Owner equivalent, final List<LogRecord> records
    ) {
        final Level previousAuditLevel = initialization.getLevel();
        final int auditCount = records.size();
        try {
            initialization.setLevel(Level.OFF);
            assertThrows(
                DiagManagerAccessException.class,
                () -> DiagLogging.manager(equivalent),
                "disabling JUL audit output cannot authorize the caller"
            );
            assertEquals(auditCount, records.size(), "JUL should suppress output at its disabled audit level");
        } finally {
            initialization.setLevel(previousAuditLevel);
        }
    }
}
