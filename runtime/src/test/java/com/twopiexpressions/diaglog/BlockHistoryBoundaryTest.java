// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Exercises retention transitions with explicit record coordinates, independently of producer scheduling.
 */
final class BlockHistoryBoundaryTest {
    /**
     * Creates the fixture for JUnit.
     */
    BlockHistoryBoundaryTest() {
    }

    @Test
    void retainsTheScopeUntilItsFinalAttachmentDetaches() {
        final BlockHistory state = state(DiagLoggingConfiguration.defaults());
        state.scopeOpened(2, 0, 1);
        state.attach(2);
        state.attach(2);
        assertThrows(IllegalStateException.class, () -> state.detach(3), "the attachment must name its captured scope");
        state.detach(2);
        assertThrows(
            IllegalStateException.class,
            () -> state.closeScope(
                2, null, null, /* successful= */ false
            ),
            "the second attachment keeps it live"
        );
        state.detach(2);
        assertEquals(
            List.of(),
            state.closeScope(2, null, null, /* successful= */ false),
            "the final attachment releases the scope"
        );
        assertThrows(
            IllegalStateException.class,
            () -> state.closeScope(2, null, null, /* successful= */ false),
            "scope retirement is final"
        );
        assertThrows(IllegalStateException.class, () -> state.scopeDepth(2), "a retired scope has no inherited depth");
        assertThrows(IllegalStateException.class, () -> state.detach(0), "the remaining root binding cannot detach");
    }

    @Test
    void boundsTraversalIfAnInternalCallerSuppliesACycle() {
        final BlockHistory state = state(DiagLoggingConfiguration.defaults());
        state.scopeOpened(2, 2, 1);
        assertEquals(1, state.scopeDepth(2), "defensive traversal must not count the same coordinate twice");
        state.abandon();
    }

    @Test
    void closesAtAnErrorThresholdWithoutDeliveringGapWarnings() {
        final DiagLoggingConfiguration settings = (
            DiagLoggingConfiguration.builder()
            .maxBufferedRecords(1)
            .immediateThreshold(DiagLevelCriteria.OFF)
            .activationThreshold(DiagLevelCriteria.FATAL)
            .closePassthroughThreshold(DiagLevelCriteria.ERROR)
            .build()
        );
        final BlockHistory quiet = state(settings);
        addTwoMessages(quiet, DiagLevel.DEBUG);
        assertEquals(
            List.of(),
            quiet.closeScope(
                1, record(4, 1, 1, DiagRecordKind.SCOPE_CLOSED, DiagLevel.TRACE), null, /* successful= */ true
            ),
            "a gap below the close threshold cannot force delivery"
        );

        final BlockHistory qualified = state(settings);
        addTwoMessages(qualified, DiagLevel.ERROR);
        final List<DiagRecord> selected = qualified.closeScope(
            1, record(4, 1, 1, DiagRecordKind.SCOPE_CLOSED, DiagLevel.TRACE), null, /* successful= */ true
        );
        assertEquals(
            List.of(DiagRecordKind.SCOPE_OPENED, DiagRecordKind.MESSAGE, DiagRecordKind.SCOPE_CLOSED),
            selected.stream().map(DiagRecord::kind).toList(),
            "selected errors require the envelope and do not turn the gap warning into topology"
        );
    }

    @Test
    void laterEvictionsCanMoveTheGapToAnEarlierSequence() {
        final BlockHistory state = state(DiagLoggingConfiguration.builder().maxBufferedRecords(1).build());
        state.accept(record(10, 1, 0, DiagRecordKind.MESSAGE, DiagLevel.DEBUG));
        state.accept(record(4, 1, 0, DiagRecordKind.MESSAGE, DiagLevel.DEBUG));
        state.accept(record(9, 1, 0, DiagRecordKind.MESSAGE, DiagLevel.DEBUG));
        final List<DiagRecord> selected = state.flush();
        final DiagRecord gap = selected.getFirst();
        assertEquals(4L, gap.sequence(), "the envelope must begin at the earliest evicted event");
        assertEquals(Instant.ofEpochSecond(4), gap.timestamp(), "gap time must come from that event");
        assertEquals(
            "retention dropped 2 record(s), sequences 4 through 10",
            gap.message(),
            "the gap must keep the actual range and count independently"
        );
        assertEquals(9L, selected.getLast().sequence(), "the latest accepted message remains");
    }

    @Test
    void selectsOnlyEarlierOpeningsAndChangesOnTheVisibleRequestPath() {
        final BlockHistory state = state(
            DiagLoggingConfiguration.builder().activationThreshold(DiagLevelCriteria.OFF).build()
        );
        state.scopeOpened(1, 0, 1);
        state.scopeOpened(2, 0, 1);
        state.scopeOpened(3, 1, 2);
        state.scopeOpened(4, 1, 2);
        state.accept(record(1, 1, 1, DiagRecordKind.SCOPE_OPENED, DiagLevel.TRACE));
        state.accept(record(2, 2, 2, DiagRecordKind.SCOPE_OPENED, DiagLevel.TRACE));
        state.accept(record(3, 1, 3, DiagRecordKind.SCOPE_OPENED, DiagLevel.TRACE));
        state.accept(record(4, 1, 4, DiagRecordKind.SCOPE_OPENED, DiagLevel.TRACE));
        state.accept(record(5, 1, 3, DiagRecordKind.SCOPE_FAILED, DiagLevel.ERROR));
        state.accept(record(7, 1, 3, DiagRecordKind.CONTEXT_CHANGED, DiagLevel.TRACE));
        final List<DiagRecord> selected = state.accept(record(6, 1, 3, DiagRecordKind.MESSAGE, DiagLevel.INFO));
        assertEquals(
            List.of(1L, 3L, 6L),
            selected.stream().map(DiagRecord::sequence).toList(),
            "the earlier opening on the visible scope path is the sole scope prerequisite"
        );
        assertEquals(
            List.of(2L, 4L, 5L, 7L),
            state.flush().stream().map(DiagRecord::sequence).toList(),
            "selection leaves unrelated, closing and later records in retention"
        );
        state.abandon();
    }

    @Test
    void acceptsAnExceptionalEndImmediatelyForAnAlreadyVisibleScope() {
        final BlockHistory state = state(
            DiagLoggingConfiguration.builder().activationThreshold(DiagLevelCriteria.OFF).build()
        );
        state.scopeOpened(2, 0, 1);
        state.accept(record(2, 1, 2, DiagRecordKind.SCOPE_OPENED, DiagLevel.TRACE));
        state.flush();
        final DiagRecord failure = record(3, 1, 2, DiagRecordKind.SCOPE_FAILED, DiagLevel.ERROR);
        assertEquals(
            List.of(failure), state.accept(failure), "the failure must close the visible envelope immediately"
        );
        state.closeScope(2, null, null, /* successful= */ false);
    }

    /**
     * Sets up a request that has overflowed with only the supplied level retained.
     * @param state request state under test
     * @param level severity of the last message
     */
    private static void addTwoMessages(final BlockHistory state, final DiagLevel level) {
        state.scopeOpened(1, 0, 1);
        state.accept(record(1, 1, 1, DiagRecordKind.SCOPE_OPENED, DiagLevel.TRACE));
        state.accept(record(2, 1, 1, DiagRecordKind.MESSAGE, DiagLevel.DEBUG));
        state.accept(record(3, 1, 1, DiagRecordKind.MESSAGE, level));
    }

    /**
     * Creates a request with independent capacity and an empty context.
     * @param settings configured retention policy
     *
     * @return request state for the test
     */
    private static BlockHistory state(final DiagLoggingConfiguration settings) {
        return new BlockHistory(
            new BlockHistoryRecords(() -> 100L, Clock.systemUTC()),
            DiagContext.empty(),
            settings,
            _ -> {
            // Selection is exercised through the records returned by the synchronous transition.
            },
            new RetentionBudget()
        );
    }

    /**
     * Supplies a record with an explicit order and topology for the state machine.
     * @param sequence record order coordinate
     * @param request root block coordinate
     * @param scope enclosing scope coordinate
     * @param kind structural or message kind
     * @param level selection level
     *
     * @return record with a corresponding test timestamp
     */
    private static DiagRecord record(
        final long sequence, final long request, final long scope, final DiagRecordKind kind, final DiagLevel level
    ) {
        return new InternalDiagRecord(
            sequence,
            Instant.ofEpochSecond(sequence),
            new DiagTextToken("retention.fixture"),
            level,
            kind,
            request,
            scope,
            0,
            DiagContext.empty(),
            DiagContextChange.empty(),
            null,
            () -> "retained",
            null,
            DiagErrorManager.reportingFirstFailure()
        );
    }
}
