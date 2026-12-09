// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagRecordKind;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Native records with predictable clocks and provenance for inspection tests.
 */
final class InspectionFixture {
    /**
     * Keeps this fixture stateless.
     */
    private InspectionFixture() {
    }

    /**
     * Opens, closes or reports an event within an explicitly chosen lifetime.
     *
     * @param runtime original producer
     * @param sequence original and physical order within this fixture
     * @param request outermost scope, or zero when there is no scope
     * @param scope owning scope, or zero when there is no scope
     * @param kind native event kind
     * @param message recorded text
     *
     * @return immutable event
     */
    static DiagEvent event(
        final String runtime,
        final long sequence,
        final long request,
        final long scope,
        final DiagRecordKind kind,
        final String message
    ) {
        return new DiagEvent(
            DiagEvent.CURRENT_FORMAT,
            "fixture.jsonl",
            sequence,
            runtime,
            Instant.EPOCH.plusSeconds(sequence),
            sequence,
            sequence,
            "example.Test",
            DiagLevel.WARN,
            kind,
            1,
            "worker",
            request,
            scope,
            scope == request ? 0 : request,
            Map.of(),
            List.of(),
            null,
            message,
            null
        );
    }

    /**
     * Creates an ordinary event with no lifetime requirement.
     *
     * @param sequence occurrence order
     * @param message recorded text
     *
     * @return immutable event
     */
    static DiagEvent message(final long sequence, final String message) {
        return event("runtime", sequence, 0, 0, DiagRecordKind.MESSAGE, message);
    }
}
