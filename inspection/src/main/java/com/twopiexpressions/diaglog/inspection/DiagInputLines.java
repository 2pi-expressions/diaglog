// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Reads physical lines with accurate coordinates and an optional allocation limit before decoding a record.
 */
@PackageAccess(reason = "DiagInputs and the JUL profile share a single source cursor during format dispatch.")
final class DiagInputLines {
    /**
     * Maximum UTF-16 units in one physical line on the streaming path.
     */
    private static final int MAXIMUM_LINE_LENGTH = 4 * 1024 * 1024;

    /**
     * Reader owned by the input profile dispatcher.
     */
    private final BufferedReader reader;

    /**
     * Source name for errors before profile decoding.
     */
    private final String source;

    /**
     * Fixed read buffer on the streaming path, empty when the ordinary reader handles delimiters.
     */
    private final char[] buffer;

    /**
     * Next unread index within the fixed buffer.
     */
    private int offset;

    /**
     * Number of available characters in the fixed buffer.
     */
    private int available;

    /**
     * Whether the last line ended in CR and a following LF belongs to that same delimiter.
     */
    private boolean skipLineFeed;

    /**
     * One-based physical line number of the most recent read.
     */
    private long lineNumber;

    /**
     * Starts a cursor at the beginning of one source.
     *
     * @param reader original character input
     * @param source name to cite in a line-limit failure
     * @param bounded whether to enforce the streaming physical-line limit
     */
    private DiagInputLines(final BufferedReader reader, final String source, final boolean bounded) {
        this.reader = reader;
        this.source = source;
        buffer = new char[bounded ? 8192 : 0];
    }

    /**
     * Opens and dispatches a single source, preserving its physical line coordinates.
     *
     * @param file original recording
     * @param consumer normalized events in physical order
     * @param options source settings for provider timestamps and headerless compact files
     * @param bounded whether to enforce the streaming physical-line limit
     *
     * @throws IOException when reading or decoding fails
     */
    @PackageAccess(reason = "DiagInputs delegates format detection and line allocation to this per-file cursor.")
    static void read(
        final Path file, final Consumer<DiagEvent> consumer, final DiagInputOptions options, final boolean bounded
    )
    throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            final String source = file.toString();
            final DiagInputLines lines = new DiagInputLines(reader, source, bounded);
            String line = lines.readLine();
            while (line != null && line.isBlank()) {
                line = lines.readLine();
            }
            if (line == null) {
                return;
            }
            DiagInputReaders.read(lines, source, line, options, consumer);
        }
    }

    /**
     * Decodes the native file after format detection.
     *
     * @param first first nonblank record
     * @param consumer physical-order consumer
     *
     * @throws IOException when reading or decoding fails
     */
    @PackageAccess(reason = "The input dispatcher selects the original JSON Lines decoder.")
    void readJsonLines(final String first, final Consumer<DiagEvent> consumer) throws IOException {
        String line = first;
        while (line != null) {
            if (!line.isBlank()) {
                final DiagEvent event;
                try {
                    event = DiagEventCodec.readJsonLine(line).atSource(source, lineNumber);
                } catch (final IllegalArgumentException | IOException failure) {
                    throw new IOException("invalid DiagLog event at " + source + ':' + lineNumber, failure);
                }
                consumer.accept(event);
            }
            line = readLine();
        }
    }

    /**
     * Returns the physical line coordinate that accompanies the current text.
     *
     * @return one-based line number after a successful read
     */
    @PackageAccess(reason = "The JUL profile uses the shared cursor's physical coordinates for header provenance.")
    long number() {
        return lineNumber;
    }

    /**
     * Reads the next line without its LF, CRLF, or CR delimiter.
     *
     * @return text of the next line, or null at EOF
     *
     * @throws IOException when reading fails or a streaming line exceeds its limit
     */
    @PackageAccess(reason = "The JUL profile advances the same cursor that detected its header.")
    @Nullable String readLine() throws IOException {
        lineNumber++;
        return buffer.length == 0 ? reader.readLine() : readBounded();
    }

    /**
     * Scans contiguous blocks and checks their combined size before assembling text across blocks.
     *
     * @return next line without its delimiter, or null at EOF
     *
     * @throws IOException when reading fails or the line is too large
     */
    private @Nullable String readBounded() throws IOException {
        skipCrLfTail();
        if (!hasInput()) {
            return null;
        }
        final int start = offset;
        scanToDelimiter();
        final int length = offset - start;
        if (offset < available) {
            consumeDelimiter();
            return new String(buffer, start, length);
        }
        final StringBuilder assembled = new StringBuilder(length);
        assembled.append(buffer, start, length);
        appendContinued(assembled);
        return assembled.toString();
    }

    /**
     * Assembles a line crossing buffer boundaries after checking each segment against the bound.
     *
     * @param assembled first segment and destination for subsequent segments
     *
     * @throws IOException when reading fails or the line is too large
     */
    private void appendContinued(final StringBuilder assembled) throws IOException {
        while (hasInput()) {
            final int start = offset;
            scanToDelimiter();
            final int length = offset - start;
            if (assembled.length() + length > MAXIMUM_LINE_LENGTH) {
                throw new IOException(
                    "physical line exceeds " + MAXIMUM_LINE_LENGTH + " UTF-16 units at " + source + ':' + lineNumber
                );
            }
            assembled.append(buffer, start, length);
            if (offset < available) {
                consumeDelimiter();
                return;
            }
        }
    }

    /**
     * Advances past the delimiter and remembers whether it could be followed by LF.
     */
    private void consumeDelimiter() {
        skipLineFeed = buffer[offset] == '\r';
        offset++;
    }

    /**
     * Consumes LF after CR, including when the delimiter straddles two reads.
     *
     * @throws IOException when the source cannot be read
     */
    private void skipCrLfTail() throws IOException {
        if (skipLineFeed && hasInput() && buffer[offset] == '\n') {
            offset++;
        }
        skipLineFeed = false;
    }

    /**
     * Finds the end of this line segment without consuming its delimiter.
     */
    private void scanToDelimiter() {
        while (offset < available && buffer[offset] != '\r' && buffer[offset] != '\n') {
            offset++;
        }
    }

    /**
     * Refills the fixed buffer only when all previously read characters have been consumed.
     *
     * @return whether at least one unread character is available
     *
     * @throws IOException when the source cannot be read
     */
    private boolean hasInput() throws IOException {
        if (offset == available) {
            available = reader.read(buffer);
            offset = 0;
        }
        return offset < available;
    }

}
