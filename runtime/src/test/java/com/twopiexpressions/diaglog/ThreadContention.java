// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Observes contention between real platform threads in concurrency tests.
 */
@PackageAccess(reason = "Runtime tests use this fixture to observe lock and monitor handoffs.")
final class ThreadContention {
    private ThreadContention() {
    }

    /**
     * Waits until the second thread contends on a lock or monitor held by the first thread.
     * @param owner thread holding the lock or monitor
     * @param waiter thread expected to contend
     *
     * @throws InterruptedException if the observing thread is interrupted
     */
    @PackageAccess(reason = "Both startup and rendering tests verify the same contention condition.")
    static void await(final Thread owner, final Thread waiter) throws InterruptedException {
        final long started = System.nanoTime();
        final long maximumWait = TimeUnit.SECONDS.toNanos(5);
        do {
            final ThreadInfo info = ManagementFactory.getThreadMXBean().getThreadInfo(waiter.threadId());
            if (info != null && info.getLockOwnerId() == owner.threadId()) return;
            Thread.sleep(Duration.ofMillis(1));
        } while (System.nanoTime() - started < maximumWait);
        throw new AssertionError("the second thread never contended on the first thread's lock");
    }
}
