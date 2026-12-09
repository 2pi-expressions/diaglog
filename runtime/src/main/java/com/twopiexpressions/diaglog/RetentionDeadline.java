// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Schedules expiration only for requests configured with a timed retention limit.
 */
@PackageAccess(reason = "Requests schedule their own retention deadlines without exposing a timer service in the API.")
final class RetentionDeadline {
    /**
     * Runs pending deadlines and removes canceled entries so completed operations are not retained.
     */
    private static final ScheduledThreadPoolExecutor TIMER = new ScheduledThreadPoolExecutor(
        1,
        task -> {
            final Thread worker = new Thread(task, "diaglog-retention");
            worker.setDaemon(true);
            return worker;
        }
    );

    static {
        TIMER.setRemoveOnCancelPolicy(true);
    }

    /**
     * Keeps deadline scheduling process-wide.
     */
    private RetentionDeadline() {
    }

    /**
     * Runs a request's expiration after elapsed real time, independent of the log timestamp clock.
     *
     * @param nanos relative time to wait
     * @param expiration action for a still-current deadline
     *
     * @return cancellation handle
     */
    @PackageAccess(reason = "Request state alone owns and cancels its current pending deadline.")
    static ScheduledFuture<?> schedule(final long nanos, final Runnable expiration) {
        return TIMER.schedule(expiration, nanos, TimeUnit.NANOSECONDS);
    }
}
