// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Accounts for pending entries across requests, including threads attached to shared requests.
 */
@PackageAccess(reason = "The manager and its request states share quotas without exposing accounting to clients.")
final class RetentionBudget {
    /**
     * Pending counts attributed to original producer threads, guarded by this object's monitor.
     */
    @SuppressWarnings("PMD.UseConcurrentHashMap") // The map and total change under one lock.
    private final Map<Long, Integer> recordsByThread = new HashMap<>();

    /**
     * Total pending records, guarded by this object's monitor.
     */
    private int records;

    /**
     * Number of live scopes across all requests.
     */
    private final AtomicInteger scopes = new AtomicInteger();

    /**
     * Creates empty accounting for one independent manager.
     */
    @PackageAccess(reason = "Only the runtime manager constructs and shares its retention budget.")
    RetentionBudget() {
    }

    /**
     * Reserves space for one record before the request retains the record or its captured values.
     *
     * @param record candidate record
     * @param configuration applicable limits for this request
     *
     * @return whether the record fits both count limits
     */
    @PackageAccess(
        reason = "Requests must apply their overflow policy when the shared manager cannot reserve capacity."
    )
    @SuppressWarnings("PMD.AvoidSynchronizedAtMethodLevel") // Keep the map and total atomic together.
    synchronized boolean reserve(final DiagRecord record, final DiagLoggingConfiguration configuration) {
        if (records >= configuration.globalLimits().maxRecords()) {
            return false;
        }
        final long producer = record.threadId();
        final int threadCount = recordsByThread.getOrDefault(producer, 0);
        if (threadCount >= configuration.perThreadLimits().maxRecords()) {
            return false;
        }
        recordsByThread.put(producer, threadCount + 1);
        records++;
        return true;
    }

    /**
     * Returns capacity when a retained record is selected or discarded.
     *
     * @param record previously charged record
     */
    @PackageAccess(reason = "Only the buffering state knows when a retained record no longer occupies capacity.")
    @SuppressWarnings("PMD.AvoidSynchronizedAtMethodLevel") // Same monitor as reservations.
    synchronized void release(final DiagRecord record) {
        final long producer = record.threadId();
        final int threadCount = recordsByThread.getOrDefault(producer, 0);
        // Invariant: BlockHistory retains a record only after reserve(...) succeeded and releases each retained
        // record once, when it removes the record from retention. Without that guarantee this method would need to
        // refuse the release so that the per-thread and total counts could not drift below zero.
        assert threadCount > 0 : "retention accounting released an unreserved record";
        if (threadCount - 1 == 0) {
            recordsByThread.remove(producer);
        } else {
            recordsByThread.put(producer, threadCount - 1);
        }
        records--;
    }

    /**
     * Checks and counts one more active scope.
     *
     * @param bound shared scope limit
     *
     * @return whether a scope was acquired
     */
    @PackageAccess(reason = "The request scope registry releases this claim when the scope retires.")
    boolean openScope(final int bound) {
        int count;
        do {
            count = scopes.get();
            if (count >= bound) {
                return false;
            }
        } while (!scopes.compareAndSet(count, count + 1));
        return true;
    }

    /**
     * Releases counted scopes after close or abnormal request termination.
     *
     * @param released number of retired scopes
     */
    @PackageAccess(reason = "The request scope registry knows exactly which active scopes it has retired.")
    void closeScopes(final int released) {
        scopes.addAndGet(-released);
    }
}
