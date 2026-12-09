// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import static com.twopiexpressions.diaglog.cli.CliTestSupport.run;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagRecordKind;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Exercising block selection and context materialization through the command boundary.
 */
final class BlockQueryTest {
    /**
     * Isolated command input directory.
     */
    @TempDir
    private Path temporary;

    /**
     * Creates the fixture for JUnit.
     */
    BlockQueryTest() {
    }

    /**
     * Exports complete nested blocks in both combined and split forms with the same typed context.
     *
     * @throws IOException when the recording or outputs cannot be read
     */
    @Test
    void selectsAndSplitsCompleteBlocks() throws IOException {
        final String input = exampleRecording().toString();
        final Path combined = temporary.resolve("investigation.result.jsonl");
        final CliTestSupport.Result result = run(
            "query",
            "--block-min-level",
            "warn",
            "--within-scope",
            "checkout",
            "--message",
            "gateway timeout",
            "--full-context",
            "--out",
            combined.toString(),
            input
        );
        assertEquals(DiagLogCli.SUCCESS, result.status(), result.error());
        final String document = Files.readString(combined);
        assertTrue(document.contains("retry started"), "the enclosing block includes other events");
        assertTrue(document.contains("\"effectiveContext\""), "JSON Lines contains a context snapshot");
        assertFalse(document.contains("\"runtimeId\":\"run-b\""), "the other runtime belongs to a different block");
        final CliTestSupport.Result split = run(
            "query",
            "--block-min-level",
            "warn",
            "--within-scope",
            "checkout",
            "--message",
            "gateway timeout",
            "--full-context",
            "--split",
            "--out",
            combined.toString(),
            input
        );
        assertEquals(DiagLogCli.SUCCESS, split.status(), split.error());
        assertEquals(
            document,
            Files.readString(temporary.resolve("investigation.result-0001.jsonl")),
            "combined and split content agree"
        );
    }

    /**
     * Uses recorded transitions, rather than inferring activation from a delivered warning.
     *
     * @throws IOException when the recording or output cannot be read
     */
    @Test
    void selectsRecordedExplicitActivation() throws IOException {
        final Path input = NativeQueryFixture.write(
            temporary,
            NativeQueryFixture.row(1, 1, 1, DiagRecordKind.SCOPE_OPENED, "scope opened: selected"),
            NativeQueryFixture.row(2, 2, 1, DiagRecordKind.EXPLICIT_ACTIVATION, "explicit activation"),
            NativeQueryFixture.row(3, 3, 3, DiagRecordKind.SCOPE_OPENED, "scope opened: unrelated"),
            NativeQueryFixture.row(4, 4, 3, DiagRecordKind.MESSAGE, "not activated")
        );
        final Path output = temporary.resolve("trigger-{index}.yaml");
        final CliTestSupport.Result result = run(
            "query",
            "--block-activation",
            "explicit",
            "--full-context",
            "--format",
            "yaml",
            "--out-pattern",
            output.toString(),
            input.toString()
        );
        assertEquals(DiagLogCli.SUCCESS, result.status(), result.error());
        final String selected = Files.readString(temporary.resolve("trigger-0001.yaml"));
        assertTrue(selected.contains("explicit activation"), "explicit marker qualifies its block");
        assertTrue(selected.contains("effectiveContext"), "YAML contains materialized context");
        assertFalse(Files.exists(temporary.resolve("trigger-0002.yaml")), "no other block matched");
    }

    /**
     * Copies the query guide's original recording into the isolated test directory.
     *
     * @return path to the standalone recording
     *
     * @throws IOException when the fixture cannot be written
     */
    private Path exampleRecording() throws IOException {
        final Path input = temporary.resolve("query-events.jsonl");
        try (
            InputStream example = Objects.requireNonNull(
                BlockQueryTest.class.getResourceAsStream("/query-events.jsonl")
            )
        ) {
            Files.copy(example, input);
        }
        return input;
    }
}
