// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Bounded, opt-in cumulative statistics for completed diagnostic scopes.
 *
 * <p>One instance owns its counters and their snapshot lock. It can be shared by log managers.
 * The group cap keeps dynamically generated scope names from growing the profiler indefinitely.</p>
 */
@SuppressWarnings("PMD.UseConcurrentHashMap") // The same lock protects the ordered index and all counters.
public final class DiagScopeProfiler {
    /**
     * Maximum number of separately tracked name and site pairs.
     */
    private final int maximumGroups;

    /**
     * Whether to sample opening-thread CPU time when the VM supports it.
     */
    private final boolean threadCpu;

    /**
     * Whether the runtime captures one opening stack frame for grouping.
     */
    private final boolean openingSite;

    /**
     * Guards the full group and counter snapshot independently of external synchronization.
     */
    private final Object lock = new Object();

    /**
     * Grouped statistics in first-seen order. All access uses the private lock.
     */
    private final Map<Group, Totals> groups = new LinkedHashMap<>();

    /**
     * Summary shared by names that did not fit within the group cap.
     */
    private final Totals overflow = new Totals();

    /**
     * Creates an empty accumulator.
     *
     * @param maximumGroups cap on individually named groups
     * @param threadCpu whether to measure current-thread CPU time
     * @param openingSite whether to group by opening site as well as name
     */
    private DiagScopeProfiler(final int maximumGroups, final boolean threadCpu, final boolean openingSite) {
        if (maximumGroups <= 0) {
            throw new IllegalArgumentException("maximumGroups must be positive");
        }
        this.maximumGroups = maximumGroups;
        this.threadCpu = threadCpu;
        this.openingSite = openingSite;
    }

    /**
     * Creates a bounded collector for use with {@link DiagLoggingConfiguration.Builder#profiler}.
     *
     * @param maximumGroups maximum number of separate name and site pairs
     * @param threadCpu whether to sample thread CPU time
     * @param openingSite whether to capture an opening stack frame
     *
     * @return empty collector
     */
    public static DiagScopeProfiler create(
        final int maximumGroups, final boolean threadCpu, final boolean openingSite
    ) {
        return new DiagScopeProfiler(maximumGroups, threadCpu, openingSite);
    }

    /**
     * Reports whether CPU measurement was requested.
     *
     * @return CPU sampling policy
     */
    public boolean measuresThreadCpu() {
        return threadCpu;
    }

    /**
     * Reports whether opening-site grouping was requested.
     *
     * @return opening-site sampling policy
     */
    public boolean capturesOpeningSite() {
        return openingSite;
    }

    /**
     * Records one completed scope. A negative CPU duration denotes an unavailable sample.
     *
     * @param name stable name of the operation
     * @param site optional opening stack frame
     * @param wall inclusive elapsed nanoseconds measured by a monotonic clock
     * @param selfWall elapsed nanoseconds outside the union of direct-child intervals
     * @param cpu inclusive nanoseconds on the opening thread
     * @param selfCpu CPU nanoseconds outside direct children measured on that same thread
     */
    @SuppressWarnings("PMD.AvoidSynchronizedStatement") // Admission and accumulation are one update.
    public void record(
        final String name,
        @Nullable final StackTraceElement site,
        final long wall,
        final long selfWall,
        final long cpu,
        final long selfCpu
    ) {
        final Group group = new Group(Objects.requireNonNull(name, "name"), site);
        synchronized (lock) {
            final @Nullable Totals existing = groups.get(group);
            final Totals totals;
            if (existing != null) {
                totals = existing;
            } else if (groups.size() < maximumGroups) {
                totals = new Totals();
                groups.put(group, totals);
            } else {
                totals = overflow;
            }
            totals.add(wall, selfWall, cpu, selfCpu);
        }
    }

    /**
     * Returns one consistent, immutable cumulative snapshot. Reading never resets counters.
     *
     * @return group totals, plus an overflow row when the group cap has been reached
     */
    @SuppressWarnings("PMD.AvoidSynchronizedStatement") // Every group must come from the same observation.
    public List<Statistics> snapshot() {
        synchronized (lock) {
            final List<Statistics> result = new ArrayList<>(groups.size() + 1);
            groups.forEach((group, totals) -> result.add(totals.row(group.name(), group.site(), /* other= */ false)));
            if (overflow.calls > 0) {
                result.add(overflow.row("(other scope names)", null, /* other= */ true));
            }
            return List.copyOf(result);
        }
    }

    /**
     * One cumulative row. CPU sample counts distinguish unavailable readings from a measured zero.
     *
     * @param name scope name
     * @param openingSite optional producer frame
     * @param overflow whether this row combines names beyond the group cap
     * @param calls completed scopes
     * @param wallNanos sum of inclusive wall time
     * @param selfWallNanos sum of exclusive wall time
     * @param cpuSamples number of inclusive CPU samples
     * @param cpuNanos sum of inclusive opening-thread CPU time
     * @param selfCpuSamples number of exclusive CPU samples
     * @param selfCpuNanos sum of exclusive opening-thread CPU time
     */
    public record Statistics(
        String name,
        @Nullable StackTraceElement openingSite,
        boolean overflow,
        long calls,
        long wallNanos,
        long selfWallNanos,
        long cpuSamples,
        long cpuNanos,
        long selfCpuSamples,
        long selfCpuNanos
    ) {
    }

    /**
     * Identifies one bounded collection bucket.
     *
     * @param name scope name
     * @param site optional opening frame
     */
    private record Group(String name, @Nullable StackTraceElement site) {
    }

    /**
     * Mutable totals accessed only while the collector's lock is held.
     */
    private static final class Totals {
        /**
         * Completed calls.
         */
        private long calls;

        /**
         * Inclusive elapsed total.
         */
        private long wall;

        /**
         * Exclusive elapsed total.
         */
        private long selfWall;

        /**
         * Inclusive CPU sample count.
         */
        private long cpuSamples;

        /**
         * Inclusive CPU total.
         */
        private long cpu;

        /**
         * Exclusive CPU sample count.
         */
        private long selfCpuSamples;

        /**
         * Exclusive CPU total.
         */
        private long selfCpu;

        /**
         * Creates empty counters.
         */
        private Totals() {
        }

        /**
         * Adds the observed portions of one completed scope.
         *
         * @param elapsed inclusive elapsed time
         * @param selfElapsed exclusive elapsed time
         * @param thread inclusive CPU sample or negative
         * @param selfThread exclusive CPU sample or negative
         */
        private void add(final long elapsed, final long selfElapsed, final long thread, final long selfThread) {
            calls++;
            wall += elapsed;
            selfWall += selfElapsed;
            if (thread >= 0) {
                cpuSamples++;
                cpu += thread;
            }
            if (selfThread >= 0) {
                selfCpuSamples++;
                selfCpu += selfThread;
            }
        }

        /**
         * Copies all counters from this bucket while holding the collector lock.
         *
         * @param name display name
         * @param site optional frame
         * @param other whether the group cap overflowed
         *
         * @return immutable row
         */
        private Statistics row(final String name, @Nullable final StackTraceElement site, final boolean other) {
            return new Statistics(name, site, other, calls, wall, selfWall, cpuSamples, cpu, selfCpuSamples, selfCpu);
        }
    }
}
