// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.inspection.LayoutColumn.Field;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Normalizes a declared text layout into recorded times and event-local diagnostic fields.
 */
@PackageAccess(reason = "The input dispatcher selects an explicitly supplied typed layout.")
final class LayoutTextReader {
    /**
     * Provider-field name for the recorded delivery instant.
     */
    @PackageAccess(reason = "Markdown and viewer details show both clock roles when present.")
    static final String DELIVERY = "deliveryTimestamp";

    /**
     * Provider-field name for the recorded occurrence instant.
     */
    @PackageAccess(reason = "Markdown and viewer details show both clock roles when present.")
    static final String OCCURRENCE = "occurrenceTimestamp";

    /**
     * Prevents instantiation of the per-file reader.
     */
    private LayoutTextReader() {
    }

    /**
     * Reads typed events in physical input order.
     *
     * @param lines physical-line cursor
     * @param source file name
     * @param first first nonblank line
     * @param layout configured fields
     * @param time interpretation of local and undated times
     * @param output normalized events
     *
     * @throws IOException when a line is malformed or unavailable
     */
    @PackageAccess(reason = "Explicit layouts share the input cursor and source-line provenance.")
    static void read(
        final DiagInputLines lines,
        final String source,
        final String first,
        final DiagInputLayout layout,
        final DiagInputTime time,
        final Consumer<DiagEvent> output
    ) throws IOException {
        final String identity = "declared-text:" + source;
        final StringBuilder message = new StringBuilder();
        String line = first;
        while (line != null) {
            final long start = lines.number();
            final Row row = Row.read(layout, time, lines, line, source, start);
            message.setLength(0);
            ProviderTextLogReader.append(message, row.message(), source, start);
            line = lines.readLine();
            while (line != null && layout.continues(line)) {
                message.append('\n');
                ProviderTextLogReader.append(message, line, source, start);
                line = lines.readLine();
            }
            output.accept(row.event(identity, source, start, message.toString()));
        }
    }

    /**
     * A typed row before continuation lines and source coordinates are attached.
     *
     * @param delivery written delivery time, if supplied
     * @param occurrence original event time, if supplied
     * @param level normalized severity
     * @param fields displayed text fields
     * @param context typed record-local context
     */
    private record Row(
        @Nullable Instant delivery,
        @Nullable Instant occurrence,
        DiagLevel level,
        Map<Field, String> fields,
        TextContext context
    ) {
        /**
         * Decodes an event and reports malformed input with provenance.
         *
         * @param layout declared columns
         * @param time local timestamp settings
         * @param lines original file's physical-line cursor
         * @param line first physical line of the event
         * @param source file name
         * @param start physical line number
         *
         * @return normalized row fields
         *
         * @throws IOException when the line cannot be decoded
         */
        private static Row read(
            final DiagInputLayout layout,
            final DiagInputTime time,
            final DiagInputLines lines,
            final String line,
            final String source,
            final long start
        ) throws IOException {
            try {
                final Map<Field, String> fields = layout.tokens(lines, line);
                final String contextColumn = fields.getOrDefault(Field.CONTEXT, DiagTextLayout.ABSENT);
                final TextContext context = (
                    layout.type(Field.CONTEXT) == LayoutColumn.Type.DELTA
                    ? TextContext.read(contextColumn) : TextContext.snapshot(contextColumn)
                );
                return new Row(
                    timestamp(fields.get(Field.DELIVERY), layout.type(Field.DELIVERY), time),
                    timestamp(fields.get(Field.OCCURRENCE), layout.type(Field.OCCURRENCE), time),
                    severity(fields.getOrDefault(Field.LEVEL, "")),
                    fields,
                    context
                );
            } catch (final IOException | DateTimeException | IllegalArgumentException failure) {
                throw new IOException(
                    "invalid layout event at " + source + ':' + start + ". " + failure.getMessage(), failure
                );
            }
        }

        /**
         * Resolves a recorded time using its declared format.
         *
         * @param token timestamp text or null when the column is omitted
         * @param type declared time representation
         * @param time local timestamp settings
         *
         * @return resolved instant or null for an omitted column
         */
        private static @Nullable Instant timestamp(
            @Nullable final String token, final LayoutColumn.@Nullable Type type, final DiagInputTime time
        ) {
            if (token == null) {
                return null;
            }
            return type == LayoutColumn.Type.JAVA ? time.resolveProvider(token) : time.resolveIso(token);
        }

        /**
         * Normalizes well-known provider severity names.
         *
         * @param token severity recorded in the column
         *
         * @return DiagLog severity
         */
        private static DiagLevel severity(final String token) {
            final String name = token.toUpperCase(Locale.ROOT);
            return switch (name) {
                case "FINER" -> DiagLevel.TRACE;
                case "FINE" -> DiagLevel.DEBUG;
                case "WARNING" -> DiagLevel.WARN;
                case "SEVERE" -> DiagLevel.ERROR;
                default -> DiagLevel.valueOf(name);
            };
        }

        /**
         * Returns the decoded message before continuations.
         *
         * @return displayed message
         */
        private String message() {
            return fields.getOrDefault(Field.MESSAGE, "");
        }

        /**
         * Projects the row onto the shared event model.
         *
         * @param identity stable file-local source identity
         * @param source original file name
         * @param start original event line
         * @param message message with continuation lines
         *
         * @return normalized typed event
         */
        @SuppressWarnings("PMD.UseConcurrentHashMap") // Provider fields preserve order and can explicitly contain null.
        private DiagEvent event(final String identity, final String source, final long start, final String message) {
            final Map<String, @Nullable Object> provider = new LinkedHashMap<>(context.provider());
            if (delivery != null) {
                provider.put(DELIVERY, delivery.toString());
            }
            if (occurrence != null) {
                provider.put(OCCURRENCE, occurrence.toString());
            }
            return new DiagEvent(
                DiagEvent.CURRENT_FORMAT,
                source,
                start,
                identity,
                Objects.requireNonNullElse(occurrence, delivery),
                start,
                start,
                fields.getOrDefault(Field.LOGGER, ""),
                level,
                DiagRecordKind.MESSAGE,
                0,
                fields.getOrDefault(Field.THREAD, ""),
                0,
                0,
                0,
                context.set(),
                context.remove(),
                null,
                message,
                null,
                DiagEventBasis.LAYOUT_TEXT,
                fields.get(Field.CALL_SITE),
                provider
            );
        }
    }
}
