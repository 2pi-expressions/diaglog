// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.twopiexpressions.diaglog.DiagLevel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Verifies inspection of JUL provider recordings using local fixtures.
 */
final class JulInspectionTest {
    /**
     * Isolated original provider recordings.
     */
    @TempDir
    private Path directory;

    /**
     * Creates one case instance for the runner.
     */
    JulInspectionTest() {
        // JUnit assigns the fixture directory.
    }

    /**
     * Restores delayed observations using occurrence coordinates and retains source positions.
     *
     * @throws IOException when the fixture cannot be written, read, or round-tripped
     */
    @Test
    void reordersForwardedEventsAndRetainsTraceText() throws IOException {
        final Path recording = Files.writeString(
            directory.resolve("engine.log"),

            "Nov 25, 2026 6:15:01 PM example.Pool start\n"
            + "INFO: Starting development pool\n"
            + "Nov 25, 2026 6:15:11 PM com.twopiexpressions.diaglog.internal.Slf4jDiagSink write\n"
            + "SEVERE: diaglog.timestamp=2026-11-25T23:15:11.500Z diaglog.sequence=3 "
            + "diaglog.level=FATAL diaglog.kind=MESSAGE denied\n"
            + "example.RequestException: no admission\n"
            + "\tat example.Engine.check(Engine.java:12)\n"
            + "Nov 25, 2026 6:15:11 PM com.twopiexpressions.diaglog.Slf4jDiagSink write\n"
            + "FINE: diaglog.timestamp=2026-11-25T23:15:11.500Z diaglog.sequence=2 "
            + "diaglog.level=DEBUG diaglog.kind=MESSAGE earlier\n"
        );
        final List<DiagEvent> physical = new ArrayList<>();
        DiagInputs.read(List.of(recording), physical::add, ZoneId.of("America/Toronto"));
        final List<DiagEvent> ordered = DiagReorderer.reorder(physical, Duration.ofSeconds(30), 65_536);

        assertEquals(
            List.of(1L, 7L, 3L),
            ordered.stream().map(DiagEvent::getSourceLine).toList(),
            "the delayed event must move ahead of the refusal and keep its physical source line"
        );
        assertEquals(
            Instant.parse("2026-11-25T23:15:01Z"),
            ordered.getFirst().getTimestamp(),
            "delivery time must use the recording host's zone"
        );
        assertEquals(DiagEventBasis.JUL_DELIVERY, ordered.getFirst().getBasis(), "the pool has no original time");
        final DiagEvent failure = ordered.getLast();
        assertEquals(DiagEventBasis.JUL_OCCURRENCE, failure.getBasis(), "the sink supplies original coordinates");
        assertEquals(DiagLevel.FATAL, failure.getLevel(), "the recorded fatal level must survive JUL SEVERE");
        assertTrue(
            failure.getMessage().contains("example.RequestException: no admission"),
            "the stack trace must stay with the failure"
        );
        final DiagEvent restored = DiagEventCodec.readJsonLine(DiagEventCodec.writeJsonLine(failure));
        assertEquals(failure.getBasis(), restored.getBasis(), "JSON export must preserve the available evidence");
        assertEquals(recording.toString(), restored.getSource(), "JSON export must preserve source provenance");
    }

    /**
     * Retains raw JUL finer-level distinctions and reads exact severities from forwarded records.
     *
     * @throws IOException when the fixture cannot be written or read
     */
    @Test
    void preservesConcreteLevelsThroughJulAndNativeJson() throws IOException {
        final String header = "Nov 25, 2026 6:15:01 PM example.Engine run\n";
        final Path recording = Files.writeString(
            directory.resolve("severity.log"),

            header + "FINEST: detail\n"
            + header + "FINER: trace\n"
            + header + "FINE: debug\n"
            + header + "CONFIG: configuration\n"
            + "Nov 25, 2026 6:15:01 PM com.twopiexpressions.diaglog.Slf4jDiagSink write\n"
            + "INFO: diaglog.timestamp=2026-11-25T23:15:01Z diaglog.sequence=5 "
            + "diaglog.level=CONFIG diaglog.kind=MESSAGE forwarded configuration\n"
        );
        final List<DiagEvent> events = new ArrayList<>();
        DiagInputs.read(List.of(recording), events::add, ZoneId.of("UTC"));
        assertEquals(
            List.of(DiagLevel.FINEST, DiagLevel.TRACE, DiagLevel.DEBUG, DiagLevel.CONFIG, DiagLevel.CONFIG),
            events.stream().map(DiagEvent::getLevel).toList(),
            "provider and original DiagLog levels must both be interpreted accurately"
        );
        for (final DiagEvent event : events) {
            assertEquals(
                event.getLevel(),
                DiagEventCodec.readJsonLine(DiagEventCodec.writeJsonLine(event)).getLevel(),
                "native JSON must preserve exact level for " + event.getMessage()
            );
        }
    }

    /**
     * Reports an incomplete provider record at its original header line.
     *
     * @throws IOException when the fixture cannot be written
     */
    @Test
    void rejectsTruncatedHeader() throws IOException {
        final Path recording = Files.writeString(
            directory.resolve("truncated.log"), "\nNov 25, 2026 6:15:11 PM example.Engine start\n"
        );
        final IOException failure = assertThrows(
            IOException.class, () -> DiagInputs.read(List.of(recording), event -> fail("Unexpected event"))
        );
        assertTrue(failure.getMessage().contains(recording + ":2"), "diagnostics point to the stranded header");
    }

    /**
     * Requires a known offset for delivery timestamps in a daylight-saving overlap.
     *
     * @throws IOException when the fixture cannot be written
     */
    @Test
    void refusesAmbiguousDeliveryTime() throws IOException {
        final Path recording = Files.writeString(
            directory.resolve("overlap.log"),
            "Nov 1, 2026 1:15:01 AM example.Engine start\nINFO: Delivery time has no offset\n"
        );
        final IOException failure = assertThrows(
            IOException.class,
            () -> DiagInputs.read(
                List.of(recording), event -> fail("Unexpected event"), ZoneId.of("America/Toronto")
            ),
            "the hour occurs twice in the recording zone"
        );
        assertTrue(failure.getMessage().contains("--input-zone"), "the error should explain how to supply the offset");
    }

    @ParameterizedTest
    @ValueSource(strings = { "BOGUS: unrecognized", "continuation instead of severity" })
    void rejectsInvalidSeverity(final String severity) throws IOException {
        final Path input = Files.writeString(
            directory.resolve("severity.log"), "Nov 25, 2026 6:15:01 PM example.Test start\n" + severity
        );
        final IOException failure = assertThrows(
            IOException.class,
            () -> DiagInputs.read(
                List.of(input), _ -> fail("invalid severity must not be delivered")
            )
        );
        assertTrue(failure.getMessage().contains(input + ":1"), "the severity error references the entry header");
    }

    @Test
    void rejectsRecordThatExceedsItsAssembledMessageBudget() throws IOException {
        final Path input = Files.writeString(
            directory.resolve("large.log"),

            "Nov 25, 2026 6:15:01 PM example.Test start\nINFO: " + "a".repeat(600_000)
            + '\n' + "b".repeat(500_000)
        );
        final IOException failure = assertThrows(
            IOException.class, () -> DiagInputs.read(List.of(input), _ -> fail("no oversized entry may escape"))
        );
        assertTrue(failure.getMessage().contains("JUL record exceeds"), "limit should identify the current record");
        assertTrue(failure.getMessage().contains(input + ":1"), "the rejected record should cite its own header");
    }

    @Test
    void usesDeliveryCoordinatesWhenTheBridgeHasNoOccurrencePrefix() throws IOException {
        final Path input = Files.writeString(
            directory.resolve("bridge.log"),

            "Nov 25, 2026 6:15:01 PM com.twopiexpressions.diaglog.internal.Slf4jDiagSink write\n"
            + "WARNING: delivered without an original sequence\n"
        );
        final List<DiagEvent> events = new ArrayList<>();
        DiagInputs.read(List.of(input), events::add, ZoneOffset.UTC);
        final DiagEvent event = events.getFirst();
        assertEquals(DiagEventBasis.JUL_DELIVERY, event.getBasis(), "the category alone cannot establish occurrence");
        assertEquals(1L, event.getSequence(), "file-local order is the only recorded sequence");
        assertEquals(DiagLevel.WARN, event.getLevel(), "use the provider level when there is no DiagLog level");
    }

    /**
     * Recognizes the default and SLF4J module destinations as DiagLog's sources, as for the names the SLF4J
     * destination had inside the runtime.
     *
     * @throws IOException when the fixture cannot be written or read
     */
    @Test
    void recognizesTheDefaultAndSlf4jModuleDestinations() throws IOException {
        final Path input = Files.writeString(
            directory.resolve("module.log"),

            "2026-11-30T10:00:01Z com.twopiexpressions.diaglog.slf4j.Slf4jDiagSink lambda$write$0\n"
            + "INFO: diaglog.timestamp=2026-11-30T10:00:00.500Z diaglog.sequence=7 "
            + "diaglog.level=CONFIG diaglog.kind=MESSAGE configured\n"
            + "2026-11-30T10:00:02Z com.twopiexpressions.diaglog.PlatformDiagSink lambda$write$0\n"
            + "FINER: diaglog.timestamp=2026-11-30T10:00:00.250Z diaglog.sequence=6 "
            + "diaglog.level=FINEST diaglog.kind=MESSAGE probed\n"
        );
        final List<DiagEvent> events = new ArrayList<>();
        DiagInputs.read(List.of(input), events::add, ZoneOffset.UTC);
        for (final DiagEvent event : events) {
            assertEquals(DiagEventBasis.JUL_OCCURRENCE, event.getBasis(), "the destination supplies occurrence time");
        }
        assertEquals(List.of(7L, 6L), events.stream().map(DiagEvent::getSequence).toList(), "original sequences");
        assertEquals(
            List.of(DiagLevel.CONFIG, DiagLevel.FINEST),
            events.stream().map(DiagEvent::getLevel).toList(),
            "the DiagLog level replaces JUL's coarser level"
        );
    }

    /**
     * Reads the ISO 8601 UTC header that DiagLog's JUL console formatter writes, independently of the reader's zone,
     * alongside the English header in the same recording.
     *
     * @throws IOException when the fixture cannot be written or read
     */
    @Test
    void readsIsoUtcHeadersWithoutAZoneAssumption() throws IOException {
        final Path input = Files.writeString(
            directory.resolve("normalized.log"),

            "2026-11-27T20:42:09.771103358Z com.zaxxer.hikari.HikariDataSource <init>\n"
            + "INFO: example-pool - Starting...\n"
            + "2026-11-27T20:42:10Z com.twopiexpressions.diaglog.Slf4jDiagSink lambda$write$0\n"
            + "INFO: diaglog.timestamp=2026-11-27T20:42:09.900Z diaglog.sequence=4 "
            + "diaglog.level=INFO diaglog.kind=MESSAGE started application\n"
            + "Nov 27, 2026 3:42:11 PM example.Legacy start\n"
            + "INFO: an older header in the same file\n"
        );
        final List<DiagEvent> events = new ArrayList<>();
        DiagInputs.read(List.of(input), events::add, ZoneId.of("America/New_York"));

        assertEquals(3, events.size(), "both header forms delimit records");
        assertEquals(
            Instant.parse("2026-11-27T20:42:09.771103358Z"),
            events.getFirst().getTimestamp(),
            "the ISO header is already UTC at full precision"
        );
        assertEquals(
            DiagEventBasis.JUL_DELIVERY, events.getFirst().getBasis(), "a library event has only delivery time"
        );
        assertEquals(
            "com.zaxxer.hikari.HikariDataSource", events.getFirst().getCategory(), "the header names the source"
        );
        assertEquals(
            DiagEventBasis.JUL_OCCURRENCE, events.get(1).getBasis(), "the sink still supplies occurrence time"
        );
        assertEquals(Instant.parse("2026-11-27T20:42:09.900Z"), events.get(1).getTimestamp(), "occurrence wins");
        assertEquals(
            Instant.parse("2026-11-27T20:42:11Z"), events.getLast().getTimestamp(), "the English header keeps its zone"
        );

        final List<DiagEvent> elsewhere = new ArrayList<>();
        DiagInputs.read(List.of(input), elsewhere::add, ZoneId.of("Asia/Tokyo"));
        assertEquals(
            events.getFirst().getTimestamp(),
            elsewhere.getFirst().getTimestamp(),
            "an ISO header does not depend on the reader's zone"
        );
    }

    @Test
    void refusesNonexistentLocalDeliveryTime() throws IOException {
        final Path input = Files.writeString(
            directory.resolve("spring.log"), "Mar 8, 2026 2:15:01 AM example.Test start\nINFO: missing hour\n"
        );
        final IOException failure = assertThrows(
            IOException.class,
            () -> DiagInputs.read(List.of(input), _ -> fail("nonexistent time"), ZoneId.of("America/Toronto"))
        );
        assertTrue(
            failure.getMessage().contains("supply the known recording offset"), "a DST gap needs its own offset"
        );
    }
}
