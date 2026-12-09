// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.DiagScope;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * Reconstructs scope wall time from original opening and closing records.
 */
@SuppressWarnings("PMD.UseConcurrentHashMap") // Every index and aggregate is local to one caller.
public final class DiagScopeProfile {
    /**
     * Keeps the profile calculation stateless.
     */
    private DiagScopeProfile() {
    }

    /**
     * Reads observed counts and timings grouped by scope name. Exclusive wall time assumes all direct children
     * appear in the recording. Known incomplete or inconsistent child intervals invalidate that sample.
     *
     * @param events events in original occurrence order
     *
     * @return tab-separated summary with durations in nanoseconds and independent sample counts
     */
    public static String summarize(final List<DiagEvent> events) {
        final Map<String, Totals> groups = aggregate(events);
        final StringBuilder output = new StringBuilder(
            "scope\tobserved_calls\tinclusive_samples\tinclusive_wall_ns\texclusive_samples\texclusive_wall_ns"
            + "\tinclusive_cpu_samples\tinclusive_cpu_ns\texclusive_cpu_samples\texclusive_cpu_ns\n"
        );
        groups.forEach((name, totals) -> totals.append(escape(name), output));
        return output.toString();
    }

    /**
     * Formats observed scope counts and timings for a terminal or the viewer.
     *
     * @param events events in original occurrence order
     *
     * @return compact aligned wall and available CPU totals
     */
    public static String table(final List<DiagEvent> events) {
        final Map<String, Totals> groups = aggregate(events);
        final boolean includeCpu = groups.values().stream().anyMatch(Totals::hasCpu);
        final ScopeProfileTable output = new ScopeProfileTable(includeCpu);
        groups.forEach((name, totals) -> totals.appendTable(escape(name), output));
        return output.toString();
    }

    /**
     * Computes shared counts and durations before selecting a presentation.
     *
     * @param events events in original occurrence order
     *
     * @return totals sorted by scope name
     */
    private static Map<String, Totals> aggregate(final List<DiagEvent> events) {
        final Map<String, Totals> groups = new TreeMap<>();
        collectIntervals(events).values().forEach(scope -> totalsFor(groups, scope.opening).add(scope));
        return groups;
    }

    /**
     * Collects actual closes and links observed direct children to their parents.
     *
     * @param events ordered source events
     *
     * @return observed lifetimes by runtime and scope coordinate
     */
    private static Map<ScopeKey, Interval> collectIntervals(final List<DiagEvent> events) {
        final Map<ScopeKey, Interval> scopes = new LinkedHashMap<>();
        events.forEach(event -> track(scopes, event));
        scopes.values().forEach(scope -> linkParent(scopes, scope));
        return scopes;
    }

    /**
     * Records one opening or associates the first actual close with its invocation.
     *
     * @param scopes observations by runtime-local opening coordinate
     * @param event next source event
     */
    private static void track(final Map<ScopeKey, Interval> scopes, final DiagEvent event) {
        if (!event.getBasis().hasScopeData() || event.getScopeSequence() == 0) {
            return;
        }
        final ScopeKey key = new ScopeKey(event.getRuntimeId(), event.getScopeSequence());
        if (event.getKind() == DiagRecordKind.SCOPE_OPENED) {
            scopes.computeIfAbsent(key, unused -> new Interval(event));
        } else if (event.getKind() == DiagRecordKind.SCOPE_CLOSED) {
            final @Nullable Interval scope = scopes.get(key);
            if (scope != null && scope.close == null) {
                scope.close = event;
            }
        }
    }

    /**
     * Links one observed invocation to its observed outer scope.
     *
     * @param scopes observations by runtime-local opening coordinate
     * @param scope child that may have an observed parent
     */
    private static void linkParent(final Map<ScopeKey, Interval> scopes, final Interval scope) {
        final DiagEvent opening = scope.opening;
        if (opening.getOuterScopeSequence() == opening.getScopeSequence()) {
            return;
        }
        final @Nullable Interval parent = scopes.get(new ScopeKey(
            opening.getRuntimeId(), opening.getOuterScopeSequence()
        ));
        if (parent != null) {
            parent.children.add(scope);
        }
    }

    /**
     * Groups recursive invocations by the name carried on their distinct opening records.
     *
     * @param groups aggregates keyed by scope name
     * @param opening opening record identifying the group
     *
     * @return mutable counters for the named group
     */
    private static Totals totalsFor(final Map<String, Totals> groups, final DiagEvent opening) {
        final String message = opening.getMessage();
        final String prefix = DiagScope.OPENING_MESSAGE_PREFIX;
        final String name = message.startsWith(prefix) ? message.substring(prefix.length()) : message;
        return groups.computeIfAbsent(name, unused -> new Totals());
    }

    /**
     * Escapes characters that would otherwise break the tabular output.
     *
     * @param name original scope name
     *
     * @return escaped text for one cell
     */
    private static String escape(final String name) {
        return name.replace("\\", "\\\\").replace("\t", "\\t").replace("\r", "\\r").replace("\n", "\\n");
    }

    /**
     * Identifies one invocation independently of its name or source file.
     *
     * @param runtime recording runtime identity
     * @param sequence scope opening sequence within that runtime
     */
    private record ScopeKey(String runtime, long sequence) {
    }

    /**
     * One observed invocation and its observed immediate children.
     */
    private static final class Interval {
        /**
         * Opening coordinates and rendered name.
         */
        private final DiagEvent opening;

        /**
         * All observed direct children.
         */
        private final List<Interval> children = new ArrayList<>();

        /**
         * Actual close when retained by the recording.
         */
        private @Nullable DiagEvent close;

        /**
         * Starts a distinct observed lifetime.
         *
         * @param opening original scope opening
         */
        private Interval(final DiagEvent opening) {
            this.opening = opening;
        }

        /**
         * Returns the duration of the union of valid child intervals, or null for incomplete evidence.
         *
         * @param closed recorded end of the parent scope
         *
         * @return union duration or null
         */
        private @Nullable Duration childrenElapsed(final Instant closed) {
            children.sort(Comparator.comparing(child -> child.opening.getTimestamp()));
            Duration elapsed = Duration.ZERO;
            Instant accountedUntil = opening.getTimestamp();
            for (final Interval child : children) {
                final Instant childStart = child.opening.getTimestamp();
                final @Nullable DiagEvent childClose = child.close;
                final @Nullable Instant childEnd = childClose == null ? null : childClose.getTimestamp();
                if (
                    childEnd == null || childEnd.isBefore(childStart) || childEnd.isAfter(closed)
                    || childStart.isBefore(opening.getTimestamp())
                ) {
                    return null;
                }
                if (childEnd.isAfter(accountedUntil)) {
                    final Instant from = childStart.isAfter(accountedUntil) ? childStart : accountedUntil;
                    elapsed = elapsed.plus(Duration.between(from, childEnd));
                    accountedUntil = childEnd;
                }
            }
            return elapsed;
        }
    }

    /**
     * Counts and elapsed time for one name, with independent counts for usable samples.
     */
    private static final class Totals {
        /**
         * Observed openings.
         */
        private long calls;

        /**
         * Available inclusive wall samples.
         */
        private long inclusiveSamples;

        /**
         * Available exclusive wall samples.
         */
        private long exclusiveSamples;

        /**
         * Available inclusive CPU samples.
         */
        private long cpuSamples;

        /**
         * Available exclusive CPU samples.
         */
        private long selfCpuSamples;

        /**
         * Total inclusive wall time.
         */
        private Duration inclusive = Duration.ZERO;

        /**
         * Total exclusive wall time.
         */
        private Duration exclusive = Duration.ZERO;

        /**
         * Total inclusive opening-thread CPU time.
         */
        private Duration cpu = Duration.ZERO;

        /**
         * Total exclusive opening-thread CPU time.
         */
        private Duration selfCpu = Duration.ZERO;

        /**
         * Creates empty counters.
         */
        private Totals() {
        }

        /**
         * Adds observed evidence without treating missing or negative durations as zero.
         *
         * @param scope observed invocation
         */
        private void add(final Interval scope) {
            calls++;
            final @Nullable DiagEvent close = scope.close;
            if (close == null) {
                return;
            }
            final DiagRecord.@Nullable ScopeTiming timing = DiagScopeTimingFields.read(close);
            if (timing != null) {
                addMeasured(timing);
                return;
            }
            final Instant start = scope.opening.getTimestamp();
            final Instant end = close.getTimestamp();
            if (end.isBefore(start)) {
                return;
            }
            final Duration elapsed = Duration.between(start, end);
            inclusiveSamples++;
            inclusive = inclusive.plus(elapsed);
            final @Nullable Duration children = scope.childrenElapsed(end);
            if (children != null) {
                exclusiveSamples++;
                exclusive = exclusive.plus(elapsed.minus(children));
            }
        }

        /**
         * Accumulates measurements taken by the runtime, independently of which descendants were recorded.
         *
         * @param timing original measured durations
         */
        private void addMeasured(final DiagRecord.ScopeTiming timing) {
            inclusiveSamples++;
            exclusiveSamples++;
            inclusive = inclusive.plusNanos(timing.wallNanos());
            exclusive = exclusive.plusNanos(timing.selfWallNanos());
            if (timing.cpuNanos() >= 0) {
                cpuSamples++;
                cpu = cpu.plusNanos(timing.cpuNanos());
            }
            if (timing.selfCpuNanos() >= 0) {
                selfCpuSamples++;
                selfCpu = selfCpu.plusNanos(timing.selfCpuNanos());
            }
        }

        /**
         * Reports whether any call contributed CPU time.
         *
         * @return whether the table needs CPU columns
         */
        private boolean hasCpu() {
            return Math.max(cpuSamples, selfCpuSamples) > 0;
        }

        /**
         * Displays timings using the same evidence as the TSV report.
         *
         * @param name escaped display name
         * @param output terminal or viewer table
         */
        private void appendTable(final String name, final ScopeProfileTable output) {
            output.row(
                name,
                Long.toString(calls),
                output.time(inclusive, inclusiveSamples, calls),
                output.time(exclusive, exclusiveSamples, calls),
                output.time(cpu, cpuSamples, calls),
                output.time(selfCpu, selfCpuSamples, calls)
            );
        }

        /**
         * Writes a stable summary row.
         *
         * @param name escaped display name
         * @param output tab-separated report
         */
        private void append(final String name, final StringBuilder output) {
            output.append(name).append('\t').append(calls)
            .append('\t').append(inclusiveSamples).append('\t').append(nanoseconds(inclusive))
            .append('\t').append(exclusiveSamples).append('\t').append(nanoseconds(exclusive))
            .append('\t').append(cpuSamples).append('\t').append(nanoseconds(cpu))
            .append('\t').append(selfCpuSamples).append('\t').append(nanoseconds(selfCpu)).append('\n');
        }

        /**
         * Renders the full nonnegative Duration range without long-nanosecond overflow.
         *
         * @param elapsed nonnegative duration
         *
         * @return exact count of nanoseconds in decimal
         */
        private static String nanoseconds(final Duration elapsed) {
            final long seconds = elapsed.getSeconds();
            final int fraction = elapsed.getNano();
            if (seconds == 0) {
                return Integer.toString(fraction);
            }
            return Long.toString(seconds) + Integer.toString(1_000_000_000 + fraction).substring(1);
        }
    }
}
