// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagRecordKind;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Exercises scope profiling through the CLI's public entry point.
 */
final class ProfileCommandTest {
    /**
     * Profile command used across the formatting assertions.
     */
    private static final String COMMAND = "profile";

    /**
     * Creates the CLI test fixture.
     */
    ProfileCommandTest() {
    }

    /**
     * The profiler restores order before rendering its default and explicitly requested report formats.
     *
     * @param directory isolated files
     *
     * @throws IOException when fixture or output inspection fails
     */
    @Test
    void profilesBeforeWritingOutput(@TempDir final Path directory) throws IOException {
        final Path recording = NativeQueryFixture.write(
            directory,
            NativeQueryFixture.row(2, 3, 1, DiagRecordKind.SCOPE_CLOSED, "scope closed: work"),
            NativeQueryFixture.row(1, 1, 1, DiagRecordKind.SCOPE_OPENED, "scope opened: work")
        );
        final CliTestSupport.Result stdout = CliTestSupport.run(COMMAND, recording.toString());
        assertEquals(0, stdout.status(), stdout.error());
        assertEquals(
            List.of("Calls Wall Self Scope", "1 2.00 s 2.00 s work"),
            stdout.output().lines().map(line -> line.strip().replaceAll(" +", " ")).toList(),
            "the default report uses aligned elapsed-time columns"
        );
        final Path saved = directory.resolve("profile.tsv");
        final CliTestSupport.Result file = CliTestSupport.run(
            COMMAND, "--out", saved.toString(), recording.toString()
        );
        assertEquals(0, file.status(), file.error());
        final CliTestSupport.Result explicitTsv = CliTestSupport.run(
            COMMAND, "--format", "tsv", recording.toString()
        );
        assertEquals(0, explicitTsv.status(), explicitTsv.error());
        assertEquals(explicitTsv.output(), Files.readString(saved), "--out retains the original TSV default");
        final Path savedTable = directory.resolve("profile.log");
        final CliTestSupport.Result explicitTable = CliTestSupport.run(
            COMMAND, "--format", "table", "--out", savedTable.toString(), recording.toString()
        );
        assertEquals(0, explicitTable.status(), explicitTable.error());
        assertEquals(stdout.output(), Files.readString(savedTable), "the aligned report can also be saved");
        assertTrue(
            Files.readString(saved).contains("work\t1\t1\t2000000000\t1\t2000000000"),
            "TSV keeps exact totals and contribution counts"
        );
    }
}
