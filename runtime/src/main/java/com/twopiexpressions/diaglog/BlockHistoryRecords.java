// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.time.Clock;
import java.time.Instant;
import java.util.function.LongSupplier;

/**
 * Creates the diagnostic evidence owned by retention rather than written by application code.
 *
 * @param nextSequence runtime-wide sequence allocator
 * @param clock clock for transitions with no existing application record
 */
@PackageAccess(reason = "BlockHistory chooses when to create evidence using the manager's runtime coordinates.")
record BlockHistoryRecords(LongSupplier nextSequence, Clock clock) {
    /**
     * Category for records produced by retention policy.
     */
    private static final DiagTextToken CATEGORY = new DiagTextToken("diaglog.buffer");

    /**
     * Captures an activation transition under the block it activated.
     *
     * @param root outermost block opening
     * @param scope activated block opening
     * @param outer enclosing opening, or zero for an outermost block
     * @param kind recorded transition kind
     * @param reason short description of the trigger
     * @param errorManager handling of a failed delivery
     *
     * @return marker with its own occurrence coordinates
     */
    @PackageAccess(reason = "BlockHistory captures the transition while holding its retention monitor.")
    DiagRecord activation(
        final long root,
        final long scope,
        final long outer,
        final DiagRecordKind kind,
        final String reason,
        final DiagErrorManager errorManager
    ) {
        return new InternalDiagRecord(
            nextSequence.getAsLong(),
            Instant.now(clock),
            CATEGORY,
            DiagLevel.TRACE,
            kind,
            root,
            scope,
            outer,
            DiagContext.empty(),
            DiagContextChange.empty(),
            null,
            () -> reason,
            null,
            errorManager
        );
    }

    /**
     * Records bounded loss at the first missing record's place in the original sequence.
     *
     * @param first first discarded original sequence
     * @param timestamp occurrence time at that sequence
     * @param root outermost block opening
     * @param rootContext context at the outermost opening
     * @param message short description of the discarded interval
     * @param errorManager handling of a failed delivery
     *
     * @return the gap observation
     */
    @PackageAccess(reason = "BlockHistory supplies the original coordinate retained in its eviction counters.")
    DiagRecord gap(
        final long first,
        final Instant timestamp,
        final long root,
        final DiagContext rootContext,
        final String message,
        final DiagErrorManager errorManager
    ) {
        return new InternalDiagRecord(
            first,
            timestamp,
            CATEGORY,
            DiagLevel.WARN,
            DiagRecordKind.BUFFER_GAP,
            root,
            root,
            0,
            rootContext,
            DiagContextChange.empty(),
            null,
            () -> message,
            null,
            errorManager
        );
    }
}
