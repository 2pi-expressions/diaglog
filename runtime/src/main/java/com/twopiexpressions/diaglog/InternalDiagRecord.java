// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.time.Instant;
import java.util.Objects;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Immutable diagnostic event delivered to a {@link DiagSink}.
 *
 * <p>The message is evaluated lazily, at most once, when {@link #message()} is first called. A supplier that closes
 * over mutable data must capture an immutable snapshot itself; delayed logging intentionally cannot guess how to
 * copy arbitrary application state.</p>
 */
@PackageAccess(reason = "Runtime collaborators construct this implementation behind its public contract.")
final class InternalDiagRecord implements DiagRecord {
    /**
     * Globally monotonic process-local sequence assigned when the event was created.
     */
    private final long sequence;

    /**
     * Wall-clock creation time used for operator display, not ordering.
     */
    private final Instant timestamp;

    /**
     * Identifier of the thread on which the event occurred.
     */
    private final long eventThreadId;

    /**
     * Name of the thread on which the event occurred.
     */
    private final String eventThreadName;

    /**
     * Optional application frame captured before processing can move to another thread.
     */
    private final @Nullable StackTraceElement producerFrame;

    /**
     * Category normally derived from a declaring class name.
     */
    private final DiagTextToken sourceCategory;

    /**
     * Event severity.
     */
    private final DiagLevel level;

    /**
     * Semantic event kind.
     */
    private final DiagRecordKind kind;

    /**
     * Request-open sequence, or zero for a record outside an explicit request.
     */
    private final long requestSequence;

    /**
     * Owning scope-open sequence, or zero for the request root/outside-request record.
     */
    private final long scopeSequence;

    /**
     * Outer scope-open sequence, or zero at the request root.
     */
    private final long outerScopeSequence;

    /**
     * Immutable context that existed at event creation time.
     */
    private final DiagContext context;

    /**
     * Context delta owned by this structural record; empty for ordinary records.
     */
    private final DiagContextChange contextChange;

    /**
     * Deferred message source retained until delivery.
     */
    private @Nullable Supplier<?> messageSupplier;

    /**
     * Optional throwable passed separately to the sink.
     */
    private final @Nullable Throwable throwable;

    /**
     * Cached evaluated message, or {@code null} before first evaluation.
     */
    private volatile @Nullable String evaluatedMessage;

    /**
     * Error manager in force for the record's block when it was created, which receives a failure to write it.
     */
    private final DiagErrorManager destinationErrors;

    /**
     * Optional timings installed by the history monitor on a close record before it can be delivered.
     */
    private @Nullable ScopeTiming completedScopeTiming;

    /**
     * Captures one event without evaluating its message.
     *
     * @param sequence monotonic sequence
     * @param timestamp creation time
     * @param category logging category
     * @param level event severity
     * @param kind semantic event kind
     * @param requestSequence request-open coordinate, or zero
     * @param scopeSequence owning scope coordinate, or zero
     * @param outerScopeSequence outer scope coordinate, or zero
     * @param context immutable event context
     * @param contextChange context delta owned by this record
     * @param callSite producer frame, when recorded
     * @param messageSupplier deferred message source
     * @param throwable optional failure
     * @param errorManager error manager in force for the record's block
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    InternalDiagRecord(
        final long sequence,
        final Instant timestamp,
        final DiagTextToken category,
        final DiagLevel level,
        final DiagRecordKind kind,
        final long requestSequence,
        final long scopeSequence,
        final long outerScopeSequence,
        final DiagContext context,
        final DiagContextChange contextChange,
        @Nullable final StackTraceElement callSite,
        final Supplier<?> messageSupplier,
        @Nullable final Throwable throwable,
        final DiagErrorManager errorManager
    ) {
        if (sequence <= 0) {
            throw new IllegalArgumentException("sequence must be positive");
        }
        this.sequence = sequence;
        this.timestamp = Objects.requireNonNull(timestamp, "timestamp");
        final Thread eventThread = Thread.currentThread();
        eventThreadId = eventThread.getId();
        eventThreadName = eventThread.getName();
        sourceCategory = Objects.requireNonNull(category, "category");
        if (category.value().isBlank()) {
            throw new IllegalArgumentException("category must not be blank");
        }
        this.level = Objects.requireNonNull(level, "level");
        this.kind = Objects.requireNonNull(kind, "kind");
        if (requestSequence < 0 || scopeSequence < 0 || outerScopeSequence < 0) {
            throw new IllegalArgumentException("request and scope coordinates must not be negative");
        }
        this.requestSequence = requestSequence;
        this.scopeSequence = scopeSequence;
        this.outerScopeSequence = outerScopeSequence;
        this.context = Objects.requireNonNull(context, "context");
        this.contextChange = Objects.requireNonNull(contextChange, "contextChange");
        this.producerFrame = callSite;
        this.messageSupplier = Objects.requireNonNull(messageSupplier, "messageSupplier");
        this.throwable = throwable;
        this.destinationErrors = Objects.requireNonNull(errorManager, "errorManager");
    }

    /**
     * Records a sample while the history still owns this undispatched closing record.
     *
     * @param timing measurements of the completed scope
     */
    @PackageAccess(reason = "BlockHistory adds timing evidence while closing and before releasing the record.")
    void completeScopeTiming(final ScopeTiming timing) {
        completedScopeTiming = timing;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public @Nullable ScopeTiming scopeTiming() {
        return completedScopeTiming;
    }

    /**
     * Returns the error manager that receives a failure to write this record.
     *
     * @return the error manager in force for the record's block when it was created
     */
    @PackageAccess(reason = "Delivery reports a failure to write this record to the error manager of its block.")
    DiagErrorManager errorManager() {
        return destinationErrors;
    }

    /**
     * Returns the order coordinate assigned when this record was created.
     *
     * @return globally monotonic process-local sequence
     */
    @Override
    public long sequence() {
        return sequence;
    }

    /**
     * Returns display time captured independently from the ordering coordinate.
     *
     * @return wall-clock event-creation time
     */
    @Override
    public Instant timestamp() {
        return timestamp;
    }

    /**
     * Returns the identifier of the thread that created this record.
     *
     * @return original event-thread identifier
     */
    @Override
    public long threadId() {
        return eventThreadId;
    }

    /**
     * Returns the name captured from the thread that created this record.
     *
     * @return original event-thread name
     */
    @Override
    public String threadName() {
        return eventThreadName;
    }

    /**
     * Returns the source category, which names the logger that a destination writes the record through.
     *
     * @return logging category
     */
    @Override
    public String category() {
        return sourceCategory.value();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DiagTextToken categoryToken() {
        return sourceCategory;
    }

    /**
     * Returns the selection and delivery severity.
     *
     * @return event severity
     */
    @Override
    public DiagLevel level() {
        return level;
    }

    /**
     * Returns whether this record is a message, boundary, context change, or gap.
     *
     * @return semantic event kind
     */
    @Override
    public DiagRecordKind kind() {
        return kind;
    }

    /**
     * Returns the request block to which the record belongs.
     *
     * @return request-open sequence, or zero outside an explicit request
     */
    @Override
    public long requestSequence() {
        return requestSequence;
    }

    /**
     * Returns the innermost scope block to which the record belongs.
     *
     * @return owning scope-open sequence, or zero at the request root
     */
    @Override
    public long scopeSequence() {
        return scopeSequence;
    }

    /**
     * Returns the immediately enclosing scope coordinate recorded for structural reconstruction.
     *
     * @return outer scope-open sequence, or zero at the request root
     */
    @Override
    public long outerScopeSequence() {
        return outerScopeSequence;
    }

    /**
     * Returns the complete immutable context snapshot shared by this block's records.
     *
     * @return immutable original-event context
     */
    @Override
    public DiagContext context() {
        return context;
    }

    /**
     * Returns only the additions, replacements, and removals introduced by this record.
     *
     * <p>Structural records own request/scope context transitions. An ordinary message may instead carry the
     * entry-local context accumulated by a context-bearing logger; that context applies to the record only and does
     * not mutate the surrounding request or scope.</p>
     *
     * @return context delta owned by the structural block or ordinary entry
     */
    @SuppressFBWarnings(
        value = "EI_EXPOSE_REP",
        justification = "DiagContextChange is an immutable published value."
    )
    @Override
    public DiagContextChange contextChange() {
        return contextChange;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public @Nullable StackTraceElement callSite() {
        return producerFrame;
    }

    /**
     * Evaluates and memoizes the message on first use.
     *
     * @return non-null diagnostic message
     */
    // Release the obsolete supplier and its captured references after rendering.
    @SuppressWarnings("PMD.NullAssignment")
    @Override
    public String message() {
        String local = evaluatedMessage;
        if (local == null) {
            synchronized (this) {
                local = evaluatedMessage;
                if (local == null) {
                    final Supplier<?> source = Objects.requireNonNull(messageSupplier, "message source");
                    local = DiagCallbackText.resolve(source);
                    // Sinks may retain this record. Its rendered value no longer needs the supplier's captured graph.
                    messageSupplier = null;
                    evaluatedMessage = local;
                }
            }
        }
        return local;
    }

    /**
     * Returns the failure object without rendering or copying its stack trace.
     *
     * @return optional throwable kept separate from message rendering
     */
    @SuppressFBWarnings(
        value = "EI_EXPOSE_REP",
        justification = "Failure identity and its original stack are part of the sink contract and cannot be copied."
    )
    @Override
    public @Nullable Throwable throwable() {
        return throwable;
    }

}
