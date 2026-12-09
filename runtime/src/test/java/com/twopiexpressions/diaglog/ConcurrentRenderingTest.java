// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Verifies that concurrent first readers share one deferred result.
 */
final class ConcurrentRenderingTest {
    /**
     * Creates the fixture for JUnit.
     */
    ConcurrentRenderingTest() {
    }

    /**
     * Rendering one record twice must invoke its source once.
     * @throws InterruptedException if the test thread is interrupted
     * @throws ExecutionException if a reader fails
     * @throws TimeoutException if a reader cannot finish
     */
    @Test
    void recordMemoizesAcrossContendingReaders()
    throws InterruptedException, ExecutionException, TimeoutException {
        verifyMemoization(ConcurrentRenderingTest::recordMessage);
    }

    /**
     * The opening and closing records can request their common scope name concurrently.
     * @throws InterruptedException if the test thread is interrupted
     * @throws ExecutionException if a reader fails
     * @throws TimeoutException if a reader cannot finish
     */
    @Test
    void scopeNameMemoizesAcrossContendingReaders()
    throws InterruptedException, ExecutionException, TimeoutException {
        verifyMemoization(DiagCallbackText::scopeName);
    }

    /**
     * Records and destinations can read one deferred context value concurrently.
     * @throws InterruptedException if the test thread is interrupted
     * @throws ExecutionException if a reader fails
     * @throws TimeoutException if a reader cannot finish
     */
    @Test
    void deferredContextValueMemoizesAcrossContendingReaders()
    throws InterruptedException, ExecutionException, TimeoutException {
        verifyMemoization(supplier -> DiagContext.ofLazy("deferred", supplier).values().get("deferred")::toLogString);
    }

    /**
     * Obtains a runtime record whose body the destination has not read.
     * @param supplier deferred message source
     *
     * @return record message accessor
     */
    private static Supplier<String> recordMessage(final Supplier<String> supplier) {
        final List<DiagRecord> records = new ArrayList<>();

        DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add)
        .logger(ConcurrentRenderingTest.class).infoLazy(supplier);

        return records.getFirst()::message;
    }

    /**
     * Waits for the second reader to contend on the first reader's monitor before completing the source.
     * @param memoize prepares the deferred accessor under test
     *
     * @throws InterruptedException if the test thread is interrupted
     * @throws ExecutionException if a reader fails
     * @throws TimeoutException if a reader cannot finish
     */
    private static void verifyMemoization(final Function<Supplier<String>, Supplier<String>> memoize)
    throws InterruptedException, ExecutionException, TimeoutException {
        final String result = "rendered once";
        final AtomicInteger evaluations = new AtomicInteger();
        final CountDownLatch evaluating = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final Supplier<String> render = memoize.apply(() -> {
            evaluations.incrementAndGet();
            evaluating.countDown();
            try {
                assertTrue(release.await(10, TimeUnit.SECONDS), "the first reader must be released");
            } catch (final InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError("interrupted while rendering", interrupted);
            }
            return result;
        });
        final FutureTask<String> first = new FutureTask<>(render::get);
        final FutureTask<String> second = new FutureTask<>(render::get);
        final Thread firstReader = Thread.ofPlatform().daemon().start(first);
        try {
            assertTrue(evaluating.await(10, TimeUnit.SECONDS), "the first reader must enter the callback");
            final Thread secondReader = Thread.ofPlatform().daemon().start(second);
            awaitContention(firstReader, secondReader);
        } finally {
            release.countDown();
        }
        assertEquals(result, first.get(10, TimeUnit.SECONDS), "the first reader must publish the computed result");
        assertEquals(result, second.get(10, TimeUnit.SECONDS), "the waiting reader must observe the published result");
        assertEquals(1, evaluations.get(), "a contending reader must never evaluate the source twice");
    }

    /**
     * Observes the real monitor handoff without relying on a fixed sleep.
     * @param owner reader currently evaluating the source
     * @param waiter reader entering the same accessor
     *
     * @throws InterruptedException when the test thread is interrupted
     */
    private static void awaitContention(final Thread owner, final Thread waiter) throws InterruptedException {
        final long started = System.nanoTime();
        final long deadline = TimeUnit.SECONDS.toNanos(5);
        do {
            final ThreadInfo info = ManagementFactory.getThreadMXBean().getThreadInfo(waiter.threadId());
            if (info != null && info.getLockOwnerId() == owner.threadId()) return;
            Thread.sleep(Duration.ofMillis(1));
        } while (System.nanoTime() - started < deadline);
        throw new AssertionError("the second reader never contended on the source monitor");
    }
}
