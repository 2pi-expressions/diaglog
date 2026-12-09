// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.IOException;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import org.jspecify.annotations.Nullable;

/**
 * Dispatches original inputs to their declared or recognized reader.
 */
@PackageAccess(reason = "All inspection entry points share the same reader selection.")
final class DiagInputReaders {
    /**
     * Keeps dispatch stateless.
     */
    private DiagInputReaders() {
    }

    /**
     * Reads one input from its first nonblank line.
     *
     * @param lines physical input cursor
     * @param source original file name
     * @param first first nonblank line
     * @param options input layout and timestamp settings
     * @param consumer normalized events
     *
     * @throws IOException when the source cannot be read or decoded
     */
    @PackageAccess(reason = "The input cursor supplies the original first line and source coordinates.")
    static void read(
        final DiagInputLines lines,
        final String source,
        final String first,
        final DiagInputOptions options,
        final Consumer<DiagEvent> consumer
    ) throws IOException {
        final @Nullable DiagInputLayout layout = options.inputLayout();
        if (layout != null) {
            LayoutTextReader.read(lines, source, first, layout, options.time(), consumer);
            return;
        }
        final DiagInputFormat format = select(first, options.inputFormat());
        switch (format) {
            case COMPACT -> readCompact(lines, source, first, options, consumer);
            case JUL -> JulLogReader.read(lines, source, first, options.time(), consumer);
            case JSONL -> lines.readJsonLines(first, consumer);
            case LOGBACK, LOG4J2, SPRING_BOOT, AUTO -> readProvider(lines, source, first, options, consumer);
        }
    }

    /**
     * Honors a named format or recognizes structured framing before plain provider matching.
     *
     * @param first first nonblank line
     * @param requested caller-selected format
     *
     * @return recognized format or automatic provider detection
     */
    private static DiagInputFormat select(final String first, final DiagInputFormat requested) {
        if (requested != DiagInputFormat.AUTO) {
            return requested;
        }
        if (TextRecordingFormat.recognizes(first)) {
            return DiagInputFormat.COMPACT;
        }
        return JulLogReader.recognizes(first) ? DiagInputFormat.JUL : DiagInputFormat.AUTO;
    }

    /**
     * Rejects other formats when the caller selected compact text explicitly.
     *
     * @param lines physical input cursor
     * @param source original file name
     * @param first first nonblank line
     * @param options optional compact metadata
     * @param consumer normalized events
     *
     * @throws IOException when the input is invalid compact text
     */
    private static void readCompact(
        final DiagInputLines lines,
        final String source,
        final String first,
        final DiagInputOptions options,
        final Consumer<DiagEvent> consumer
    ) throws IOException {
        if (options.inputFormat() == DiagInputFormat.COMPACT && !TextRecordingFormat.recognizes(first)) {
            throw new IOException("expected compact DiagLog text at " + source + ':' + lines.number());
        }
        TextLogReader.read(lines, source, first, options, consumer);
    }

    /**
     * Reads a built-in provider family or considers JSON Lines after an automatic mismatch.
     *
     * @param lines physical input cursor
     * @param source original file name
     * @param first first nonblank line
     * @param options provider family and source clock
     * @param consumer normalized events
     *
     * @throws IOException when no selected reader can parse the original file
     */
    private static void readProvider(
        final DiagInputLines lines,
        final String source,
        final String first,
        final DiagInputOptions options,
        final Consumer<DiagEvent> consumer
    ) throws IOException {
        final DiagInputFormat format = options.inputFormat();
        final @Nullable Matcher provider = ProviderTextLogReader.header(first, format);
        if (provider != null) {
            ProviderTextLogReader.read(lines, source, provider, options, consumer);
        } else if (format == DiagInputFormat.AUTO) {
            lines.readJsonLines(first, consumer);
        } else {
            throw new IOException("input does not match " + format + " at " + source + ':' + lines.number());
        }
    }
}
