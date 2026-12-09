// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagEventCodec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Generates native recordings for CLI tests with explicit physical and occurrence coordinates.
 */
final class NativeQueryFixture {
    /**
     * Keeps the fixture generator stateless.
     */
    private NativeQueryFixture() {
        throw new AssertionError("no instances");
    }

    /**
     * Creates the original native input independently of inspection.
     *
     * @param directory isolated test directory
     * @param rows physical rows, possibly containing a deliberate malformed line
     *
     * @return fixture path
     *
     * @throws IOException when the fixture cannot be written
     */
    static Path write(final Path directory, final String... rows) throws IOException {
        return Files.write(directory.resolve("fixture.jsonl"), List.of(rows), StandardCharsets.UTF_8);
    }

    /**
     * Creates a native fixture row with explicit occurrence and request coordinates.
     *
     * @param sequence original event sequence
     * @param seconds occurrence timestamp relative to the epoch
     * @param request request opening sequence, or zero
     * @param kind lifecycle or message kind
     * @param message rendered text
     *
     * @return serialized native event
     */
    static String row(
        final long sequence, final long seconds, final long request, final DiagRecordKind kind, final String message
    ) {
        return DiagEventCodec.writeJsonLine(new DiagEvent(
            DiagEvent.CURRENT_FORMAT,
            "",
            0,
            "fixture",
            Instant.EPOCH.plusSeconds(seconds),
            sequence,
            sequence,
            "example.Test",
            DiagLevel.INFO,
            kind,
            1,
            "main",
            request,
            request,
            0,
            Map.of(),
            List.of(),
            null,
            message,
            null
        ));
    }
}
