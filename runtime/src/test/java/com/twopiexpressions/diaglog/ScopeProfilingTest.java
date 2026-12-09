// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * Verifies timing statistics and the recording policy needed for later profiling.
 */
final class ScopeProfilingTest {
    /**
     * Creates the JUnit fixture.
     */
    ScopeProfilingTest() {
    }

    /**
     * Runtime samples survive retention and consistently account for nested wall time.
     */
    @Test
    void countsSilentScopesAndMeasuresTheirOwnTime() {
        final List<DiagRecord> seen = new ArrayList<>();
        final DiagScopeProfiler profiler = DiagScopeProfiler.create(2, /* threadCpu= */ true, /* openingSite= */ true);
        final DiagLoggingConfiguration configuration = DiagLoggingConfiguration.builder().profiler(profiler).build();
        final DiagLogger log = DiagLogManager.create(configuration, seen::add).logger(getClass());
        final List<DiagScopeProfiler.Statistics> partial;
        try (DiagScope outer = log.openScope("outer")) {
            try (DiagScope nested = log.openScope(() -> "inner")) {
                assertFalse(nested.isActivated(), "the inner invocation stays silent");
            }
            partial = profiler.snapshot();
            assertFalse(outer.isActivated(), "timing alone does not activate the outer scope");
        }
        try (DiagScope other = log.openScope("third")) {
            assertFalse(other.isActivated(), "the overflow group also accepts silent invocations");
        }
        final List<DiagScopeProfiler.Statistics> rows = profiler.snapshot();
        final DiagScopeProfiler.Statistics inner = rows.getFirst();
        final DiagScopeProfiler.Statistics outer = rows.get(1);
        assertEquals(List.of(inner), partial, "a prior snapshot stays immutable");
        assertEquals("inner", inner.name(), "deferred names identify their scope");
        assertNotNull(inner.openingSite(), "opening-site grouping keeps a producer frame");
        assertEquals(1L, outer.calls(), "one outer scope completed");
        assertEquals(inner.wallNanos(), outer.wallNanos() - outer.selfWallNanos(), "nested wall time is counted once");
        assertEquals(outer.cpuSamples(), outer.selfCpuSamples(), "a single sampled child preserves CPU availability");
        assertTrue(rows.getLast().overflow(), "the cap folds further names into an overflow row");
        assertTrue(seen.isEmpty(), "silent profiling leaves ordinary retention untouched");
    }

    /**
     * Concurrent completions accumulate in one group while prior snapshots remain stable.
     *
     * @throws InterruptedException if the test thread is interrupted
     * @throws ExecutionException if a profiler worker fails
     * @throws TimeoutException if a worker cannot finish
     */
    @Test
    void cumulativeSnapshotsPreserveConcurrentUpdates()
    throws InterruptedException, ExecutionException, TimeoutException {
        final DiagScopeProfiler profiler = DiagScopeProfiler.create(
            1, /* threadCpu= */ false, /* openingSite= */ false
        );
        final DiagLogger log = DiagLogManager.create(
            DiagLoggingConfiguration.builder().profiler(profiler).build(),
            ignored -> { /* No output is needed for cumulative sampling. */ }
        ).logger(getClass());
        final int workerCount = 4;
        final int callsPerWorker = 12;
        final CountDownLatch start = new CountDownLatch(1);
        final List<DiagScopeProfiler.Statistics> before = profiler.snapshot();
        try (ExecutorService workers = Executors.newFixedThreadPool(workerCount)) {
            final List<Future<?>> results = new ArrayList<>();
            for (int worker = 0; worker < workerCount; worker++) {
                results.add(workers.submit(() -> {
                    start.await();
                    for (int call = 0; call < callsPerWorker; call++) {
                        try (DiagScope scope = log.openScope("concurrent")) {
                            assertFalse(scope.isActivated(), "profiling does not change activation");
                        }
                    }
                    return null;
                }));
            }
            start.countDown();
            for (final Future<?> result : results) {
                result.get(5, TimeUnit.SECONDS);
            }
        }
        final DiagScopeProfiler.Statistics measured = profiler.snapshot().getFirst();
        assertTrue(before.isEmpty(), "snapshot does not track subsequent changes");
        assertEquals((long) workerCount * callsPerWorker, measured.calls(), "every completed call contributes once");
        assertEquals(0L, measured.cpuSamples(), "disabled CPU clock produces no samples");
        assertEquals(measured.wallNanos(), measured.selfWallNanos(), "each invocation has no children");
    }

    /**
     * Branch activation retains enclosing messages, while a successful sibling is released before a later flush.
     */
    @Test
    void activatesTheTriggeringBranchAndReleasesSuccessfulSiblings() {
        final List<DiagRecord> seen = new ArrayList<>();
        final DiagLoggingConfiguration configuration = (
            DiagLoggingConfiguration.builder()
            .activateCurrentBranch(true)
            .discardSuccessfulNestedHistory(true)
            .build()
        );
        final DiagLogger log = DiagLogManager.create(configuration, seen::add).logger(getClass());
        try (DiagScope outer = log.openScope("outer")) {
            log.debug("outer history");
            try (DiagScope sibling = log.openScope("sibling")) {
                assertFalse(sibling.isActivated(), "the sibling starts pending");
                log.debug("irrelevant sibling detail");
            }
            try (DiagScope trigger = log.openScope("trigger")) {
                log.debug("trigger history");
                log.error("trigger error");
                assertTrue(trigger.isActivated(), "the error activates its scope");
                assertFalse(outer.isActivated(), "the ancestor remains pending");
            }
            outer.activate();
        }
        assertEquals(
            List.of("outer history", "trigger history", "trigger error"),
            seen.stream().filter(record -> record.kind() == DiagRecordKind.MESSAGE).map(DiagRecord::message).toList(),
            "only the triggering scope and its ancestor had retained diagnostic messages"
        );
    }

    /**
     * Keeps the actual end independently of a failure reported during the lifetime.
     */
    @Test
    void recordsActualBoundariesForFailedAndSilentScopes() {
        final List<DiagRecord> seen = new ArrayList<>();
        final DiagLoggingConfiguration configuration = (
            DiagLoggingConfiguration.builder()
            .recordScopeBoundaries(true)
            .build()
        );
        final DiagLogger log = DiagLogManager.create(configuration, seen::add).logger(getClass());
        try (DiagScope silent = log.openScope("silent")) {
            assertFalse(silent.isActivated(), "recording boundaries does not activate a silent scope");
        }
        try (DiagScope failed = log.openScope("failed")) {
            failed.failure(new IllegalArgumentException("fault"));
        }
        assertEquals(
            List.of(
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.SCOPE_CLOSED,
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.SCOPE_FAILED,
                DiagRecordKind.SCOPE_CLOSED
            ),
            seen.stream().map(DiagRecord::kind).filter(kind -> kind != DiagRecordKind.AUTOMATIC_ACTIVATION).toList(),
            "each opening pairs with an actual close"
        );
    }

    /**
     * Explicit levels publish the requested pair and enough ancestor structure for inspection without activation.
     */
    @Test
    void leveledBoundariesDoNotActivateOrReleaseOrdinaryHistory() {
        final List<DiagRecord> seen = new ArrayList<>();
        final DiagLogManager manager = DiagLogManager.create(DiagLoggingConfiguration.builder().build(), seen::add);
        final DiagLogger log = manager.logger(getClass());
        final AtomicInteger builds = new AtomicInteger();
        try (DiagScope outer = manager.openScope("outer", DiagContext.of("batch", 7))) {
            try (DiagScope child = outer.openFatalScope("child", DiagContextChange.adding(DiagContext.of("item", 2)))) {
                log.debugLazy(builds::incrementAndGet);
                assertFalse(child.isActivated(), "the explicit fatal opening does not activate");
            }
            assertFalse(outer.isActivated(), "the explicit fatal close does not activate either");
        }
        assertEquals(0, builds.get(), "the quiet body never builds its buffered message");
        assertEquals(
            List.of(DiagLevel.TRACE, DiagLevel.FATAL, DiagLevel.FATAL, DiagLevel.TRACE),
            seen.stream().map(DiagRecord::level).toList(),
            "the pair uses its explicit level and the enclosing boundaries retain theirs"
        );
        assertEquals(seen.get(1).scopeSequence(), seen.get(2).scopeSequence(), "the close refers to the same child");
    }

    /**
     * Explicit failure evidence and actual closure describe different instants of a profiled scope.
     */
    @Test
    void leveledCloseSurvivesAReportedFailure() {
        final List<DiagRecord> seen = new ArrayList<>();
        final DiagScopeProfiler profiler = DiagScopeProfiler.create(
            1, /* threadCpu= */ false, /* openingSite= */ false
        );
        final DiagLoggingConfiguration policy = DiagLoggingConfiguration.builder().profiler(profiler).build();
        final DiagLogger log = DiagLogManager.create(policy, seen::add).logger(getClass());
        try (DiagScope scope = log.openScope(DiagLevel.DEBUG, () -> "prepare")) {
            scope.failure(new IllegalArgumentException("bad request"));
        }
        final DiagRecord end = seen.getLast();
        assertEquals(DiagRecordKind.SCOPE_CLOSED, end.kind(), "failure is followed by the actual end");
        assertEquals(DiagLevel.DEBUG, end.level(), "the end carries the explicit boundary level");
        assertNotNull(end.scopeTiming(), "the actual end includes configured runtime timings");
    }

    /**
     * Functional wrappers run once, propagate results and errors, and close the same scope in both cases.
     */
    @Test
    void loggedCallbacksReturnResultsAndCloseWhenTheyThrow() {
        final List<DiagRecord> seen = new ArrayList<>();
        final DiagLogger log = (
            DiagLogManager.create(DiagLoggingConfiguration.builder().build(), seen::add).logger(getClass())
        );
        final AtomicInteger calls = new AtomicInteger();
        assertEquals(
            5,
            log.loggedDebug("count").applyIntAsInt(4, value -> value + calls.incrementAndGet()),
            "the specialized operator receives its argument and returns its primitive result"
        );
        final IllegalArgumentException failure = new IllegalArgumentException("bad input");
        assertSame(
            failure,
            assertThrows(
                IllegalArgumentException.class,
                () -> log.loggedInfo(
                    "check",
                    () -> {
                        throw failure;
                    }
                )
            ),
            "the callback's exception propagates unchanged"
        );
        assertEquals(1, calls.get(), "the callback executes once");
        assertEquals(
            List.of(
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.SCOPE_CLOSED,
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.SCOPE_CLOSED
            ),
            seen.stream().map(DiagRecord::kind).toList(),
            "both callbacks close their scopes"
        );
    }
}
