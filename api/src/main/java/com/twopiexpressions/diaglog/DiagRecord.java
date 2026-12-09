// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Immutable diagnostic event delivered to a {@link DiagSink}.
 *
 * <p>The message is evaluated lazily, at most once, when {@link #message()} is first called. A supplier that closes
 * over mutable data must capture an immutable snapshot itself; delayed logging intentionally cannot guess how to
 * copy arbitrary application state.</p>
 */
public interface DiagRecord {
    /**
     * Returns the order coordinate assigned when this record was created.
     *
     * @return globally monotonic process-local sequence
     */
    long sequence();

    /**
     * Returns display time captured independently from the ordering coordinate.
     *
     * @return wall-clock event-creation time
     */
    Instant timestamp();

    /**
     * Returns the identifier of the thread that created this record.
     *
     * @return original event-thread identifier
     */
    long threadId();

    /**
     * Returns the name captured from the thread that created this record.
     *
     * @return original event-thread name
     */
    String threadName();

    /**
     * Returns the source category, which names the logger that a destination writes the record through.
     *
     * @return logging category
     */
    String category();

    /**
     * Returns a prepared category token for a shared text layout.
     *
     * @return category with its formatted representations
     */
    default DiagTextToken categoryToken() {
        return new DiagTextToken(category());
    }

    /**
     * Returns the selection and delivery severity.
     *
     * @return event severity
     */
    DiagLevel level();

    /**
     * Returns whether this record is a message, boundary, context change, or gap.
     *
     * @return semantic event kind
     */
    DiagRecordKind kind();

    /**
     * Returns the outermost block coordinate. The historical property name also identifies the outer lifetime in older
     * recordings.
     *
     * @return outermost block opening sequence, or zero outside a block
     */
    long requestSequence();

    /**
     * Returns the innermost scope block to which the record belongs.
     *
     * @return owning scope-open sequence, or zero outside a scope
     */
    long scopeSequence();

    /**
     * Returns the immediately enclosing scope coordinate recorded for structural reconstruction.
     *
     * @return enclosing scope-open sequence, or zero without an enclosing scope
     */
    long outerScopeSequence();

    /**
     * Returns the complete immutable context snapshot shared by this block's records.
     *
     * @return immutable original-event context
     */
    DiagContext context();

    /**
     * Returns only the additions, replacements, and removals introduced by this record.
     *
     * <p>Structural records own scope context transitions. An ordinary message may instead carry the
     * entry-local context accumulated by a context-bearing logger; that context applies to the record only and does
     * not mutate the surrounding scope.</p>
     *
     * @return context delta owned by the structural block or ordinary entry
     */
    DiagContextChange contextChange();

    /**
     * Evaluates and memoizes the message on first use.
     *
     * @return non-null diagnostic message
     */
    String message();

    /**
     * Returns the failure object without rendering or copying its stack trace.
     *
     * @return optional throwable kept separate from message rendering
     */
    @Nullable Throwable throwable();

    /**
     * Returns the application frame captured at submission when this manager enables stack inspection.
     *
     * @return producer call site, or null when capture is disabled or no application frame is available
     */
    default @Nullable StackTraceElement callSite() {
        return null;
    }

    /**
     * Supplies timing evidence when both the live profiler and boundary recording are enabled.
     *
     * @return measurements of this completed scope, or null when unavailable
     */
    default @Nullable ScopeTiming scopeTiming() {
        return null;
    }

    /**
     * Observed durations for one completed scope. Negative CPU times indicate unavailable samples.
     *
     * @param wallNanos total elapsed wall time
     * @param selfWallNanos elapsed wall time outside child intervals
     * @param cpuNanos total CPU time on the opening thread
     * @param selfCpuNanos CPU time on the opening thread outside its child scopes
     */
    record ScopeTiming(long wallNanos, long selfWallNanos, long cpuNanos, long selfCpuNanos) {
    }
}
