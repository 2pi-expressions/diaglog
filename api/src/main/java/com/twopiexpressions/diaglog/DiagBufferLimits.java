// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.time.Duration;
import java.util.Objects;

/**
 * Bounds retained entries and live scopes for a producer thread or an entire manager.
 */
public final class DiagBufferLimits {
    /**
     * Longest deadline representable by the elapsed timer.
     */
    private static final Duration MAX_AGE = Duration.ofNanos(Long.MAX_VALUE);

    /**
     * Maximum ordinary plus structural records waiting for delivery.
     */
    private final int recordCapacity;

    /**
     * Maximum time a batch may wait for selection, or zero to disable timed expiration.
     */
    private final Duration retentionAge;

    /**
     * Maximum concurrent scopes in the selected domain.
     */
    private final int scopeCapacity;

    /**
     * Stores validated limit coordinates.
     *
     * @param maxRecords combined retained-record capacity
     * @param maxAge batch retention deadline
     * @param maxScopes active scope capacity
     */
    private DiagBufferLimits(final int maxRecords, final Duration maxAge, final int maxScopes) {
        recordCapacity = maxRecords;
        retentionAge = maxAge;
        scopeCapacity = maxScopes;
    }

    /**
     * Defines positive count and scope limits and an optional retention deadline.
     *
     * @param maxRecords
     *     ordinary and structural record count
     *
     * @param maxAge
     *     positive retention allowance or zero to disable it
     *
     * @param maxScopes
     *     simultaneous scope count
     *
     * @return
     *     immutable limit set
     *
     * @throws IllegalArgumentException
     *     if a count is nonpositive or the duration is negative or exceeds nanosecond range
     */
    @SuppressWarnings("PMD.ShortMethodName") // Common Java value factory spelling.
    public static DiagBufferLimits of(final int maxRecords, final Duration maxAge, final int maxScopes) {
        final Duration required = Objects.requireNonNull(maxAge, "maxAge");
        if (maxRecords <= 0 || maxScopes <= 0 || required.isNegative()) {
            throw new IllegalArgumentException(
                "record and scope bounds must be positive and retention age nonnegative"
            );
        }
        if (required.compareTo(MAX_AGE) > 0) {
            throw new IllegalArgumentException("retention age exceeds the supported nanosecond range");
        }
        return new DiagBufferLimits(maxRecords, required, maxScopes);
    }

    /**
     * Reports the combined count of retained ordinary and structural records allowed.
     *
     * @return positive count
     */
    public int maxRecords() {
        return recordCapacity;
    }

    /**
     * Reports the retention deadline for a pending batch.
     *
     * @return allowed elapsed time, or zero when disabled
     */
    public Duration maxAge() {
        return retentionAge;
    }

    /**
     * Reports the simultaneous scope limit in the selected domain.
     *
     * @return positive scope count
     */
    public int maxScopes() {
        return scopeCapacity;
    }
}
