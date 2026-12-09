// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Reads built-in provider layouts with attached continuation lines.
 */
@PackageAccess(reason = "The input cursor dispatches supported provider text without a separate public API.")
final class ProviderTextLogReader {
    /**
     * Full dated timestamps and the time-only variant common in console layouts.
     */
    private static final String TIME = (
        "(?<time>(?:\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}:\\d{2}(?:[.,]\\d{1,9})?"
        + "(?:Z|[+-]\\d{2}:\\d{2})?|\\d{2}:\\d{2}:\\d{2}(?:[.,]\\d{1,9})?)) +"
    );

    /**
     * Canonical provider severities that can occupy the severity position.
     */
    private static final String LEVEL = "(?<level>TRACE|DEBUG|INFO|WARN|ERROR|FATAL) +";

    /**
     * A provider's displayed thread name, which can include spaces.
     */
    private static final String THREAD = "\\[(?<thread>[^\\]\\r\\n]{0,512})\\] +";

    /**
     * A displayed logger category, possibly abbreviated by the provider.
     */
    private static final String LOGGER = "(?<logger>[^\\s\\[\\]]{1,1024}) +";

    /**
     * Separator and payload used by thread-first and level-first layouts.
     */
    private static final String MESSAGE_PATTERN = "-(?:-)?(?: +(?<message>.*)|(?<fields>\\S.*)|$)";

    /**
     * Header shared by the usual thread-first Logback and Log4j 2 patterns.
     */
    private static final Pattern THREAD_FIRST = Pattern.compile(TIME + THREAD + LEVEL + LOGGER + MESSAGE_PATTERN);

    /**
     * Common file layout that places severity immediately after the time.
     */
    private static final Pattern LEVEL_FIRST = Pattern.compile(TIME + LEVEL + THREAD + LOGGER + MESSAGE_PATTERN);

    /**
     * Spring Boot's plain console and file header, optionally with an application name.
     */
    private static final Pattern BOOT = Pattern.compile(
        TIME + LEVEL + "[0-9]+ +--- +(?:\\[[^\\]\\r\\n]{0,512}\\] +)?" + THREAD + LOGGER + ": *(?<message>.*)"
    );

    /**
     * Log4j 2's UTC console layout omits the logger. The empty group preserves that absence.
     */
    private static final Pattern LOG4J_CONSOLE = Pattern.compile(
        "(?<time>\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,9})?Z) +"
        + "(?<thread>[^\\r\\n]{1,512}?) +" + LEVEL + "(?<logger>)(?<message>.*)"
    );

    /**
     * Maximum assembled message held while reading one provider record.
     */
    private static final int MAXIMUM_MESSAGE_LENGTH = 1_048_576;

    /**
     * Keeps the reader stateless.
     */
    private ProviderTextLogReader() {
    }

    /**
     * Recognizes an event header of the selected provider family.
     *
     * @param line candidate header, or null at end of input
     * @param format automatic detection or the named provider family
     *
     * @return matched header, or null on mismatch
     */
    @PackageAccess(reason = "The input dispatcher supports both automatic and named provider readers.")
    static @Nullable Matcher header(@Nullable final String line, final DiagInputFormat format) {
        if (line == null) {
            return null;
        }
        if (format == DiagInputFormat.SPRING_BOOT) {
            return match(BOOT, line);
        }
        final @Nullable Matcher threadFirst = match(THREAD_FIRST, line);
        if (threadFirst != null) {
            return threadFirst;
        }
        final @Nullable Matcher levelFirst = match(LEVEL_FIRST, line);
        if (levelFirst != null || format == DiagInputFormat.LOGBACK) {
            return levelFirst;
        }
        if (format == DiagInputFormat.AUTO) {
            final @Nullable Matcher boot = match(BOOT, line);
            if (boot != null) {
                return boot;
            }
        }
        return match(LOG4J_CONSOLE, line);
    }

    /**
     * Matches a complete physical record header.
     *
     * @param pattern built-in provider layout
     * @param line candidate header
     *
     * @return matched captures, or null
     */
    private static @Nullable Matcher match(final Pattern pattern, final String line) {
        final Matcher candidate = pattern.matcher(line);
        return candidate.matches() ? candidate : null;
    }

    /**
     * Reads provider observations in physical order, preserving multiline messages.
     *
     * @param lines cursor positioned just after the first header
     * @param source original file location
     * @param first first provider header
     * @param options provider clock and input format
     * @param output consumer of complete observations
     *
     * @throws IOException when reading fails or a timestamp or text size is invalid
     */
    @PackageAccess(reason = "The input cursor provides line numbers and enforces its physical-line budget.")
    static void read(
        final DiagInputLines lines,
        final String source,
        final Matcher first,
        final DiagInputOptions options,
        final Consumer<DiagEvent> output
    ) throws IOException {
        final String runtimeCoordinate = "provider-delivery:" + source;
        @Nullable Matcher current = first;
        final StringBuilder message = new StringBuilder();
        while (current != null) {
            final long start = lines.number();
            final Matcher record = current;
            message.setLength(0);
            append(message, message(record), source, start);
            String line = lines.readLine();
            current = header(line, options.inputFormat());
            while (line != null && current == null) {
                message.append('\n');
                append(message, line, source, start);
                line = lines.readLine();
                current = header(line, options.inputFormat());
            }
            output.accept(observation(source, runtimeCoordinate, start, record, options.time(), message.toString()));
        }
    }

    /**
     * Reads text after the provider separator, including optional displayed Logback fields.
     *
     * @param record matched header
     *
     * @return displayed message text
     */
    private static String message(final Matcher record) {
        final @Nullable String plain = record.group("message");
        if (plain != null) {
            return plain;
        }
        final @Nullable String fields = record.group("fields");
        return fields == null ? "" : fields;
    }

    /**
     * Appends one physical line within the provider record's message limit.
     *
     * @param message assembled text
     * @param text first message line or physical continuation
     * @param source original file location
     * @param start original header line
     *
     * @throws IOException when the combined text exceeds the supported limit
     */
    @PackageAccess(reason = "Declared layouts apply the same message-size limit as built-in providers.")
    static void append(
        final StringBuilder message, final String text, final String source, final long start
    ) throws IOException {
        if (text.length() > MAXIMUM_MESSAGE_LENGTH - message.length()) {
            throw new IOException(
                "provider record exceeds " + MAXIMUM_MESSAGE_LENGTH + " characters at " + source + ':' + start
            );
        }
        message.append(text);
    }

    /**
     * Projects only the delivery coordinates present in an ordinary provider header.
     *
     * @param source original file location
     * @param runtimeCoordinate file-local ordering group
     * @param start physical header line
     * @param header matched metadata columns
     * @param time source clock settings
     * @param message displayed message and continuation text
     *
     * @return observation with source and display coordinates
     *
     * @throws IOException when the timestamp cannot be interpreted
     */
    private static DiagEvent observation(
        final String source,
        final String runtimeCoordinate,
        final long start,
        final Matcher header,
        final DiagInputTime time,
        final String message
    ) throws IOException {
        final Instant timestamp;
        try {
            timestamp = time.resolveProvider(header.group("time"));
        } catch (final DateTimeException failure) {
            throw new IOException(
                "invalid provider time at " + source + ':' + start + ": " + failure.getMessage(), failure
            );
        }
        return new DiagEvent(
            DiagEvent.CURRENT_FORMAT,
            source,
            start,
            runtimeCoordinate,
            timestamp,
            start,
            start,
            header.group("logger"),
            DiagLevel.valueOf(header.group("level")),
            DiagRecordKind.MESSAGE,
            0,
            header.group("thread").strip(),
            0,
            0,
            0,
            Map.of(),
            List.of(),
            null,
            message,
            null,
            DiagEventBasis.PROVIDER_DELIVERY,
            null,
            null
        );
    }
}
