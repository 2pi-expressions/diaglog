// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Reads original compact text segments while preserving physical source coordinates.
 */
@PackageAccess(reason = "The input dispatcher selects this versioned recording profile.")
final class TextLogReader {
    /**
     * Layout named in the header of this segment.
     */
    private final DiagTextLayout layout;

    /**
     * Source/run identity shared by rotations of this recording.
     */
    private final String runtime;

    /**
     * Whether the segment carries the original separate severity and kind columns.
     */
    private final boolean separateKind;

    /**
     * Uses the resolved framing and identity of one compact segment.
     *
     * @param format framing and identity
     */
    private TextLogReader(final TextRecordingFormat format) {
        layout = format.layout();
        runtime = format.runtime();
        separateKind = format.separateKind();
    }

    /**
     * Determines whether all nonempty inputs carry compact format run and sequence coordinates.
     *
     * @param files original recording segments
     *
     * @return whether to defer ordering until the files have been consumed
     *
     * @throws IOException when a file cannot be opened or read
     */
    @PackageAccess(reason = "Complete inspection uses sequence ordering for compact segment sets.")
    static boolean recognizesAll(final List<Path> files) throws IOException {
        for (final Path file : files) {
            try (BufferedReader reader = Files.newBufferedReader(file)) {
                String line;
                do {
                    line = reader.readLine();
                } while (line != null && line.isBlank());
                if (line != null && !TextRecordingFormat.recognizes(line)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Decodes the header and each subsequent line in physical order.
     *
     * @param lines physical line cursor
     * @param source original input name
     * @param first first nonblank line
     * @param options explicit layout or run settings for files missing their header
     * @param consumer normalized events in physical order
     *
     * @throws IOException when an input read or decode fails
     */
    @PackageAccess(reason = "The first nonblank line selects this reader in the input dispatcher.")
    static void read(
        final DiagInputLines lines,
        final String source,
        final String first,
        final DiagInputOptions options,
        final Consumer<DiagEvent> consumer
    ) throws IOException {
        final boolean startsWithHeader = DiagTextLayout.recognizes(first);
        TextLogReader reader = (
            startsWithHeader
            ? readHeader(first, source, lines.number())
            : readHeaderless(first, options, source, lines.number())
        );
        for (String line = startsWithHeader ? lines.readLine() : first; line != null; line = lines.readLine()) {
            if (DiagTextLayout.recognizes(line)) {
                reader = readHeader(line, source, lines.number());
            } else if (!line.isBlank()) {
                final DiagEvent event;
                try {
                    event = reader.event(line, source, lines.number());
                } catch (final IllegalArgumentException | DateTimeException | IOException failure) {
                    throw new IOException("invalid compact DiagLog event at " + source + ':' + lines.number(), failure);
                }
                consumer.accept(event);
            }
        }
    }

    /**
     * Recovers a layout from either the supplied header or the first complete compact event.
     *
     * @param first first compact event in a file that lacks a header
     * @param options explicit header or run settings
     * @param source original file name
     * @param number one-based line number of the first event
     *
     * @return reader for the known run
     *
     * @throws IOException when metadata or the first record is invalid
     */
    private static TextLogReader readHeaderless(
        final String first, final DiagInputOptions options, final String source, final long number
    ) throws IOException {
        final @Nullable String run = options.compactRun();
        if (run == null) {
            return readFallbackHeader(options.compactHeader(), source, number);
        }
        try {
            return new TextLogReader(TextRecordingFormat.inferred(first, run));
        } catch (final IOException failure) {
            throw new IOException("invalid compact DiagLog event at " + source + ':' + number, failure);
        }
    }

    /**
     * Uses explicit source metadata when the original compact header is missing.
     *
     * @param header supplied header or null
     * @param source original file name
     * @param number one-based line number of the first record
     *
     * @return reader for the supplied layout and run
     *
     * @throws IOException when the header is missing or invalid
     */
    private static TextLogReader readFallbackHeader(
        @Nullable final String header, final String source, final long number
    ) throws IOException {
        if (header == null) {
            throw new IOException(
                "missing compact DiagLog header at " + source + ':' + number
                + ". Supply --compact-run for a known run, or --compact-header for the full header."
            );
        }
        try {
            return new TextLogReader(TextRecordingFormat.declared(header));
        } catch (final IllegalArgumentException | IOException failure) {
            throw new IOException("invalid --compact-header for " + source + ':' + number, failure);
        }
    }

    /**
     * Identifies a physical header when a file contains one or more appended segments.
     *
     * @param header segment header
     * @param source original file name
     * @param number one-based physical line number
     *
     * @return reader for this segment's layout and run
     *
     * @throws IOException when the header is invalid
     */
    private static TextLogReader readHeader(final String header, final String source, final long number)
    throws IOException {
        try {
            return new TextLogReader(TextRecordingFormat.declared(header));
        } catch (final IllegalArgumentException | IOException failure) {
            throw new IOException("invalid compact DiagLog header at " + source + ':' + number, failure);
        }
    }

    /**
     * Decodes one event using the framing selected by the header.
     *
     * @param line physical record
     * @param source original file name
     * @param number one-based physical line number
     *
     * @return normalized event with compact text evidence
     *
     * @throws IOException when a field violates the profile
     */
    private DiagEvent event(final String line, final String source, final long number) throws IOException {
        final TextColumns columns = new TextColumns(line, layout.columnDelimiter());
        final Instant time = Instant.parse(columns.next());
        final String type = columns.next();
        final long sequence = columns.coordinate();
        final TextEventType classification = (
            separateKind
            ? TextEventType.readSeparate(type, columns.next()) : TextEventType.readCombined(type)
        );
        final long containing = columns.coordinate();
        if (sequence == 0 || containing >= sequence) {
            throw new IOException("invalid event or containing scope sequence");
        }
        final boolean opening = classification.kind() == DiagRecordKind.SCOPE_OPENED;
        final boolean bareValues = layout.quoting() == DiagTextLayout.Quoting.AUTOMATIC;
        final String category = columns.text(bareValues);
        final String site = columns.next();
        final @Nullable String callSite = (
            DiagTextLayout.ABSENT.equals(site)
            ? null
            : TextColumns.decodeText(site, bareValues)
        );
        final Payload payload = readPayload(columns);
        return new DiagEvent(
            DiagEvent.CURRENT_FORMAT,
            source,
            number,
            runtime,
            time,
            sequence,
            number,
            category,
            classification.level(),
            classification.kind(),
            0,
            "",
            0,
            opening ? sequence : containing,
            opening ? containing : 0,
            payload.context().set(),
            payload.context().remove(),
            null,
            payload.message(),
            payload.failure(),
            DiagEventBasis.COMPACT_TEXT,
            callSite,
            payload.context().provider()
        );
    }

    /**
     * Reads payload fields in the order selected by the file's layout.
     *
     * @param columns cursor immediately after the fixed columns
     *
     * @return decoded message, context change and optional failure
     *
     * @throws IOException when a column is invalid or unexpected
     */
    private Payload readPayload(final TextColumns columns) throws IOException {
        final String first = columns.next();
        final String message;
        final String context;
        if (layout.payloadOrder() == DiagTextLayout.PayloadOrder.CONTEXT_FIRST) {
            context = first;
            message = columns.next();
        } else {
            message = first;
            context = columns.hasNext() ? columns.next() : DiagTextLayout.ABSENT;
        }
        final @Nullable DiagFailure failure = (
            columns.hasNext() ? DiagEventCodec.readTextJson(columns.next(), DiagFailure.class) : null
        );
        if (columns.hasNext()) {
            throw new IOException("unexpected trailing column");
        }
        return new Payload(
            TextColumns.decodeText(message, layout.quoting() == DiagTextLayout.Quoting.AUTOMATIC),
            TextContext.read(context),
            failure
        );
    }

    /**
     * Decoded payload fields, independent of their column order in the original file.
     *
     * @param message logical message
     * @param context typed context change
     * @param failure optional exception
     */
    private record Payload(String message, TextContext context, @Nullable DiagFailure failure) {
    }
}
