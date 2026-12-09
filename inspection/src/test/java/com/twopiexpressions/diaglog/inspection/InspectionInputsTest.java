// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static com.twopiexpressions.diaglog.inspection.InspectionFixture.message;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Exercises original files and path selection through the inspection input dispatcher.
 */
final class InspectionInputsTest {
    /**
     * Native and JUL recordings for one test.
     */
    @TempDir
    private Path directory;

    /**
     * Creates the JUnit fixture.
     */
    InspectionInputsTest() {
    }

    @Test
    void compactLayoutRefusesTrailingMetadataAndEmptyIdentities() {
        final String prefix = "# diaglog-text/2 message-first space bare ";
        assertThrows(
            IOException.class,
            () -> TextRecordingFormat.declared(prefix + "\"run\" trailing"),
            "a compact declaration has exactly one run identity after the layout"
        );
        assertThrows(
            IOException.class,
            () -> TextRecordingFormat.declared(prefix + "\"\""),
            "a declaration needs a nonblank run identity to join scope references"
        );
    }

    @Test
    void compactLayoutInferenceRequiresAKnownEventPrefix() {
        final IOException failure = assertThrows(
            IOException.class, () -> TextRecordingFormat.inferred("provider message", "compact-run")
        );
        assertEquals("compact event prefix is missing", failure.getMessage(), "unknown layouts cannot be inferred");
    }

    @Test
    void requiresUsableDeclarationsForTypedLayoutFiles() throws IOException {
        final List<String> invalid = List.of(
            "{}",
            "{\"columns\":[\"occurrence\",\"level\",\"occurrence\",\"message\"],\"separator\":\"|\"}",
            "{\"columns\":[\"occurrence\",\"level\",\"message\",false],\"separator\":\"|\"}",
            "{\"columns\":[\"occurrence\",\"level\",\"message\"],\"separator\":\"|\",\"unknown\":true}",
            "{\"columns\":[\"occurrence\",\"level\",\"message:iso\"],\"separator\":\"|\"}",
            "{\"columns\":[\"level\",\"message\"],\"separator\":\"|\"}",
            "{\"columns\":[\"occurrence\",\"level\",\"message\"],\"separators\":[\"|\"]}",
            "{\"columns\":[\"occurrence\",\"level\",\"message\"],\"separator\":\"\\n\"}",
            "{\"columns\":[\"occurrence\",\"level\",\"message\"],\"separator\":12}",
            "{\"columns\":[\"occurrence\",\"level\",\"message\"],\"separator\":\"|\",\"trim\":\"yes\"}",
            "{\"columns\":[\"occurrence\",\"level\",\"message\"],\"separator\":\"|\",\"continuation\":\"any\"}",
            "{\"columns\":[\"occurrence\",\"level\",\"message\"],\"separator\":\"|\",\"continuation\":true}"
        );
        final Path layout = directory.resolve("layout.json");
        for (final String declaration : invalid) {
            Files.writeString(layout, declaration);
            final IOException failure = assertThrows(IOException.class, () -> DiagInputLayout.load(layout));
            assertTrue(failure.getMessage().contains("invalid input layout " + layout), failure.getMessage());
        }
    }

    @Test
    void refusesInvalidContextDeltaMembers() {
        final List<String> invalid = List.of(
            "{\"unexpected\":{}}", "{\"set\":2}", "{\"remove\":\"old\"}", "{\"remove\":[false]}"
        );
        for (final String token : invalid) {
            assertThrows(IOException.class, () -> TextContext.read(token), "refuse malformed context changes");
        }
    }

    @Test
    void directoryAndGlobExpansionAreSortedAndDeduplicated() throws IOException {
        final Path nested = Files.createDirectory(directory.resolve("logs"));
        final Path second = Files.createFile(nested.resolve("b.log"));
        final Path first = Files.createFile(nested.resolve("a.jsonl"));
        final Path unrelated = Files.createFile(nested.resolve("note.txt"));
        assertEquals(
            List.of(first, second, unrelated),
            DiagInputs.expand(List.of(directory.toString(), first.toString())),
            "directory input visits nested files once in path order"
        );
        assertEquals(
            List.of(first, second),
            DiagInputs.expand(
                List.of(nested.resolve("[ab].{jsonl,log}").toString(), nested.resolve("?.log").toString())
            ),
            "expansion must retain sorted matches and suppress duplicate paths"
        );
    }

    @Test
    void matchesAnAlternationWithoutAnotherGlobMetacharacter() throws IOException {
        final Path matched = Files.createFile(directory.resolve("test.log"));
        Files.createFile(directory.resolve("different.log"));
        assertEquals(
            List.of(matched),
            DiagInputs.expand(List.of(directory.resolve("{test,missing}.log").toString())),
            "standalone brace alternatives must be recognized"
        );
    }

    @Test
    void reportsMissingPathsAndGlobsSeparately() {
        final String absent = directory.resolve("absent").toString();
        assertTrue(
            assertThrows(IOException.class, () -> DiagInputs.expand(List.of(absent))).getMessage()
            .contains("input does not exist"),

            "an ordinary absent file needs a path diagnostic"
        );
        assertTrue(
            assertThrows(IOException.class, () -> DiagInputs.expand(List.of(absent + "/*.log"))).getMessage()
            .contains("glob root is not a directory"),

            "an absent prefix must identify the traversal root"
        );
        assertTrue(
            assertThrows(IOException.class, () -> DiagInputs.expand(List.of(directory + "/*.log"))).getMessage()
            .contains("glob matched no files"),

            "a valid unmatched glob must be explicit"
        );
        assertTrue(
            assertThrows(IllegalArgumentException.class, () -> DiagInputs.expand(List.of(" "))).getMessage()
            .contains("must not be blank"),

            "a blank specification must never select the current directory"
        );
    }

    @Test
    void handlesCrLfAtTheRefillBoundaryAndAnUnterminatedLongRecord() throws IOException {
        final String first = DiagEventCodec.writeJsonLine(message(1, "one"));
        final String second = DiagEventCodec.writeJsonLine(message(2, "two"));
        final Path input = Files.writeString(
            directory.resolve("native.jsonl"),
            " ".repeat(8191) + "\r\n" + first + "\r\r" + " ".repeat(8192) + second
        );
        final List<DiagEvent> events = new ArrayList<>();

        new DiagInputOptions(new DiagInputTime(ZoneOffset.UTC, null), null)
        .read(List.of(input), events::add, /* boundedLines= */ true);

        assertEquals(List.of("one", "two"), events.stream().map(DiagEvent::getMessage).toList(), "both rows decode");
        assertEquals(
            List.of(2L, 4L),
            events.stream().map(DiagEvent::getSourceLine).toList(),
            "CRLF is one delimiter even across refills and an empty interior line retains its coordinate"
        );
    }

    @Test
    void emptyAndWhitespaceRecordingsCanBeFollowedByANativeFile() throws IOException {
        final Path empty = Files.createFile(directory.resolve("zero.log"));
        final Path blank = Files.writeString(directory.resolve("blank.log"), " \r\n\t\r");
        final Path input = Files.writeString(
            directory.resolve("native.jsonl"), DiagEventCodec.writeJsonLine(message(1, "available"))
        );
        final List<DiagEvent> events = new ArrayList<>();

        new DiagInputOptions(new DiagInputTime(ZoneOffset.UTC, null), null)
        .read(List.of(empty, blank), events::add, /* boundedLines= */ true);

        assertTrue(events.isEmpty(), "a final CR without an LF must end the blank recording");
        DiagInputs.read(List.of(input), events::add);
        assertEquals(1, events.size(), "only the final file supplies a record");
        assertEquals(input.toString(), events.getFirst().getSource(), "the physical coordinate resets per file");
    }

    @Test
    void malformedUtf8AndMixedProfilesFailInsteadOfIgnoringInput() throws IOException {
        final Path badBytes = Files.write(directory.resolve("invalid.log"), new byte[]{ (byte) 0x80 });
        assertThrows(
            IOException.class,
            () -> DiagInputs.read(
                List.of(badBytes),
                _ -> {
                    throw new AssertionError("malformed bytes do not form an event");
                }
            ),
            "decoding cannot replace invalid bytes silently"
        );

        final String first = DiagEventCodec.writeJsonLine(message(1, "first"));
        final Path mixed = Files.writeString(
            directory.resolve("mixed.log"), first + "\nNov 25, 2026 6:15:01 PM example.Test start\nINFO: next"
        );
        final List<DiagEvent> accepted = new ArrayList<>();
        final IOException failure = assertThrows(
            IOException.class, () -> DiagInputs.read(List.of(mixed), accepted::add)
        );
        assertEquals(1, accepted.size(), "the consumer must see only the valid prefix");
        assertTrue(failure.getMessage().contains(mixed + ":2"), "profile mixing must cite the offending line");
    }
}
