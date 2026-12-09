// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;
import org.jspecify.annotations.Nullable;

/**
 * Thread-safe retained history shared by every thread explicitly attached to one request.
 */
@PackageAccess(
    reason = "DiagLog manager, handles, and sinks share lifecycle state; "
    + "outside-package subclasses must not access or alter it."
)
final class BlockHistory {
    /**
     * Factory for evidence produced by retained history itself.
     */
    private final BlockHistoryRecords evidence;

    /**
     * Context at the outermost opening, used in gap evidence.
     */
    private final DiagContext rootContext;

    /**
     * Optional elapsed and CPU measurements for live scopes under this history's monitor.
     */
    private final @Nullable ScopeTimers timers;

    /**
     * Opening coordinate of the outermost block.
     */
    private long rootSequence;

    /**
     * Buffer and threshold policy.
     */
    private final DiagLoggingConfiguration configuration;

    /**
     * Destination chosen when this operation began, shared by all its attachments.
     */
    private final DiagSink destination;

    /**
     * Shared capacity accountant for all requests on the manager.
     */
    private final RetentionBudget budget;

    /**
     * Strictest enabled age limit for this pending batch. Zero means no timer.
     */
    private final long retentionNanos;

    /**
     * Pending timer for the currently retained batch, or null when idle.
     */
    private @Nullable ScheduledFuture<?> deadline;

    /**
     * Ticket invalidating obsolete callbacks when a batch is selected or dropped before its timer fires.
     */
    private long deadlineTicket;

    /**
     * Retained ordinary records eligible for bounded eviction.
     */
    private final ArrayDeque<DiagRecord> ordinary = new ArrayDeque<>();

    /**
     * Retained request/scope topology that cannot be evicted.
     */
    private final ArrayList<DiagRecord> structural = new ArrayList<>();

    /**
     * Visible openings for the request and scopes that are still live.
     */
    private final Set<Long> emittedBlocks = new HashSet<>();

    /**
     * Persistent shared paths for live and retained records. A closed block stays reachable only while retained
     * history refers to it.
     */
    private final Map<Long, ScopePath> livePaths = new HashMap<>();

    /**
     * Path at capture for each retained record.
     */
    private final Map<Long, ScopePath> retainedPaths = new HashMap<>();

    /**
     * Explicitly activated inner blocks, and blocks temporarily refusing new attachments while closing.
     */
    private final Set<Long> locallyActivated = new HashSet<>();

    /**
     * Immutable shared path from one block to its enclosing block.
     *
     * @param sequence block coordinate
     * @param outer enclosing path, absent for the outermost block
     */
    private record ScopePath(long sequence, @Nullable ScopePath outer) {
        /**
         * Tests whether the given block encloses or is this block.
         *
         * @param scope block to find
         *
         * @return whether the block is on this path
         */
        private boolean includes(final long scope) {
            for (ScopePath path = this; path != null; path = path.outer()) {
                if (path.sequence() == scope) return true;
            }
            return false;
        }
    }

    /**
     * Error managers named by the request, at coordinate zero, and by its live scopes, by block coordinate.
     */
    private final Map<Long, DiagErrorManager> errorManagers = new HashMap<>();

    /**
     * Whether all subsequent records pass through immediately.
     */
    private boolean activated;

    /**
     * Whether the request lifecycle has ended.
     */
    private boolean closed;

    /**
     * Number of intentionally evicted ordinary records since the last drain.
     */
    private long droppedCount;

    /**
     * First evicted sequence since the last drain.
     */
    private long firstDroppedSequence;

    /**
     * Original occurrence time of the earliest lost record, available while the gap is pending.
     */
    private @Nullable Instant firstDroppedAt;

    /**
     * Last evicted sequence since the last drain.
     */
    private long lastDroppedSequence;

    /**
     * Guards block closure against snapshots in use on other threads.
     */
    private final BlockBindings bindings = new BlockBindings();

    /**
     * Starts one open request state with its root binding already counted.
     *
     * @param evidence factory for retention and activation records
     * @param rootContext context at the outermost opening
     * @param configuration buffer and threshold policy
     * @param sink destination for the entire request
     * @param budget accountant shared across every request
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    BlockHistory(
        final BlockHistoryRecords evidence,
        final DiagContext rootContext,
        final DiagLoggingConfiguration configuration,
        final DiagSink sink,
        final RetentionBudget budget
    ) {
        this.evidence = evidence;
        this.rootContext = rootContext;
        this.configuration = configuration;
        final @Nullable DiagScopeProfiler profiler = configuration.profiler();
        timers = profiler == null ? null : new ScopeTimers(profiler);
        destination = sink;
        this.budget = budget;
        final long threadAge = configuration.perThreadLimits().maxAge().toNanos();
        final long globalAge = configuration.globalLimits().maxAge().toNanos();
        retentionNanos = threadAge == 0 ? globalAge : globalAge == 0 ? threadAge : Math.min(threadAge, globalAge);
    }

    /**
     * Returns the destination selected when this request began.
     *
     * @return unchanged sink for this request and its attachments
     */
    @PackageAccess(reason = "The manager delivers selected records outside the request monitor to its original sink.")
    DiagSink sink() {
        return destination;
    }

    /**
     * Provides the immutable policy captured when this request opened.
     *
     * @return whether to inspect message producer stacks inside this operation
     */
    @PackageAccess(reason = "The manager uses the request's original policy when it creates message coordinates.")
    boolean isCallSiteEnabled() {
        return configuration.isCallSiteEnabled();
    }

    /**
     * Names the error manager of the request or of one of its live scopes.
     *
     * @param blockSequence the scope's coordinate, or zero for the request
     * @param manager the block's error manager
     *
     * @throws IllegalStateException when the request or the scope has ended
     */
    @PackageAccess(reason = "Request and scope handles name their error managers here, where every thread finds them.")
    synchronized void setErrorManager(final long blockSequence, final DiagErrorManager manager) {
        requireOpen();
        if (blockSequence != 0 && !livePaths.containsKey(blockSequence)) {
            throw new IllegalStateException("diagnostic scope is closed");
        }
        errorManagers.put(blockSequence, Objects.requireNonNull(manager, "manager"));
    }

    /**
     * Finds the error manager in force for a block: its own, else that of the nearest enclosing block that names
     * one, else the configuration's global one.
     *
     * @param blockSequence the scope's coordinate, or zero for the request
     *
     * @return the error manager for failures of that block's records and per-thread context
     */
    @PackageAccess(reason = "The manager resolves the error manager when it creates a record or changes a binding.")
    synchronized DiagErrorManager errorManager(final long blockSequence) {
        if (errorManagers.isEmpty()) {
            return configuration.errorManager();
        }
        long block = blockSequence;
        while (block != 0) {
            final DiagErrorManager named = errorManagers.get(block);
            if (named != null) {
                return named;
            }
            block = outerOf(block);
        }
        return errorManagers.getOrDefault(0L, configuration.errorManager());
    }

    /**
     * Accepts one record and returns the records that became deliverable as a result.
     *
     * @param record newly created record
     *
     * @return sequence-ordered records to deliver outside this monitor
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    List<DiagRecord> accept(final DiagRecord record) {
        return accept(record, /* explicitBoundary= */ false);
    }

    /**
     * Accepts a record, delivering explicitly leveled scope boundaries independently of activation.
     *
     * @param record newly created record
     * @param explicitBoundary whether this is an opening or close whose level was supplied by the caller
     *
     * @return sequence-ordered records to deliver outside this monitor
     */
    @PackageAccess(reason = "The manager selects newly opened boundaries for delivery outside the history monitor.")
    synchronized List<DiagRecord> accept(final DiagRecord record, final boolean explicitBoundary) {
        requireOpen();
        if (activated) {
            rememberOpening(record);
            return List.of(record);
        }
        if (explicitBoundary) {
            return selectWithStructure(record);
        }
        if (shouldActivate(record)) {
            final String reason = "activation threshold reached";
            return (
                usesLocalActivation(record.scopeSequence())
                ? activateLocalWith(record, reason)
                : activateWith(record, reason)
            );
        }
        if (activated(record.scopeSequence()) || publishesBoundary(record)) {
            return selectWithStructure(record);
        }
        if (isStructural(record)) {
            return acceptStructural(record);
        }
        return (
            configuration.immediateThreshold().includes(record.level())
            ? selectWithStructure(record) : retainOrdinary(record)
        );
    }

    /**
     * Selects one event and any retained structural dependencies that must precede it.
     *
     * @param record event for immediate delivery
     *
     * @return dependencies followed by the event
     */
    private List<DiagRecord> selectWithStructure(final DiagRecord record) {
        if (structural.isEmpty()) {
            rememberOpening(record);
            return List.of(record);
        }
        final ArrayList<DiagRecord> selected = requiredStructure(record);
        selected.add(record);
        rememberOpening(record);
        return List.copyOf(selected);
    }

    /**
     * Checks whether severity qualifies for activation under the current branch policy.
     *
     * @param record event being considered
     *
     * @return whether to release retained history for the trigger
     */
    private boolean shouldActivate(final DiagRecord record) {
        return (
            configuration.activationThreshold().includes(record.level())
            && !(configuration.activatesCurrentBranch() && activated(record.scopeSequence()))
        );
    }

    /**
     * Selects actual openings and closes independently of ordinary message retention.
     *
     * @param record candidate record
     *
     * @return whether the configured recording requires this boundary
     */
    private boolean publishesBoundary(final DiagRecord record) {
        return configuration.recordsScopeBoundaries() && (
            isOpening(record) || record.kind() == DiagRecordKind.SCOPE_CLOSED
        );
    }

    /**
     * Reports whether the actual end is recorded separately after a reported failure.
     *
     * @return whether full scope boundary delivery is enabled
     */
    @PackageAccess(reason = "The manager creates a normal close coordinate after a failure in boundary recording mode.")
    boolean recordsScopeBoundaries() {
        return configuration.recordsScopeBoundaries();
    }

    /**
     * Preserves pending topology and activates automatically before structural capacity is exceeded.
     *
     * @param record opening, closing or context transition
     *
     * @return records selected at this transition
     */
    private List<DiagRecord> acceptStructural(final DiagRecord record) {
        if (isClosing(record) && emittedBlocks.contains(record.scopeSequence())) {
            return List.of(record);
        }
        if (
            record.kind() == DiagRecordKind.CONTEXT_CHANGED
            && emittedBlocks.contains(record.scopeSequence())
        ) {
            return List.of(record);
        }
        if (structural.size() >= configuration.maxStructuralRecords() || !budget.reserve(record, configuration)) {
            if (configuration.overflowPolicy() == BufferOverflowPolicy.CLEAR_BUFFER) {
                discardOrdinaryWithEvidence();
            }
            return activateWith(record, "structural retention limit reached");
        }
        structural.add(record);
        retainPath(record);
        armDeadline();
        return List.of();
    }

    /**
     * Retains a low-level message or applies the configured ordinary overflow response.
     * @param record newly buffered ordinary message
     *
     * @return records selected at this transition
     */
    private List<DiagRecord> retainOrdinary(final DiagRecord record) {
        if (tryRetain(record)) {
            return List.of();
        }
        switch (configuration.overflowPolicy()) {
            case ACTIVATE -> {
                return activateWith(record, "message retention limit reached");
            }
            case CLEAR_BUFFER -> discardOrdinaryWithEvidence();
            case DROP_OLDEST -> {
                if (ordinary.size() >= configuration.maxBufferedRecords()) {
                    dropFirstOrdinary();
                } else {
                    // A different thread's or request's records cannot satisfy this producer's limit safely.
                    final Iterator<DiagRecord> entries = ordinary.iterator();
                    while (entries.hasNext()) {
                        final DiagRecord prior = entries.next();
                        if (prior.threadId() == record.threadId()) {
                            entries.remove();
                            releaseRetained(prior);
                            recordDrop(prior);
                            break;
                        }
                    }
                }
                if (tryRetain(record)) {
                    return List.of();
                }
            }
        }
        recordDrop(record);
        cancelIfEmpty();
        return List.of();
    }

    /**
     * Appends a deferred message only after it fits the request, thread and manager capacities.
     *
     * @param record record awaiting retention
     *
     * @return whether the record was retained
     */
    private boolean tryRetain(final DiagRecord record) {
        if (ordinary.size() >= configuration.maxBufferedRecords() || !budget.reserve(record, configuration)) {
            return false;
        }
        ordinary.addLast(record);
        retainPath(record);
        armDeadline();
        return true;
    }

    /**
     * Evicts the oldest ordinary record and records its sequence as lost evidence.
     */
    private void dropFirstOrdinary() {
        final DiagRecord dropped = ordinary.removeFirst();
        releaseRetained(dropped);
        recordDrop(dropped);
    }

    /**
     * Drops all ordinary records while keeping both gap evidence and pending scope topology.
     */
    private void discardOrdinaryWithEvidence() {
        while (!ordinary.isEmpty()) {
            dropFirstOrdinary();
        }
    }

    /**
     * Starts at most one timer for a pending batch, independent of the event timestamp clock.
     */
    private void armDeadline() {
        if (retentionNanos != 0 && deadline == null) {
            deadlineTicket++;
            final long ticket = deadlineTicket;
            deadline = RetentionDeadline.schedule(retentionNanos, () -> expire(ticket));
        }
    }

    /**
     * Expires a batch that has not already been emptied. Sinks run outside the request monitor.
     *
     * @param ticket identity of the scheduled deadline
     */
    @SuppressWarnings({
        "PMD.AvoidSynchronizedStatement", // Selection must use the same lock as other state changes.
        "PMD.NullAssignment", // The timer is no longer pending once execution begins.
    })
    private void expire(final long ticket) {
        final List<DiagRecord> selected;
        synchronized (this) {
            if (deadline == null || deadlineTicket != ticket) {
                return;
            }
            deadline = null;
            if (configuration.overflowPolicy() == BufferOverflowPolicy.ACTIVATE) {
                selected = activateAutomatically("retention age limit reached");
            } else {
                // Publish topology before discarding aged details so later events can still identify the scope.
                discardOrdinaryWithEvidence();
                selected = drain();
            }
        }
        // Each failure goes to its record's error manager, so that it cannot stop this or another deadline.
        RecordDelivery.deliver(destination, selected, configuration.errorManager());
    }

    /**
     * Stops a pending timer when it has no retained records to expire.
     */
    @SuppressWarnings("PMD.NullAssignment") // Detaching the old timer distinguishes it from a new pending batch.
    private void cancelIfEmpty() {
        if (ordinary.isEmpty() && structural.isEmpty()) {
            final ScheduledFuture<?> pending = deadline;
            if (pending != null) {
                deadline = null;
                pending.cancel(false);
            }
        }
    }

    /**
     * Selects history or prerequisites for an event the provider is about to dispatch itself.
     *
     * @param event coordinate and severity assigned to the provider event
     *
     * @return dependencies to deliver before returning to the provider
     */
    @PackageAccess(reason = "The manager drains selected dependencies outside this state's synchronized decision.")
    synchronized List<DiagRecord> observeProvider(final DiagRecord event) {
        requireOpen();
        if (activated) {
            return List.of();
        }
        if (shouldActivate(event)) {
            final String reason = "provider event reached activation threshold";
            return (
                usesLocalActivation(event.scopeSequence())
                ? activateLocal(event.scopeSequence(), DiagRecordKind.AUTOMATIC_ACTIVATION, reason)
                : activateAutomatically(reason)
            );
        }
        return structural.isEmpty() ? List.of() : requiredStructure(event);
    }

    /**
     * Activates the whole request after accepting a threshold or overflow trigger.
     *
     * @param trigger newly accepted record
     * @param reason transition reason
     *
     * @return retained records, the triggering record, and activation evidence in sequence order
     */
    private List<DiagRecord> activateWith(final DiagRecord trigger, final String reason) {
        activated = true;
        final ArrayList<DiagRecord> selected = new ArrayList<>(drain());
        selected.add(trigger);
        rememberOpening(trigger);
        selected.add(
            evidence.activation(
                rootSequence, rootSequence, 0, DiagRecordKind.AUTOMATIC_ACTIVATION, reason, errorManager(rootSequence)
            )
        );
        return List.copyOf(selected);
    }

    /**
     * Activates a nested history around the triggering record.
     *
     * @param trigger supplied event
     * @param reason activation evidence text
     *
     * @return selected records including the trigger in occurrence order
     */
    private List<DiagRecord> activateLocalWith(final DiagRecord trigger, final String reason) {
        final ArrayList<DiagRecord> selected = new ArrayList<>(
            activateLocal(trigger.scopeSequence(), DiagRecordKind.AUTOMATIC_ACTIVATION, reason)
        );
        selected.add(trigger);
        rememberOpening(trigger);
        selected.sort(Comparator.comparingLong(DiagRecord::sequence));
        return List.copyOf(selected);
    }

    /**
     * Activates the whole request without adding an application event.
     *
     * @param reason transition reason
     *
     * @return retained records and activation evidence
     */
    private List<DiagRecord> activateAutomatically(final String reason) {
        if (activated || rootSequence == 0) {
            return drain();
        }
        activated = true;
        final ArrayList<DiagRecord> selected = new ArrayList<>(drain());
        selected.add(
            evidence.activation(
                rootSequence, rootSequence, 0, DiagRecordKind.AUTOMATIC_ACTIVATION, reason, errorManager(rootSequence)
            )
        );
        return List.copyOf(selected);
    }

    /**
     * Activates one block explicitly and delivers its required openings even if there are no pending messages.
     *
     * @param scope block to activate
     *
     * @return selected records and any new activation evidence
     */
    @PackageAccess(reason = "An inner block can activate without activating other blocks.")
    synchronized List<DiagRecord> activate(final long scope) {
        requireOpen();
        final boolean alreadyActivated = activated(scope);
        if (!alreadyActivated && usesLocalActivation(scope)) {
            return activateLocal(scope, DiagRecordKind.EXPLICIT_ACTIVATION, "explicit activation");
        }
        if (isOutermost(scope)) {
            activated = true;
        } else {
            locallyActivated.add(scope);
        }
        final List<DiagRecord> retained = flush(scope);
        if (alreadyActivated) {
            return retained;
        }
        final DiagRecord marker = evidence.activation(
            rootSequence,
            scope,
            outerOf(scope),
            DiagRecordKind.EXPLICIT_ACTIVATION,
            "explicit activation",
            errorManager(
                scope
            )
        );
        final ArrayList<DiagRecord> selected = new ArrayList<>(retained);
        selected.addAll(requiredStructure(marker));
        selected.add(marker);
        return List.copyOf(selected);
    }

    /**
     * Checks whether a severity-triggered activation should stay local.
     *
     * @param scope triggering coordinate
     *
     * @return whether this is a nested branch under the configured policy
     */
    private boolean usesLocalActivation(final long scope) {
        return configuration.activatesCurrentBranch() && scope != 0 && scope != rootSequence;
    }

    /**
     * Delivers one triggering branch and its ancestors' pending entries without enabling siblings.
     *
     * @param scope nested scope that triggered activation
     * @param kind recorded activation kind
     * @param reason reason for the transition
     *
     * @return selected records in occurrence order
     */
    private List<DiagRecord> activateLocal(final long scope, final DiagRecordKind kind, final String reason) {
        locallyActivated.add(scope);
        final ArrayList<DiagRecord> selected = new ArrayList<>(flush(scope));
        final Set<Long> enclosing = scopeChain(outerOf(scope));
        ordinary.removeIf(record -> enclosing.contains(record.scopeSequence()) && releaseForDelivery(record, selected));
        final DiagRecord marker = evidence.activation(
            rootSequence, scope, outerOf(scope), kind, reason, errorManager(scope)
        );
        selected.addAll(requiredStructure(marker));
        selected.add(marker);
        selected.sort(Comparator.comparingLong(DiagRecord::sequence));
        return List.copyOf(selected);
    }

    /**
     * Moves one retained ordinary record to an activation result.
     *
     * @param record retained record that belongs to an enclosing block
     * @param selected activation output
     *
     * @return true to remove the record from pending history
     */
    private boolean releaseForDelivery(final DiagRecord record, final List<DiagRecord> selected) {
        releaseRetained(record);
        selected.add(record);
        return true;
    }

    /**
     * Flushes retained records but preserves the current activation state.
     *
     * @return retained records to deliver
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    synchronized List<DiagRecord> flush() {
        requireOpen();
        return drain();
    }

    /**
     * Selects a block's retained records and the outer structure needed to interpret them.
     *
     * @param scope block to flush
     *
     * @return selected records in original sequence order
     */
    @PackageAccess(reason = "Block handles flush their own history and required outer structure.")
    synchronized List<DiagRecord> flush(final long scope) {
        requireOpen();
        if (isOutermost(scope)) return flush();
        final ArrayList<DiagRecord> selected = new ArrayList<>();
        ordinary.removeIf(record -> selectWithin(record, scope, selected));
        structural.removeIf(record -> selectWithin(record, scope, selected));
        if (!selected.isEmpty()) {
            final Set<Long> enclosing = scopeChain(scope);
            long latest = 0L;
            for (final DiagRecord record : selected) latest = Math.max(latest, record.sequence());
            final long through = latest;
            structural.removeIf(record -> {
                if (
                    record.sequence() < through && enclosing.contains(record.scopeSequence())
                    && (isOpening(record) || record.kind() == DiagRecordKind.CONTEXT_CHANGED)
                ) {
                    releaseRetained(record);
                    selected.add(record);
                    rememberOpening(record);
                    return true;
                }
                return false;
            });
        }
        cancelIfEmpty();
        selected.sort(Comparator.comparingLong(DiagRecord::sequence));
        return List.copyOf(selected);
    }

    /**
     * Drops retained records and overflow evidence without changing activation state.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    synchronized void clear() {
        requireOpen();
        discardBufferedHistory();
    }

    /**
     * Discards a block's undelivered ordinary records and completed silent inner structure.
     *
     * @param scope block to clear
     */
    @PackageAccess(reason = "Block handles can discard successful nested history.")
    synchronized void clear(final long scope) {
        requireOpen();
        if (isOutermost(scope)) {
            clear();
            return;
        }
        ordinary.removeIf(record -> discardWithin(record, scope));
        structural.removeIf(record -> !isScopeActive(record.scopeSequence()) && discardWithin(record, scope));
        cancelIfEmpty();
    }

    /**
     * Returns an open request to its original buffering state and drops retained history.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    synchronized void reset() {
        requireOpen();
        discardBufferedHistory();
        activated = false;
    }

    /**
     * Clears a block and its local activation after its inner scopes have closed.
     *
     * @param scope block to reset
     */
    @PackageAccess(reason = "Reset uses the same lifetime preconditions at every nesting level.")
    synchronized void reset(final long scope) {
        requireOpen();
        if (livePaths.values().stream().anyMatch(path -> path.sequence() != scope && path.includes(scope))) {
            throw new IllegalStateException("diagnostic scope cannot reset while nested scopes remain open");
        }
        if (isOutermost(scope)) {
            reset();
        } else {
            clear(scope);
            locallyActivated.remove(scope);
        }
    }

    /**
     * Ends the request, selecting configured close-passthrough records when it never activated.
     *
     * @param closing request-closing structural record
     * @param explicitBoundary whether the closing level was supplied by the caller
     *
     * @return immediate and buffered records selected for final delivery
     */
    private List<DiagRecord> close(@Nullable final DiagRecord closing, final boolean explicitBoundary) {
        requireOpen();
        bindings.requireOnlyOpeningBinding();
        final List<DiagRecord> immediateClosing = closing == null ? List.of() : accept(closing, explicitBoundary);
        if (activated) {
            closed = true;
            final ArrayList<DiagRecord> selected = new ArrayList<>(immediateClosing);
            selected.addAll(drain());
            selected.sort(Comparator.comparingLong(DiagRecord::sequence));
            return List.copyOf(selected);
        }
        final DiagLevelCriteria passthrough = configuration.closePassthroughThreshold();
        final boolean includesHistory = retainsAtLeast(ordinary, passthrough) || retainsAtLeast(
            structural, passthrough
        );
        if (!includesHistory && (droppedCount == 0 || !passthrough.includes(DiagLevel.WARN))) {
            // Most successful operations never deliver details. Drop references without building or sorting a batch.
            clearAllRetained();
            closed = true;
            return immediateClosing;
        }
        final List<DiagRecord> drained = drain();

        final ArrayList<DiagRecord> selected = new ArrayList<>(immediateClosing);
        selected.addAll(
            drained.stream()
                    .filter(
                        record -> passthrough.includes(record.level())
                        || (includesHistory && isStructural(record))
                    )
            .toList()
        );
        selected.sort(Comparator.comparingLong(DiagRecord::sequence));
        clearAllRetained();
        closed = true;
        return List.copyOf(selected);
    }

    /**
     * Blocks new attachments while this or an enclosing block closes.
     *
     * @param scope block being closed
     */
    @PackageAccess(reason = "The manager checks the whole block before unwinding inner scopes.")
    synchronized void beginClose(final long scope) {
        bindings.beginClose(scope, captured -> isWithin(captured, scope));
    }

    /**
     * Releases the attachment guard, including after a refused close.
     *
     * @param scope block whose close call has returned
     */
    @PackageAccess(reason = "The manager releases the closure guard after unwinding.")
    synchronized void endClose(final long scope) {
        bindings.endClose(scope);
    }

    /**
     * Checks whether any retained record requires closing-time delivery.
     *
     * @param records bounded candidates
     * @param threshold minimum qualifying level
     *
     * @return whether the buffer contains a qualifying record
     */
    private static boolean retainsAtLeast(final Iterable<DiagRecord> records, final DiagLevelCriteria threshold) {
        for (final DiagRecord record : records) {
            if (threshold.includes(record.level())) return true;
        }
        return false;
    }

    /**
     * Invalidates a request whose lifecycle could not close normally and releases all retained history.
     * Existing attached bindings may detach, but no snapshot or logger can continue using this state.
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    synchronized void abandon() {
        if (closed) {
            return;
        }
        closed = true;
        clearAllRetained();
        budget.closeScopes(livePaths.size());
        livePaths.clear();
        locallyActivated.clear();
        bindings.invalidateBlocks();
        emittedBlocks.clear();
        errorManagers.clear();
    }

    /**
     * Registers one cross-thread binding, rejecting snapshots used after request completion.
     *
     * @param scopeSequence captured scope coordinate whose lifetime must still be active
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    synchronized void attach(final long scopeSequence) {
        requireOpen();
        if (scopeSequence != 0 && !livePaths.containsKey(scopeSequence)) {
            throw new IllegalStateException("captured diagnostic scope is no longer active");
        }
        bindings.attach(scopeSequence, closing -> isWithin(scopeSequence, closing));
    }

    /**
     * Releases one cross-thread binding.
     *
     * @param scopeSequence captured scope coordinate retained by the binding, or zero
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    synchronized void detach(final long scopeSequence) {
        bindings.detach(scopeSequence, closed);
    }

    /**
     * Tests the current delivery mode without modifying retained history.
     *
     * @return whether the request currently passes every record through
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    synchronized boolean activated() {
        return activated;
    }

    /**
     * Gets effective activation, including explicit activation of enclosing blocks.
     *
     * @param scope block being inspected
     *
     * @return whether its messages pass through
     */
    @PackageAccess(reason = "Block handles read the effective activation for their own block.")
    synchronized boolean activated(final long scope) {
        if (activated || locallyActivated.contains(scope)) return true;
        if (locallyActivated.isEmpty()) return false;
        final ScopePath path = livePaths.get(scope);
        for (ScopePath outer = path == null ? null : path.outer(); outer != null; outer = outer.outer()) {
            if (locallyActivated.contains(outer.sequence())) return true;
        }
        return false;
    }

    /**
     * Registers a scope coordinate before records can refer to it.
     *
     * @param scopeSequence new scope coordinate
     * @param outerSequence outer scope coordinate, or zero
     * @param depth proposed depth on the active thread, including inherited scopes
     */
    @PackageAccess(reason = "The manager opens a scope through the request so quota and topology are updated together.")
    synchronized void scopeOpened(final long scopeSequence, final long outerSequence, final int depth) {
        requireOpen();
        if (depth > configuration.perThreadLimits().maxScopes()) {
            throw new DiagScopeLimitException("DiagLog thread scope depth limit reached");
        }
        if (!budget.openScope(configuration.globalLimits().maxScopes())) {
            throw new DiagScopeLimitException("DiagLog manager live scope limit reached");
        }
        if (outerSequence == 0) {
            rootSequence = scopeSequence;
        }
        final ScopePath existing = livePaths.put(
            scopeSequence, new ScopePath(scopeSequence, livePaths.get(outerSequence))
        );
        // Invariant: InternalDiagLogManager allocates every scope coordinate from its monotonic nextSequence(), which
        // refuses exhaustion instead of wrapping, so no live coordinate is offered twice. Without that guarantee this
        // method would need to refuse the duplicate before replacing the registered outer scope.
        assert existing == null : "diagnostic sequence was reused";
        if (timers != null) {
            timers.open(scopeSequence, outerSequence);
        }
    }

    /**
     * Looks up inherited depth before attaching a thread to an existing scope.
     *
     * @param scopeSequence captured scope coordinate
     *
     * @return count of already-open scopes along the captured path
     */
    @PackageAccess(reason = "An attaching thread must include inherited scope depth when applying the limit.")
    @SuppressWarnings("PMD.AvoidSynchronizedAtMethodLevel") // Consistent with the request state monitor.
    synchronized int scopeDepth(final long scopeSequence) {
        return scopeChain(scopeSequence).size();
    }

    /**
     * Applies overflow policy to retained history when a new scope cannot be opened.
     *
     * @return records to deliver outside the monitor
     */
    @PackageAccess(reason = "The manager reports scope refusal and delivers any selected overflow history.")
    @SuppressWarnings("PMD.AvoidSynchronizedAtMethodLevel") // Drain uses the same request lock as activation.
    synchronized List<DiagRecord> scopeOverflow() {
        if (configuration.overflowPolicy() == BufferOverflowPolicy.ACTIVATE) {
            return activateAutomatically("scope limit reached");
        }
        discardOrdinaryWithEvidence();
        return drain();
    }

    /**
     * Tests whether a scope coordinate is still live without requiring the request itself to remain open.
     *
     * <p>This narrowly supports lifecycle-error reporting after an out-of-order close implicitly retired a scope
     * handle. It does not authorize any continued request activity.</p>
     *
     * @param scopeSequence scope coordinate to inspect
     *
     * @return whether the scope remains active
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    synchronized boolean isScopeActive(final long scopeSequence) {
        return livePaths.containsKey(scopeSequence);
    }

    /**
     * Accepts an optional normal-close record and atomically retires a scope coordinate. A binding already attached
     * inside the scope retains its lifetime, so the opening thread must wait for that binding to detach before close.
     *
     * @param scopeSequence ending scope coordinate
     * @param closing normal-close record, or {@code null} after an already recorded failure
     * @param frame closing producer frame, or null during acquisition cleanup
     * @param successful whether this is a normal close without a failure report
     *
     * @return records made deliverable by the normal close
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    synchronized List<DiagRecord> closeScope(
        final long scopeSequence,
        @Nullable final DiagRecord closing,
        @Nullable final ScopeFrame frame,
        final boolean successful
    ) {
        if (!livePaths.containsKey(scopeSequence)) {
            throw new IllegalStateException("diagnostic scope coordinate is not active");
        }
        bindings.requireUnattached(scopeSequence);
        final boolean prune = shouldPrune(scopeSequence, successful);
        if (prune) {
            clear(scopeSequence);
        }
        final boolean explicitBoundary = frame != null && frame.boundaryLevel != null;
        final List<DiagRecord> selected = (
            isOutermost(scopeSequence) ? close(closing, explicitBoundary)
            : closing == null ? List.of() : accept(closing, explicitBoundary)
        );
        finishTiming(scopeSequence, frame, closing, explicitBoundary);
        livePaths.remove(scopeSequence);
        if (prune && !emittedBlocks.contains(scopeSequence)) {
            structural.removeIf(record -> discardWithin(record, scopeSequence));
            cancelIfEmpty();
        }
        locallyActivated.remove(scopeSequence);
        errorManagers.remove(scopeSequence);
        budget.closeScopes(1);
        emittedBlocks.remove(scopeSequence);
        return selected;
    }

    /**
     * Checks whether a normally completed branch should release unpublished history.
     *
     * @param scope closing scope
     * @param successful whether it closed without reporting a failure
     *
     * @return whether pruning applies
     */
    private boolean shouldPrune(final long scope, final boolean successful) {
        return (
            configuration.discardsSuccessfulNestedHistory() && successful && scope != rootSequence
            && !activated(scope)
        );
    }

    /**
     * Retires a timer and hands its result to the manager for publication.
     *
     * @param scope closing coordinate
     * @param frame producer frame, absent during cleanup of a failed acquisition
     * @param closing close record, when needed for delivery
     * @param explicitBoundary whether the closing level was supplied by the caller
     */
    private void finishTiming(
        final long scope,
        @Nullable final ScopeFrame frame,
        @Nullable final DiagRecord closing,
        final boolean explicitBoundary
    ) {
        if (timers == null) {
            return;
        }
        final ScopeTimers.@Nullable Measurement timing = timers.close(scope);
        if (frame != null) {
            frame.measurement = timing;
        }
        if (
            timing != null && (explicitBoundary || recordsScopeBoundaries())
            && closing instanceof InternalDiagRecord record
        ) {
            record.completeScopeTiming(timing.durations());
        }
    }

    /**
     * Checks whether an admitted block has no enclosing block.
     *
     * @param scope live block coordinate
     *
     * @return whether this is the outermost block
     */
    private boolean isOutermost(final long scope) {
        return outerOf(scope) == 0L;
    }

    /**
     * Finds the enclosing coordinate for an attached binding without a local frame.
     *
     * @param scope active block coordinate
     *
     * @return enclosing coordinate or zero
     */
    @PackageAccess(reason = "Provider records carry the enclosing coordinate even when no local frame exists.")
    synchronized long outerOf(final long scope) {
        final ScopePath path = livePaths.get(scope);
        final ScopePath outer = path == null ? null : path.outer();
        return outer == null ? 0L : outer.sequence();
    }

    /**
     * Tests whether the current block belongs to the given outer block.
     *
     * @param inner current block
     * @param outer block that may enclose it
     *
     * @return whether the scope belongs to the outer block
     */
    @PackageAccess(reason = "The manager validates block handles against their current thread binding.")
    synchronized boolean isWithin(final long inner, final long outer) {
        final ScopePath path = livePaths.get(inner);
        return path != null && path.includes(outer);
    }

    /**
     * Retains a reference to the path visible when a pending record was created.
     *
     * @param record pending record
     */
    private void retainPath(final DiagRecord record) {
        final ScopePath path = livePaths.get(record.scopeSequence());
        if (path != null) retainedPaths.put(record.sequence(), path);
    }

    /**
     * Releases the retained record and its path.
     *
     * @param record no longer pending
     */
    private void releaseRetained(final DiagRecord record) {
        retainedPaths.remove(record.sequence());
        budget.release(record);
    }

    /**
     * Releases one pending record if it belongs to the selected block.
     *
     * @param record pending record
     * @param scope selected block
     *
     * @return whether to remove the record from the pending collection
     */
    private boolean discardWithin(final DiagRecord record, final long scope) {
        final ScopePath path = retainedPaths.get(record.sequence());
        if (path == null || !path.includes(scope)) return false;
        releaseRetained(record);
        return true;
    }

    /**
     * Selects a pending record owned by the given block and records any opening it publishes.
     *
     * @param record pending record
     * @param scope selected block
     * @param selected output records
     *
     * @return whether to remove the record from the pending collection
     */
    private boolean selectWithin(final DiagRecord record, final long scope, final List<DiagRecord> selected) {
        if (!discardWithin(record, scope)) return false;
        selected.add(record);
        rememberOpening(record);
        return true;
    }

    /**
     * Merges ordinary, structural and overflow evidence by creation sequence.
     *
     * @return immutable sequence-ordered retained records
     */
    private List<DiagRecord> drain() {
        final ArrayList<DiagRecord> selected = new ArrayList<>(ordinary.size() + structural.size() + 1);
        selected.addAll(ordinary);

        selected.addAll(structural);
        structural.forEach(this::rememberOpening);

        if (droppedCount > 0) {
            final long count = droppedCount;
            final long first = firstDroppedSequence;
            final long last = lastDroppedSequence;
            selected.add(evidence.gap(
                first,
                Objects.requireNonNull(firstDroppedAt, "first dropped event time"),
                rootSequence,
                rootContext,
                "retention dropped " + count + " record(s), sequences " + first + " through " + last,
                errorManager(0)
            ));
        }
        selected.sort(Comparator.comparingLong(DiagRecord::sequence));
        clearAllRetained();
        return List.copyOf(selected);
    }

    /**
     * Records an evicted sequence for one later, bounded gap record.
     *
     * @param record discarded event
     */
    private void recordDrop(final DiagRecord record) {
        final long sequence = record.sequence();
        if (droppedCount == 0 || sequence < firstDroppedSequence) {
            firstDroppedSequence = sequence;
            firstDroppedAt = record.timestamp();
        }
        lastDroppedSequence = Math.max(sequence, lastDroppedSequence);
        droppedCount++;
    }

    /**
     * Drops all retained references and gap counters so request reuse cannot leak old objects.
     */
    private void clearAllRetained() {
        ordinary.forEach(this::releaseRetained);
        ordinary.clear();
        structural.forEach(this::releaseRetained);
        structural.clear();
        cancelIfEmpty();
        clearDropEvidence();
    }

    /**
     * Discards ordinary history while retaining the not-yet-emitted structure needed to interpret later records
     * in blocks that remain live.
     */
    private void discardBufferedHistory() {
        ordinary.forEach(this::releaseRetained);
        ordinary.clear();
        structural.removeIf(record -> {
            if (isRequiredLiveStructure(record)) {
                return false;
            }
            releaseRetained(record);
            return true;
        });
        cancelIfEmpty();
        clearDropEvidence();
    }

    /**
     * Tests whether one un-emitted structural record is still needed by a live scope.
     *
     * @param record retained structural record
     *
     * @return whether later records can still depend on the record
     */
    private boolean isRequiredLiveStructure(final DiagRecord record) {
        return (
            (isOpening(record) || record.kind() == DiagRecordKind.CONTEXT_CHANGED)
            && livePaths.containsKey(record.scopeSequence())
        );
    }

    /**
     * Clears bounded-overflow counters independently from retained scope topology.
     */
    @SuppressWarnings("PMD.NullAssignment") // An empty gap has no occurrence time.
    private void clearDropEvidence() {
        droppedCount = 0;
        firstDroppedSequence = 0;
        firstDroppedAt = null;
        lastDroppedSequence = 0;
    }

    /**
     * Tracks an emitted opening only while later activity can still refer to a live block.
     *
     * @param record newly selected record
     */
    private void rememberOpening(final DiagRecord record) {
        if (isOpening(record) && livePaths.containsKey(record.scopeSequence())) {
            emittedBlocks.add(record.scopeSequence());
        }
    }

    /**
     * Distinguishes pinned topology records from bounded ordinary messages.
     *
     * @param record candidate record
     *
     * @return whether the record describes request or scope topology
     */
    private static boolean isStructural(final DiagRecord record) {
        return record.kind() != DiagRecordKind.MESSAGE && record.kind() != DiagRecordKind.BUFFER_GAP;
    }

    /**
     * Selects and marks the request/scope openings required to interpret one immediately delivered record.
     *
     * @param record record whose enclosing structure must be visible
     *
     * @return enclosing openings in creation order
     */
    private ArrayList<DiagRecord> requiredStructure(final DiagRecord record) {
        final ArrayList<DiagRecord> required = new ArrayList<>();
        final Set<Long> visibleScopes = scopeChain(record.scopeSequence());

        // Removing each emitted dependency keeps lookup work proportional to pending history, even in a long job.
        structural.removeIf(candidate -> {
            if (isDependency(candidate, record, visibleScopes)) {
                releaseRetained(candidate);
                required.add(candidate);
                rememberOpening(candidate);
                return true;
            }
            return false;
        });

        cancelIfEmpty();
        required.sort(Comparator.comparingLong(DiagRecord::sequence));
        return required;
    }

    /**
     * Selects only earlier openings and changes for the active request/scope path.
     *
     * @param candidate pending structural record
     * @param event record about to be delivered
     * @param visibleScopes active path of the event
     *
     * @return whether the candidate must precede the event
     */
    private static boolean isDependency(
        final DiagRecord candidate,
        final DiagRecord event,
        final Set<Long> visibleScopes
    ) {
        return (
            candidate.requestSequence() == event.requestSequence()
            && candidate.sequence() < event.sequence()
            && visibleScopes.contains(candidate.scopeSequence())
            && (isOpening(candidate) || candidate.kind() == DiagRecordKind.CONTEXT_CHANGED)
        );
    }

    /**
     * Returns the current scope coordinate and every outer scope coordinate.
     *
     * @param scopeSequence innermost scope coordinate, or zero
     *
     * @return inner-to-outer scope chain
     */
    private Set<Long> scopeChain(final long scopeSequence) {
        final HashSet<Long> result = new HashSet<>();
        final ScopePath current = livePaths.get(scopeSequence);
        if (scopeSequence != 0 && current == null) {
            throw new IllegalStateException("diagnostic scope is no longer active: " + scopeSequence);
        }
        for (ScopePath path = current; path != null; path = path.outer()) {
            result.add(path.sequence());
        }
        return result;
    }

    /**
     * Identifies records that establish a scope.
     *
     * @param record candidate structural record
     *
     * @return whether the record opens a block
     */
    private static boolean isOpening(final DiagRecord record) {
        return record.kind() == DiagRecordKind.SCOPE_OPENED;
    }

    /**
     * Identifies records that report a scope closing or failure.
     *
     * @param record candidate structural record
     *
     * @return whether the record closes a block
     */
    private static boolean isClosing(final DiagRecord record) {
        return record.kind() == DiagRecordKind.SCOPE_CLOSED || record.kind() == DiagRecordKind.SCOPE_FAILED;
    }

    /**
     * Rejects every operation after lifecycle completion, including late callback attachment.
     */
    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("diagnostic request is closed");
        }
    }
}
