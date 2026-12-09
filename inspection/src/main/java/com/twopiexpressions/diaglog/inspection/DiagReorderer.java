// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Bounded streaming restoration of original DiagLog event order.
 *
 * <p>The reorderer holds events until the original-time watermark passes them. It keeps each runtime's event
 * sequence authoritative by making only the smallest buffered sequence from that runtime eligible for delivery.
 * A deferred event that arrives after its destination passed the watermark fails instead of being silently
 * misplaced.</p>
 */
@SuppressWarnings("PMD.UseConcurrentHashMap") // A reorderer is deliberately confined to one streaming consumer.
public final class DiagReorderer implements Consumer<DiagEvent> {
    /**
     * Earliest eligible event first. Only one head per runtime participates in this comparison.
     */
    private static final Comparator<Queued> ORDER = (
        Comparator
        .comparing((Queued queued) -> queued.event.getTimestamp())
        .thenComparing(queued -> queued.event.getRuntimeId())
        .thenComparingLong(Queued::encounter)
    );

    /**
     * Each runtime keeps its lowest sequence eligible, including distinct encounters to verify duplicates.
     */
    private static final Comparator<Queued> RUNTIME_ORDER = (
        Comparator.comparingLong((Queued queued) -> queued.event.getSequence()).thenComparingLong(Queued::encounter)
    );

    /**
     * Maximum accepted physical delay.
     */
    private final @org.jspecify.annotations.Nullable Duration maxLateness;

    /**
     * Maximum estimated retained bytes.
     */
    private final long memoryBudget;

    /**
     * Ordered output destination.
     */
    private final Consumer<DiagEvent> output;

    /**
     * Buffered event queues by runtime and event sequence.
     */
    private final Map<String, TreeSet<Queued>> runtimes = new HashMap<>();

    /**
     * Buffered declared-layout events have timestamps and source lines but no original sequence.
     */
    private final PriorityQueue<Queued> timeOnly = new PriorityQueue<>(ORDER);

    /**
     * Greatest sequence already delivered for each runtime.
     */
    private final Map<String, Long> deliveredSequences = new HashMap<>();

    /**
     * Greatest original timestamp observed physically.
     */
    private @org.jspecify.annotations.Nullable Instant greatestTimestamp;

    /**
     * Current output watermark.
     */
    private @org.jspecify.annotations.Nullable Instant deliveredWatermark;

    /**
     * Next physical encounter coordinate.
     */
    private long encounter;

    /**
     * Estimated retained bytes.
     */
    private long retainedBytes;

    /**
     * Estimated bytes used by the retained runtime identities and delivered-sequence checks.
     */
    private long runtimeBytes;

    /**
     * Creates one bounded streaming reorderer.
     *
     * @param maxLateness greatest tolerated deferred-write delay
     * @param memoryBudget maximum estimated bytes for buffering and runtime history
     * @param output ordered destination
     */
    public DiagReorderer(
        final Duration maxLateness,
        final long memoryBudget,
        final Consumer<DiagEvent> output
    ) {
        this(Objects.requireNonNull(maxLateness, "maxLateness"), memoryBudget, output, /* complete= */ false);
    }

    /**
     * Creates a reorderer that can defer all delivery until a finite recording has been read.
     *
     * @param maxLateness maximum accepted delay for streaming inspection
     * @param memoryBudget maximum estimated bytes for buffering and runtime history
     * @param output ordered destination
     * @param complete whether to wait for all records before delivering any of them
     */
    private DiagReorderer(
        final Duration maxLateness,
        final long memoryBudget,
        final Consumer<DiagEvent> output,
        final boolean complete
    ) {
        this.maxLateness = complete ? null : maxLateness;
        if (maxLateness.isNegative()) {
            throw new IllegalArgumentException("maxLateness must not be negative");
        }
        if (memoryBudget <= 0) {
            throw new IllegalArgumentException("memoryBudget must be positive");
        }
        this.memoryBudget = memoryBudget;
        this.output = Objects.requireNonNull(output, "output");
    }

    /**
     * Retains all events of a compact recording to preserve sequence order even if its wall clock moved backward.
     *
     * @param memoryBudget maximum estimated bytes for buffering and runtime history
     * @param output ordered destination
     *
     * @return reorderer that emits only after all events arrive
     */
    @PackageAccess(reason = "The input dispatcher selects complete ordering for a set of compact segments.")
    static DiagReorderer complete(final long memoryBudget, final Consumer<DiagEvent> output) {
        return new DiagReorderer(Duration.ZERO, memoryBudget, output, /* complete= */ true);
    }

    /**
     * Buffers one physically encountered event and advances the safe watermark.
     *
     * @param event physically encountered event
     */
    @Override
    public void accept(final DiagEvent event) {
        Objects.requireNonNull(event, "event");
        rejectDeliveredSequence(event);
        rejectLateEvent(event);
        final long size = reserve(event);
        encounter++;
        final Queued queued = new Queued(event, encounter, size);
        if (event.getBasis() == DiagEventBasis.LAYOUT_TEXT) {
            timeOnly.add(queued);
        } else {
            runtimes.computeIfAbsent(event.getRuntimeId(), ignored -> new TreeSet<>(RUNTIME_ORDER)).add(queued);
        }
        if (greatestTimestamp == null || event.getTimestamp().isAfter(greatestTimestamp)) {
            greatestTimestamp = event.getTimestamp();
        }
        if (maxLateness != null) {
            flushTo(greatestTimestamp.minus(maxLateness));
        }
    }

    /**
     * Rejects a duplicate or deferred event whose runtime sequence was already delivered.
     *
     * @param event candidate event
     */
    private void rejectDeliveredSequence(final DiagEvent event) {
        if (event.getBasis() == DiagEventBasis.LAYOUT_TEXT) {
            return;
        }
        final long delivered = deliveredSequences.getOrDefault(event.getRuntimeId(), 0L);
        if (event.getSequence() <= delivered) {
            throw new DiagInspectionException(
                "runtime " + event.getRuntimeId() + " sequence " + event.getSequence()
                + " arrived after sequence " + delivered + " was emitted"
            );
        }
    }

    /**
     * Rejects an event whose original timestamp is behind the delivered watermark.
     *
     * @param event candidate event
     */
    private void rejectLateEvent(final DiagEvent event) {
        if (deliveredWatermark != null && event.getTimestamp().isBefore(deliveredWatermark)) {
            final Duration observed = Duration.between(event.getTimestamp(), greatestTimestamp);
            throw new DiagInspectionException(
                "event " + event.getSource() + ':' + event.getSourceLine() + " arrived " + observed
                + " late; increase --max-lateness to at least " + observed
            );
        }
    }

    /**
     * Reserves estimated buffer memory for an event.
     *
     * @param event candidate event
     *
     * @return estimated retained bytes
     */
    private long reserve(final DiagEvent event) {
        final long size = DiagEventSize.estimate(event);
        final String runtime = event.getRuntimeId();
        final long newRuntime = (
            event.getBasis() == DiagEventBasis.LAYOUT_TEXT || deliveredSequences.containsKey(runtime)
            ? 0L : 128L + DiagEventSize.textBytes(runtime)
        );
        final long minimum = Math.addExact(retainedBytes, Math.addExact(runtimeBytes, Math.addExact(size, newRuntime)));
        if (minimum > memoryBudget) {
            throw new DiagInspectionException(
                "reorder buffer and runtime history at " + event.getSource() + ':' + event.getSourceLine()
                + " need at least " + minimum + " estimated bytes; increase --memory-budget"
            );
        }
        if (newRuntime != 0) {
            deliveredSequences.put(runtime, 0L);
            runtimeBytes += newRuntime;
        }
        retainedBytes += size;
        return size;
    }

    /**
     * Delivers every remaining event in deterministic order.
     */
    public void finish() {
        flushTo(Instant.MAX);
        if (retainedBytes != 0 || !runtimes.isEmpty() || !timeOnly.isEmpty()) {
            throw new AssertionError("reorder buffer did not drain");
        }
    }

    /**
     * Convenience method for bounded in-memory callers and document renderers.
     *
     * @param events events in physical encounter order
     * @param maxLateness greatest tolerated delay
     * @param memoryBudget maximum estimated retained bytes
     *
     * @return immutable reordered events
     */
    public static List<DiagEvent> reorder(
        final Iterable<DiagEvent> events,
        final Duration maxLateness,
        final long memoryBudget
    ) {
        final List<DiagEvent> result = new ArrayList<>();
        final DiagReorderer reorderer = new DiagReorderer(maxLateness, memoryBudget, result::add);
        events.forEach(reorderer);
        reorderer.finish();
        return List.copyOf(result);
    }

    /**
     * Emits eligible runtime heads through a watermark.
     *
     * @param watermark inclusive original-time watermark
     */
    private void flushTo(final Instant watermark) {
        while (true) {
            final Queued next = (
                Stream.concat(runtimes.values().stream().map(TreeSet::first), Stream.ofNullable(timeOnly.peek()))
                .filter(queued -> !queued.event.getTimestamp().isAfter(watermark))
                .min(ORDER)
                .orElse(null)
            );
            if (next == null) {
                return;
            }
            if (next.event.getBasis() == DiagEventBasis.LAYOUT_TEXT) {
                timeOnly.remove();
            } else {
                releaseRuntimeHead(next);
            }
            retainedBytes -= next.estimatedBytes;
            deliveredWatermark = next.event.getTimestamp();
            output.accept(next.event);
        }
    }

    /**
     * Releases a sequenced runtime head and records its delivered coordinate.
     *
     * @param next selected event
     */
    private void releaseRuntimeHead(final Queued next) {
        // Two occurrences of the same sequence may have arrived while both were still buffered.
        rejectDeliveredSequence(next.event);
        final String runtimeId = next.event.getRuntimeId();
        final TreeSet<Queued> runtime = Objects.requireNonNull(runtimes.get(runtimeId));
        final Queued removed = runtime.pollFirst();
        assert removed.equals(next) : "runtime queue head changed during single-threaded reorder";
        if (runtime.isEmpty()) {
            runtimes.remove(runtimeId);
        }
        deliveredSequences.put(runtimeId, next.event.getSequence());
    }

    /**
     * One retained event and its physical encounter evidence.
     *
     * @param event retained event
     * @param encounter physical encounter sequence
     * @param estimatedBytes estimated retained size
     */
    private record Queued(DiagEvent event, long encounter, long estimatedBytes) {
    }
}
