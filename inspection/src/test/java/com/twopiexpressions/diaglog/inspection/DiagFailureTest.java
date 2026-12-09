// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/**
 * Exercises exception graphs that can occur when errors are wrapped and shared by multiple operations.
 */
final class DiagFailureTest {
    /**
     * Creates the test fixture used by JUnit.
     */
    DiagFailureTest() {
    }

    @Test
    void retainsCauseAndSuppressedOrderWithoutRecursingThroughRepeatedFailures() {
        final IllegalStateException failure = new IllegalStateException("operation failed");
        final IllegalArgumentException cause = new IllegalArgumentException("original cause");
        final UnsupportedOperationException cleanup = new UnsupportedOperationException("cleanup");
        failure.initCause(cause);
        cause.initCause(failure);
        failure.addSuppressed(cleanup);
        failure.addSuppressed(cause);
        final DiagFailure captured = DiagFailure.capture(failure);
        final DiagFailure capturedCause = Objects.requireNonNull(captured.getCause());

        assertEquals(failure.getClass().getName(), captured.getType(), "the original failure type must survive");
        assertEquals(cause.getMessage(), capturedCause.getMessage(), "the first cause must carry its original detail");
        assertEquals(
            "diaglog.RepeatedFailure",
            Objects.requireNonNull(capturedCause.getCause()).getType(),
            "a causal cycle must terminate with a marker"
        );
        assertEquals(
            List.of(cleanup.getClass().getName(), "diaglog.RepeatedFailure"),
            captured.getSuppressed().stream().map(DiagFailure::getType).toList(),
            "suppressed failures must preserve order and recognize repeated references"
        );
    }

    @Test
    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops") // Distinct exception identities exercise the graph cap.
    void boundsFramesAndSuppressedFailuresWithExplicitEvidence() {
        final IllegalStateException failure = new IllegalStateException("operation fanout");
        final StackTraceElement[] frames = new StackTraceElement[1000];
        Arrays.fill(frames, new StackTraceElement("Sample", "dispatch", "Sample.java", 7));
        failure.setStackTrace(frames);
        for (int index = 0; index < 100; index++) {
            failure.addSuppressed(new IllegalArgumentException(Integer.toString(index)));
        }
        final DiagFailure captured = DiagFailure.capture(failure);
        assertTrue(captured.getStack().size() < frames.length, "the frame budget must bound output size");
        assertEquals(frames[0].toString(), captured.getStack().getFirst(), "the first frame must survive");
        assertTrue(captured.getStack().getLast().endsWith("frames omitted"), "frame truncation must be explicit");
        assertTrue(captured.getSuppressed().size() < 100, "the graph budget must restrict wide exception fanout");
        assertEquals(
            "diaglog.OmittedFailure",
            captured.getSuppressed().getLast().getType(),
            "failure truncation must be explicit"
        );
    }

    @Test
    void repeatedLinksCannotBypassTheSuppressionLimit() {
        final IllegalStateException failure = new IllegalStateException("multiple completions");
        final IllegalArgumentException shared = new IllegalArgumentException("same original failure");
        for (int index = 0; index < 100; index++) {
            failure.addSuppressed(shared);
        }
        final List<DiagFailure> suppressed = DiagFailure.capture(failure).getSuppressed();
        assertTrue(suppressed.size() < 100, "repeated references must still consume the per-failure link budget");
        assertEquals(shared.getMessage(), suppressed.getFirst().getMessage(), "the first reference stays meaningful");
        assertEquals("diaglog.OmittedFailure", suppressed.getLast().getType(), "the omitted links must be signalled");
    }

    @Test
    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops") // Each level requires a distinct wrapper.
    void boundsTheCausalPathIndependentlyOfTheTotalNumberOfFailures() {
        RuntimeException failure = new IllegalStateException("first failure");
        for (int index = 0; index < 32; index++) {
            failure = new IllegalArgumentException("wrapper", failure);
        }
        DiagFailure terminal = DiagFailure.capture(failure);
        int depth = 0;
        while (terminal.getCause() != null) {
            terminal = Objects.requireNonNull(terminal.getCause());
            depth++;
        }
        assertTrue(depth < 32, "capture must stop a deep causal path before exhausting the total node budget");
        assertEquals("diaglog.OmittedFailure", terminal.getType(), "the truncated causal link must be explicit");
    }
}
