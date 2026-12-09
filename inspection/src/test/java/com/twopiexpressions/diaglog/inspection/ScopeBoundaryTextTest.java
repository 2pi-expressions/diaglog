// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagRecordKind;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Checks that a quiet scope's selected boundary level survives compact recording and inspection.
 */
final class ScopeBoundaryTextTest {
    /**
     * Creates the JUnit fixture.
     */
    ScopeBoundaryTextTest() {
    }

    /**
     * Profiles an explicitly leveled scope with no delivered body messages.
     *
     * @param directory temporary recording location
     *
     * @throws IOException if the recording cannot be written or read
     */
    @Test
    void preservesRequestedBoundaryLevelsAndProfileCoordinates(@TempDir final Path directory) throws IOException {
        final Path file = directory.resolve("quiet.log");
        final Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        try (
            TextDiagSink sink = new TextDiagSink(
                Files.newBufferedWriter(file), "quiet-run", DiagTextLayout.defaults(), /* closeWriter= */ true
            )
        ) {
            final DiagLogger log = (
                DiagLogManager.create(DiagLoggingConfiguration.defaults(), sink, clock).logger(getClass())
            );
            log.loggedDebug("quiet", () -> log.trace("buffered"));
        }

        final List<DiagEvent> events = DiagInputs.readOrdered(
            List.of(file), ZoneOffset.UTC, Duration.ZERO, 1024 * 1024
        );
        assertEquals(
            List.of(DiagLevel.DEBUG, DiagLevel.DEBUG),
            events.stream().map(DiagEvent::getLevel).toList(),
            "both boundary levels survive compact recording"
        );
        assertEquals(
            List.of(DiagRecordKind.SCOPE_OPENED, DiagRecordKind.SCOPE_CLOSED),
            events.stream().map(DiagEvent::getKind).toList(),
            "the quiet body contributes only its boundaries"
        );
        assertEquals(
            events.getFirst().getScopeSequence(),
            events.getLast().getScopeSequence(),
            "the close refers to the recorded opening"
        );
        assertTrue(
            DiagScopeProfile.summarize(events).contains("quiet\t1\t1\t0\t1\t0\t"),
            "the two records describe one timed invocation"
        );
    }
}
