// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
    throws InterruptedException, ExecutionException {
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
            final DiagLogger early;
            try (ExecutorService workers = Executors.newFixedThreadPool(4)) {
                final Future<DiagLogger> first = workers.submit(() -> DiagLogger.logger(getClass()));
                final Future<DiagLogger> second = workers.submit(() -> DiagLogger.logger(getClass()));
                early = first.get();
                assertEquals(early.category(), second.get().category(), "class category must be stable");
            }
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
