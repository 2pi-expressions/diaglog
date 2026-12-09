// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertNull;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Exercises the SPI contract used by producers that supply their own record.
 */
final class ExternalRecordContractTest {
    /**
     * Creates the fixture for JUnit.
     */
    ExternalRecordContractTest() {
    }

    @Test
    void recordCanInheritTheDefaultCallSite() {
        final DiagRecord record = new ExternalRecord(
            1,
            Instant.EPOCH,
            1,
            "worker",
            "external",
            DiagLevel.INFO,
            DiagRecordKind.MESSAGE,
            0,
            0,
            0,
            DiagContext.empty(),
            DiagContextChange.empty(),
            "message",
            null
        );
        assertNull(record.callSite(), "external record implementations can leave the coordinate absent");
    }

    /**
     * Carries the record coordinates required before the optional call-site accessor was added.
     *
     * @param sequence original order
     * @param timestamp original time
     * @param threadId producer identifier
     * @param threadName producer name
     * @param category source category
     * @param level severity
     * @param kind semantic record kind
     * @param requestSequence owning request
     * @param scopeSequence innermost scope
     * @param outerScopeSequence enclosing scope
     * @param context effective context
     * @param contextChange entry-local change
     * @param message original content
     * @param throwable optional exception
     */
    @SuppressFBWarnings(
        value = "EI_EXPOSE_REP",
        justification = "The record SPI exposes immutable context changes and the original Throwable by design."
    )
    private record ExternalRecord(
        long sequence,
        Instant timestamp,
        long threadId,
        String threadName,
        String category,
        DiagLevel level,
        DiagRecordKind kind,
        long requestSequence,
        long scopeSequence,
        long outerScopeSequence,
        DiagContext context,
        DiagContextChange contextChange,
        String message,
        @Nullable Throwable throwable
    ) implements DiagRecord {
        // Inherits the public SPI default for the optional call site.
    }
}
