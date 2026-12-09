// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.DiagScope;
import com.twopiexpressions.diaglog.DiagScopeProfiler;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Verifies profile arithmetic and how partial evidence is counted.
 */
final class DiagScopeProfileTest {
    /**
     * Creates the fixture for JUnit.
     */
    DiagScopeProfileTest() {
    }

    /**
     * Overlapping sibling scopes subtract the union and failed scopes still need a close.
     */
    @Test
    void summarizesOverlappingAndIncompleteChildren() {
        final List<DiagEvent> events = List.of(
            event(1, 1, 1, DiagRecordKind.SCOPE_OPENED, "outer"),
            event(2, 1, 2, DiagRecordKind.SCOPE_OPENED, "worker"),
            event(3, 1, 3, DiagRecordKind.SCOPE_OPENED, "worker"),
            event(5, 1, 2, DiagRecordKind.SCOPE_CLOSED, ""),
            event(7, 1, 3, DiagRecordKind.SCOPE_CLOSED, ""),
            event(9, 1, 1, DiagRecordKind.SCOPE_CLOSED, ""),
            event(11, 11, 11, DiagRecordKind.SCOPE_OPENED, "outer"),
            event(12, 11, 12, DiagRecordKind.SCOPE_OPENED, "worker"),
            event(13, 11, 12, DiagRecordKind.SCOPE_FAILED, ""),
            event(15, 11, 11, DiagRecordKind.SCOPE_CLOSED, "")
        );
        final String report = DiagScopeProfile.summarize(events);
        assertEquals(
            List.of(
                "outer\t2\t2\t12000000000\t1\t3000000000\t0\t0\t0\t0",
                "worker\t3\t2\t7000000000\t2\t7000000000\t0\t0\t0\t0"
            ),
            report.lines().skip(1).toList(),
            "only fully observed intervals contribute to the relevant estimate"
        );
        final String table = DiagScopeProfile.table(events);
        assertTrue(table.contains("3.00 s*  outer"), "mark incomplete exclusive timing evidence");
        assertTrue(table.contains("* Partial total"), "the report explains its partial marker");
        assertFalse(table.contains("CPU"), "hide CPU columns when timings are absent");
    }

    /**
     * Structured writers carry the profiler's exact wall and CPU aggregates into inspection.
     *
     * @param temporary directory for compact text
     *
     * @throws IOException when the fixture cannot be written or read
     */
    @Test
    void measuredScopesAgreeAcrossNativeWriters(@TempDir final Path temporary) throws IOException {
        final DiagScopeProfiler profiler = DiagScopeProfiler.create(2, /* threadCpu= */ true, /* openingSite= */ false);
        final DiagLoggingConfiguration configuration = (
            DiagLoggingConfiguration.builder()
            .recordScopeBoundaries(true)
            .profiler(profiler)
            .build()
        );
        final StringWriter json = new StringWriter();
        final Path compact = temporary.resolve("scopes.log");
        try (
            JsonLinesDiagSink jsonSink = new JsonLinesDiagSink(json, "same-run", /* closeWriter= */ false);
            TextDiagSink textSink = new TextDiagSink(
                Files.newBufferedWriter(compact), "same-run", DiagTextLayout.defaults(), /* closeWriter= */ true
            )
        ) {
            final DiagLogger log = DiagLogManager.create(
                configuration,
                event -> {
                    jsonSink.write(event);
                    textSink.write(event);
                }
            ).logger(getClass());
            try (DiagScope scope = log.openScope("profiled")) {
                assertFalse(scope.isActivated(), "recording boundaries does not activate a scope");
            }
        }
        final List<DiagEvent> nativeEvents = new ArrayList<>();
        for (final String line : json.toString().lines().toList()) {
            nativeEvents.add(DiagEventCodec.readJsonLine(line));
        }
        final List<DiagEvent> compactEvents = DiagInputs.readOrdered(
            List.of(compact), ZoneOffset.UTC, Duration.ofSeconds(1), 1024 * 1024
        );
        final DiagScopeProfiler.Statistics row = profiler.snapshot().getFirst();
        final String nativeSummary = DiagScopeProfile.summarize(nativeEvents);
        assertEquals(
            List.of(
                "profiled",
                "1",
                "1",
                Long.toString(row.wallNanos()),
                "1",
                Long.toString(row.selfWallNanos()),
                Long.toString(row.cpuSamples()),
                Long.toString(row.cpuNanos()),
                Long.toString(row.selfCpuSamples()),
                Long.toString(row.selfCpuNanos())
            ),
            List.of(nativeSummary.lines().skip(1).findFirst().orElseThrow().split("\t")),
            "native timing is the same observation as the live cumulative count"
        );
        assertEquals(nativeSummary, DiagScopeProfile.summarize(compactEvents), "compact timing retains full precision");
        final String table = DiagScopeProfile.table(nativeEvents);
        assertEquals(table, DiagScopeProfile.table(compactEvents), "the measured table uses the same scope totals");
        if (row.cpuSamples() > 0) {
            assertTrue(table.contains("Self CPU"), "include CPU time when the VM supplied measurements");
        }

    }

    /**
     * A compact report abbreviates long labels without moving the timer columns, and retains missing timings.
     */
    @Test
    void abbreviatesLabelsAndShowsMissingTimes() {
        final String fullName = "reconcile orders through all configured accounts";
        final List<DiagEvent> events = List.of(event(1, 1, 1, DiagRecordKind.SCOPE_OPENED, fullName));
        final String table = DiagScopeProfile.table(events);
        assertTrue(table.contains("-           -  reconcile orders …"), "show missing durations and a short label");
        assertTrue(DiagScopeProfile.summarize(events).contains(fullName), "the data export keeps the full name");
        assertTrue(table.lines().allMatch(line -> line.length() <= 80), "the report fits a standard terminal");
    }

    /**
     * Fits CPU columns and long labels while distinguishing zero and sub-millisecond measurements.
     */
    @Test
    void fitsMeasuredCpuTimingsInAStandardTerminal() {
        final ScopeProfileTable table = new ScopeProfileTable(/* includeCpu= */ true);
        final String belowMillis = table.time(Duration.ofNanos(1), 1, 1);
        final String zero = table.time(Duration.ZERO, 1, 1);
        final String millis = table.time(Duration.ofMillis(999), 1, 1);
        table.row("a長い名前の計測長い名前の計測", "1000000000", "18.5 ms", zero, belowMillis, belowMillis);
        table.row("short\033 label", "1", "3.00 s", zero, belowMillis, belowMillis);
        table.row("fits exactly here!", "1", millis, millis, belowMillis, belowMillis);
        final String report = table.toString();
        assertTrue(report.contains("Self CPU"), "include both CPU columns");
        assertTrue(report.contains("999 ms"), "show whole milliseconds without scientific notation");
        assertTrue(report.contains("fits exactly here!"), "show a label that fits without an ellipsis");
        assertTrue(report.contains("0 ms       <1 ms       <1 ms"), "distinguish zero time from very small times");
        assertFalse(report.contains("\033"), "scope names cannot insert terminal control codes");
        assertTrue(report.lines().allMatch(line -> line.length() <= 80), "CPU timings fit a standard terminal");
    }

    /**
     * Produces one ordered lifecycle record in the deterministic fixture.
     *
     * @param at fixture sequence and timestamp in seconds
     * @param root outermost scope sequence
     * @param scope owning scope sequence
     * @param kind scope lifecycle event kind
     * @param name scope name for an opening record
     *
     * @return ordered fixture event
     */
    private static DiagEvent event(
        final long at, final long root, final long scope, final DiagRecordKind kind, final String name
    ) {
        return InspectionFixture.event("process", at, root, scope, kind, "scope opened: " + name);
    }
}
