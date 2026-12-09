// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static com.twopiexpressions.diaglog.inspection.InspectionFixture.event;
import static com.twopiexpressions.diaglog.inspection.InspectionFixture.message;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagLevelCriteria;
import com.twopiexpressions.diaglog.DiagRecordKind;
import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Exercises time bounds, scope ancestry, and output failure at the public query boundary.
 */
final class QueryBoundariesTest {
    /**
     * Runtime used by the recorded scope fixtures.
     */
    private static final String RUNTIME = "producer";

    /**
     * Creates the fixture for JUnit.
     */
    QueryBoundariesTest() {
        super();
    }

    @Test
    void selectsAnInclusiveStartAndExclusiveEnd() {
        final List<DiagEvent> events = List.of(message(1, "prior"), message(2, "start"), message(3, "end"));
        final Instant start = events.get(1).getTimestamp();
        final Instant end = events.getLast().getTimestamp();
        final Pattern category = Pattern.compile("^example\\.Test$");
        final DiagQuery bounded = new DiagQuery(start, end, DiagLevelCriteria.WARN, category, null, Map.of());
        assertEquals(List.of(events.get(1)), bounded.select(events), "only the inclusive boundary matches");

        final DiagQuery lowerOnly = new DiagQuery(start, null, null, null, null, Map.of());
        assertEquals(events.subList(1, 3), lowerOnly.select(events), "the upper bound may be absent");
        final DiagQuery upperOnly = new DiagQuery(null, end, null, Pattern.compile("^different"), null, Map.of());
        assertTrue(upperOnly.select(events).isEmpty(), "a mismatched category excludes events within the time range");
        assertEquals(events, DiagQuery.all().select(events), "unrestricted selection preserves all valid rows");
    }

    @Test
    void rejectsEqualAndReversedTimeBounds() {
        final Instant start = Instant.EPOCH;
        final Instant end = start.plusSeconds(1);
        assertThrows(
            IllegalArgumentException.class,
            () -> new DiagQuery(start, start, null, null, null, Map.of()),
            "equal boundaries cannot describe a nonempty interval"
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> new DiagQuery(end, start, null, null, null, Map.of()),
            "reversed boundaries cannot describe a nonempty interval"
        );
    }

    @Test
    void canSelectNamedScopeWithOrWithoutRelativeMarkers() {
        final DiagEvent open = event(RUNTIME, 1, 0, 1, DiagRecordKind.SCOPE_OPENED, "scope opened: transfer");
        final DiagEvent start = event(RUNTIME, 2, 0, 1, DiagRecordKind.MESSAGE, "start");
        final DiagEvent first = event(RUNTIME, 3, 0, 1, DiagRecordKind.MESSAGE, "first attempt");
        final DiagEvent end = event(RUNTIME, 4, 0, 1, DiagRecordKind.MESSAGE, "end");
        final DiagEvent outside = event(RUNTIME, 5, 0, 1, DiagRecordKind.MESSAGE, "between attempts");
        final DiagEvent again = event(RUNTIME, 6, 0, 1, DiagRecordKind.MESSAGE, start.getMessage());
        final DiagEvent second = event(RUNTIME, 7, 0, 1, DiagRecordKind.MESSAGE, "second attempt");
        final DiagEvent finished = event(RUNTIME, 8, 0, 1, DiagRecordKind.MESSAGE, end.getMessage());
        final List<DiagEvent> records = List.of(open, start, first, end, outside, again, second, finished);
        final DiagQuery query = DiagQuery.all();

        assertEquals(records, query.select(records, "transfer", null, null), "a named scope needs no markers");
        assertEquals(
            List.of(first, second),
            query.select(records, "transfer", start.getMessage(), end.getMessage()),
            "the marker rows and the gap between two intervals are excluded"
        );
    }

    @Test
    void refusesRelativeCriteriaForProviderOnlyInput(@TempDir final Path directory) throws IOException {
        final Path provider = Files.writeString(
            directory.resolve("provider.log"), "Nov 25, 2026 6:15:01 PM example.Test start\nINFO: begin\n"
        );
        final DiagEvent[] rows = new DiagEvent[1];
        DiagInputs.read(List.of(provider), row -> rows[0] = row, ZoneOffset.UTC);
        final DiagInspectionException refusal = assertThrows(
            DiagInspectionException.class,
            () -> DiagQuery.all().select(List.of(rows[0]), "transfer", null, null)
        );
        assertTrue(refusal.getMessage().contains(provider + ":1"), "a refusal must cite the physical observation");
    }

    @Test
    void streamingWriteFailureKeepsTheUnderlyingIoCause(@TempDir final Path directory) throws IOException {
        final Path input = Files.writeString(
            directory.resolve("native.log"), DiagEventCodec.writeJsonLine(message(1, "selected"))
        );
        try (Writer destination = new FailedWrite()) {
            final IOException failure = assertThrows(
                IOException.class,
                () -> DiagQuery.all().writeStreamingJsonLines(
                    List.of(input), Duration.ZERO, 4096, ZoneOffset.UTC, destination
                )
            );
            assertTrue(
                failure.getMessage().contains("cannot write streaming results"), "the failure needs operation context"
            );
            assertEquals(
                "destination unavailable", failure.getCause().getCause().getMessage(), "preserve the I/O cause"
            );
        }
    }

    /**
     * Keeps the original zone-only streaming API usable with the extended provider input path.
     *
     * @param directory isolated recording directory
     *
     * @throws IOException when writing or reading the fixture fails
     */
    @Test
    void streamsUsingTheExistingZoneOnlyOverload(@TempDir final Path directory) throws IOException {
        final Path input = Files.writeString(
            directory.resolve("provider.log"), "2026-12-05 12:00:00,020 [worker] WARN example.Loader - retrying\n"
        );
        try (StringWriter destination = new StringWriter()) {
            DiagQuery.all().writeStreamingJsonLines(List.of(input), Duration.ZERO, 4096, ZoneOffset.UTC, destination);
            assertEquals(
                "retrying",
                DiagEventCodec.readJsonLine(destination.toString().stripTrailing()).getMessage(),
                "the zone-only entry point reads dated provider text"
            );
        }
    }

    @Test
    void contextReplayRejectsUnopenedScopes() {
        final DiagEvent orphan = event(RUNTIME, 5, 1, 3, DiagRecordKind.MESSAGE, "not reconstructable");
        final DiagInspectionException failure = assertThrows(
            DiagInspectionException.class, () -> DiagQuery.all().select(List.of(orphan))
        );
        assertTrue(failure.getMessage().contains(RUNTIME + "/3"), "the missing opening must be named");
    }

    @Test
    void causeBearingInspectionFailureRetainsItsCause() {
        final IOException cause = new IOException("original issue");
        final DiagInspectionException failure = new DiagInspectionException("cannot inspect", cause);
        assertEquals("cannot inspect", failure.getMessage(), "the caller's diagnostic is preserved");
        assertSame(cause, failure.getCause(), "the original error remains navigable");
    }

    /**
     * Writer whose first actual write fails, independent of buffer sizes and operating-system pipes.
     */
    private static final class FailedWrite extends Writer {
        /**
         * Creates the failure fixture.
         */
        private FailedWrite() {
            super();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void write(final char[] value, final int offset, final int length) throws IOException {
            throw new IOException("destination unavailable");
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void flush() {
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() {
        }
    }
}
