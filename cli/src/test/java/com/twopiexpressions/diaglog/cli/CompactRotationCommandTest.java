// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagEventCodec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Exercises compact rollover recovery through the query, reorder, and profile commands.
 */
final class CompactRotationCommandTest {
    /**
     * Command used to select and display rotated events.
     */
    private static final String QUERY = "query";

    /**
     * Identity of the run split over the compact test fixtures.
     */
    private static final String RUN = "run-a";

    /**
     * Option used to supply missing compact metadata.
     */
    private static final String COMPACT_HEADER_OPTION = "--compact-header";

    /**
     * Option used to supply the run identity and infer the compact layout.
     */
    private static final String COMPACT_RUN_OPTION = "--compact-run";

    /**
     * Original metadata shared by both segments of the first run.
     */
    private static final String HEADER = "# diaglog-text/2 message-first space bare \"" + RUN + '"';

    /**
     * Creates one test instance.
     */
    CompactRotationCommandTest() {
    }

    /**
     * Restores scope coordinates across out-of-order segments and preserves an actual header for a second run.
     *
     * @param directory isolated fixture directory
     *
     * @throws IOException when writing or reading the fixtures fails
     */
    @Test
    void reordersAndReplaysAHeaderlessRotation(@TempDir final Path directory) throws IOException {
        final Path opening = Files.writeString(
            directory.resolve("service.log.2"),

            HEADER + "\n2026-12-05T12:00:00.002Z OPEN #1 - example.Loader - \"scope opened: load\""
            + " {\"set\":{\"job\":\"import-42\"}}\n"
        );
        final Path rotation = Files.writeString(directory.resolve("service.log.1"), """

            2026-12-05T12:00:00.001Z WARN #2 #1 example.Loader - retrying
            2026-12-05T12:00:00.005Z CLOSE #3 #1 example.Loader - "scope closed: load"
            """);
        final Path other = Files.writeString(directory.resolve("service.log"), """
            # diaglog-text/2 context-first pipe quoted "run-b"
            2026-12-05T12:00:00.006Z | INFO | #1 | - | "example.Loader" | - | - | "separate run"
            """);
        final CliTestSupport.Result ordered = CliTestSupport.run(
            "reorder", COMPACT_RUN_OPTION, RUN, rotation.toString(), other.toString(), opening.toString()
        );
        assertEquals(0, ordered.status(), ordered.error());
        final List<String> rows = ordered.output().lines().toList();
        assertEquals(4, rows.size(), "all events are decoded, including the first in the headerless file");
        final DiagEvent warning = DiagEventCodec.readJsonLine(rows.get(1));
        assertEquals(2, warning.getSequence(), "sequence order survives the backwards wall clock");
        assertEquals(2, warning.getSourceLine(), "the first record retains its physical line number");
        assertEquals(RUN, warning.getRuntimeId(), "the supplied identity identifies the rotated run");
        final DiagEvent separate = DiagEventCodec.readJsonLine(rows.getLast());
        assertEquals("run-b", separate.getRuntimeId(), "a physical header takes precedence");
        assertEquals("separate run", separate.getMessage(), "a physical header's layout also takes precedence");

        final CliTestSupport.Result queried = CliTestSupport.run(
            QUERY,
            COMPACT_HEADER_OPTION,
            HEADER,
            "--full-context",
            "--block-min-level",
            "warn",
            rotation.toString(),
            opening.toString()
        );
        assertEquals(0, queried.status(), queried.error());
        assertEquals(3, queried.output().lines().count(), "return the complete matching block across rotations");
        assertTrue(
            queried.output().contains("\"effectiveContext\":{\"job\":\"import-42\"}"),
            "replay inherited diagnostic context"
        );
        final CliTestSupport.Result profiled = CliTestSupport.run(
            "profile", COMPACT_RUN_OPTION, RUN, opening.toString(), rotation.toString()
        );
        assertEquals(0, profiled.status(), profiled.error());
        assertTrue(profiled.output().contains("load"), "profile shows the scope that spans the rotation");
    }

    /**
     * Preserves physical source coordinates in streaming recovery of a legacy pipe-delimited recording.
     *
     * @param directory isolated fixture directory
     *
     * @throws IOException when writing or reading the fixtures fails
     */
    @Test
    void streamsALegacyRotationWithItsOriginalLayout(@TempDir final Path directory) throws IOException {
        final Path rotation = Files.writeString(directory.resolve("legacy.log.1"), """
            2026-12-05T12:00:00.001Z | WARN | #9 | ENTRY | - | "example.Loader" | - | - | "retrying"
            """);
        final CliTestSupport.Result streamed = CliTestSupport.run(
            QUERY, "--stream", COMPACT_RUN_OPTION, "legacy", rotation.toString()
        );
        assertEquals(0, streamed.status(), streamed.error());
        final DiagEvent message = DiagEventCodec.readJsonLine(streamed.output().stripTrailing());
        assertEquals("retrying", message.getMessage(), "use the legacy payload order and kind column");
        assertEquals("legacy", message.getRuntimeId(), "use the supplied run");
        assertEquals(1, message.getSourceLine(), "the supplied header does not introduce a synthetic line");
    }

    /**
     * Reports missing and invalid metadata with the original file coordinate.
     *
     * @param directory isolated fixture directory
     *
     * @throws IOException when writing the fixture fails
     */
    @Test
    void reportsMissingAndInvalidHeaders(@TempDir final Path directory) throws IOException {
        final Path rotation = Files.writeString(directory.resolve("service.log.1"), """

            2026-12-05T12:00:00.001Z WARN #1 - example.Loader - retrying
            """);
        final CliTestSupport.Result missing = CliTestSupport.run(QUERY, rotation.toString());
        assertEquals(3, missing.status(), missing.error());
        assertTrue(missing.error().contains("missing compact DiagLog header at " + rotation + ":2"), missing.error());
        assertTrue(missing.error().contains(COMPACT_HEADER_OPTION), "name the recovery option");
        final CliTestSupport.Result invalid = CliTestSupport.run(
            "reorder", COMPACT_HEADER_OPTION, "# diaglog-text/19", rotation.toString()
        );
        assertEquals(3, invalid.status(), invalid.error());
        assertTrue(invalid.error().contains("invalid --compact-header for " + rotation + ":2"), invalid.error());
        final CliTestSupport.Result blank = CliTestSupport.run(QUERY, COMPACT_RUN_OPTION, " ", rotation.toString());
        assertEquals(3, blank.status(), blank.error());
        assertTrue(blank.error().contains("requires a nonblank run ID"), blank.error());
        final CliTestSupport.Result conflict = CliTestSupport.run(
            QUERY, COMPACT_RUN_OPTION, RUN, COMPACT_HEADER_OPTION, HEADER, rotation.toString()
        );
        assertEquals(3, conflict.status(), conflict.error());
        assertTrue(conflict.error().contains("choose either"), conflict.error());
    }

    /**
     * Identifies a context-first layout from an object and reports truncated records with source provenance.
     *
     * @param directory isolated fixture directory
     *
     * @throws IOException when writing or decoding the fixture
     */
    @Test
    void infersContextBeforeTheMessage(@TempDir final Path directory) throws IOException {
        final Path rotation = Files.writeString(directory.resolve("context.log.1"), """
            2026-12-05T12:00:00.001Z INFO #1 - example.Loader - {"set":{"job":"orders"}} "ready"
            """);
        final CliTestSupport.Result result = CliTestSupport.run(QUERY, COMPACT_RUN_OPTION, RUN, rotation.toString());
        assertEquals(0, result.status(), result.error());
        final DiagEvent row = DiagEventCodec.readJsonLine(result.output().stripTrailing());
        assertEquals("ready", row.getMessage(), "context JSON belongs to its own column");
        assertTrue(row.getContextAdditions().containsKey("job"), "retain the typed context");
        final Path truncated = Files.writeString(
            directory.resolve("truncated.log.1"), "2026-12-05T12:00:00.001Z INFO #1 - example.Loader\n"
        );
        final CliTestSupport.Result invalid = CliTestSupport.run(QUERY, COMPACT_RUN_OPTION, RUN, truncated.toString());
        assertEquals(3, invalid.status(), invalid.error());
        assertTrue(invalid.error().contains("invalid compact DiagLog event at " + truncated + ":1"), invalid.error());
    }
}
