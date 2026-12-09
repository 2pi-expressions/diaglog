// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Tracks elapsed time for live scopes within one history. The history monitor serializes all transitions.
 */
@PackageAccess(reason = "BlockHistory owns the monitor used for all scope timing transitions.")
@SuppressWarnings("PMD.UseConcurrentHashMap") // The enclosing history monitor protects every timer transition.
final class ScopeTimers {
    /**
     * Grouped cumulative target.
     */
    private final DiagScopeProfiler profiler;

    /**
     * CPU source, present only when requested and supported by the virtual machine.
     */
    private final @Nullable ThreadMXBean cpuClock;

    /**
     * Active timers by opening coordinate.
     */
    private final Map<Long, Timer> live = new HashMap<>();

    /**
     * Initializes the optional timing state for one outermost block.
     *
     * @param profiler cumulative target shared by the log manager
     */
    @PackageAccess(reason = "BlockHistory instantiates timers only when profiling is configured.")
    ScopeTimers(final DiagScopeProfiler profiler) {
        this.profiler = profiler;
        cpuClock = profiler.measuresThreadCpu() ? supportedCpuClock() : null;
    }

    /**
     * Obtains CPU measurement without changing global JVM settings.
     *
     * @return clock when the VM supports measuring its current platform thread
     */
    private static @Nullable ThreadMXBean supportedCpuClock() {
        final ThreadMXBean clock = ManagementFactory.getThreadMXBean();
        return clock.isCurrentThreadCpuTimeSupported() ? clock : null;
    }

    /**
     * Starts an admitted scope and updates the parent's direct-child interval.
     *
     * @param sequence newly opened coordinate
     * @param outer immediate parent coordinate
     */
    @PackageAccess(reason = "BlockHistory starts a timer after admitting the opening and its parent.")
    void open(final long sequence, final long outer) {
        final long now = System.nanoTime();
        final @Nullable Timer parent = live.get(outer);
        if (parent != null) {
            parent.beginChild(now);
        }
        final @Nullable StackTraceElement site = profiler.capturesOpeningSite() ? DiagCallSites.capture() : null;
        live.put(sequence, new Timer(parent, site, Thread.currentThread().getId(), now, threadCpu()));
    }

    /**
     * Finishes an admitted scope and accounts for its parent interval.
     *
     * @param sequence closing coordinate
     *
     * @return result deferred until the manager has restored its enclosing binding, or null after cleanup
     */
    @PackageAccess(reason = "BlockHistory closes timers at the same retirement boundary as scope lifetimes.")
    @Nullable Measurement close(final long sequence) {
        final @Nullable Timer timer = live.remove(sequence);
        if (timer == null) {
            return null;
        }
        final long now = System.nanoTime();
        final long elapsed = now - timer.start;
        final long endCpu = threadCpu();
        final long cpu = timer.startCpu < 0 || endCpu < timer.startCpu ? -1 : endCpu - timer.startCpu;
        final @Nullable Timer parent = timer.parent;
        if (parent != null) {
            parent.finishChild(now);
            if (parent.thread == timer.thread) {
                parent.addChildCpu(cpu);
            }
        }
        final long selfCpu = cpu < 0 || timer.childCpuUnknown ? -1 : Math.max(0, cpu - timer.childrenCpu);
        return new Measurement(profiler, timer.site, elapsed, Math.max(0, elapsed - timer.childrenTime), cpu, selfCpu);
    }

    /**
     * Reads the current platform-thread CPU time if available.
     *
     * @return elapsed CPU nanoseconds, or negative if unavailable
     */
    private long threadCpu() {
        return cpuClock == null ? -1 : cpuClock.getCurrentThreadCpuTime();
    }

    /**
     * Finished scope with no reference to the producer thread or captured context.
     *
     * @param profiler cumulative target
     * @param site optional group key component
     * @param wall inclusive elapsed time
     * @param selfWall exclusive elapsed time
     * @param cpu inclusive opening-thread CPU time
     * @param selfCpu exclusive opening-thread CPU time
     */
    @PackageAccess(reason = "The manager publishes completed samples after leaving the history monitor.")
    record Measurement(
        DiagScopeProfiler profiler, @Nullable StackTraceElement site, long wall, long selfWall, long cpu, long selfCpu
    ) {
        /**
         * Copies the measured durations without the profiler or the opening stack frame.
         *
         * @return completed scope durations for a structured recording
         */
        @PackageAccess(reason = "BlockHistory publishes the measured durations with an optional close record.")
        DiagRecord.ScopeTiming durations() {
            return new DiagRecord.ScopeTiming(wall, selfWall, cpu, selfCpu);
        }

        /**
         * Records the final name without running application code under the history lock.
         *
         * @param name deferred safe name
         */
        @PackageAccess(reason = "The closing manager resolves the scope's name on the producer thread.")
        void publish(final Supplier<String> name) {
            profiler.record(name.get(), site, wall, selfWall, cpu, selfCpu);
        }
    }

    /**
     * Elapsed and child-union state for one admitted scope.
     */
    private static final class Timer {
        /**
         * Immediate enclosing timer, absent at the root.
         */
        private final @Nullable Timer parent;

        /**
         * Optional producer frame for grouping.
         */
        private final @Nullable StackTraceElement site;

        /**
         * Opening thread identity.
         */
        private final long thread;

        /**
         * Opening monotonic time.
         */
        private final long start;

        /**
         * Opening CPU time, or negative when unavailable.
         */
        private final long startCpu;

        /**
         * Count of currently overlapping direct children.
         */
        private int activeChildren;

        /**
         * Beginning of the current period of child activity.
         */
        private long childrenSince;

        /**
         * Union duration of completed direct-child intervals.
         */
        private long childrenTime;

        /**
         * CPU time in completed direct children on this thread.
         */
        private long childrenCpu;

        /**
         * Whether a direct child on this thread had unavailable CPU time.
         */
        private boolean childCpuUnknown;

        /**
         * Starts the elapsed interval.
         *
         * @param parent enclosing timer
         * @param site optional opening frame
         * @param thread opening thread
         * @param start monotonic start time
         * @param startCpu opening CPU reading
         */
        private Timer(
            @Nullable final Timer parent,
            @Nullable final StackTraceElement site,
            final long thread,
            final long start,
            final long startCpu
        ) {
            this.parent = parent;
            this.site = site;
            this.thread = thread;
            this.start = start;
            this.startCpu = startCpu;
        }

        /**
         * Extends the union of intervals during which this scope has a child.
         *
         * @param now child opening time
         */
        private void beginChild(final long now) {
            if (activeChildren == 0) {
                childrenSince = now;
            }
            activeChildren++;
        }

        /**
         * Completes an interval when the last overlapping child closes.
         *
         * @param now child closing time
         */
        private void finishChild(final long now) {
            activeChildren--;
            if (activeChildren == 0) {
                childrenTime += now - childrenSince;
            }
        }

        /**
         * Accounts for one direct child that ran on this timer's opening thread.
         *
         * @param elapsed available CPU duration or negative
         */
        private void addChildCpu(final long elapsed) {
            if (elapsed < 0) {
                childCpuUnknown = true;
            } else {
                childrenCpu += elapsed;
            }
        }
    }
}
