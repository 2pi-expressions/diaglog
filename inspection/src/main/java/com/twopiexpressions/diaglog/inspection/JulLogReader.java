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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Reads the English two-line JUL console layout used by the local Java engine.
 */
@PackageAccess(reason = "DiagInputs delegates the JUL profile to this reader without exposing a separate client API.")
final class JulLogReader {
    /**
     * Header emitted before the severity line, with either JUL {@code SimpleFormatter}'s English local time or the
     * ISO 8601 UTC delivery instant that DiagLog's JUL console formatter writes.
     */
    private static final Pattern HEADER = Pattern.compile(
        "([A-Z][a-z]{2} \\d{1,2}, \\d{4} \\d{1,2}:\\d{2}:\\d{2} (?:AM|PM)"
        + "|\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,9})?Z) (\\S+)(?: \\S+)?"
    );

    /**
     * Severity and first message line following a provider header.
     */
    private static final Pattern LEVEL_LINE = Pattern.compile("([A-Z]+): ?(.*)");

    /**
     * Fixed leading key order emitted by the DiagLog SLF4J sink.
     */
    private static final Pattern OCCURRENCE = Pattern.compile(
        "diaglog\\.timestamp=(\\S+) diaglog\\.sequence=([0-9]+) "
        + "diaglog\\.level=([A-Z]+) diaglog\\.kind=([A-Z_]+)(?= |$)"
    );

    /**
     * Source classes that JUL records for events DiagLog wrote with its fields in front of the message: the default
     * destination through the JDK's platform logging, the SLF4J module's destination, and the names that destination
     * had in recordings made before it left the runtime.
     */
    private static final Set<String> DIAGLOG_SINKS = Set.of(
        "com.twopiexpressions.diaglog.PlatformDiagSink",
        "com.twopiexpressions.diaglog.slf4j.Slf4jDiagSink",
        "com.twopiexpressions.diaglog.Slf4jDiagSink",
        "com.twopiexpressions.diaglog.internal.Slf4jDiagSink"
    );

    /**
     * Strict time parser for the provider header, which does not carry an offset.
     */
    private static final DateTimeFormatter LOCAL_TIME = (
        DateTimeFormatter.ofPattern("MMM d, uuuu h:mm:ss a", Locale.US).withResolverStyle(ResolverStyle.STRICT)
    );

    /**
     * Severity mapping for the level names supported by the current deployment.
     */
    private static final Map<String, DiagLevel> LEVELS = Map.of(
        "FINEST",  DiagLevel.FINEST,
        "FINER",   DiagLevel.TRACE,
        "FINE",    DiagLevel.DEBUG,
        "CONFIG",  DiagLevel.CONFIG,
        "INFO",    DiagLevel.INFO,
        "WARNING", DiagLevel.WARN,
        "SEVERE",  DiagLevel.ERROR
    );

    /**
     * Maximum retained text of one assembled provider record.
     */
    private static final int MAXIMUM_MESSAGE_LENGTH = 1_048_576;

    /**
     * Prevents construction of a stateless profile.
     */
    private JulLogReader() {
        throw new AssertionError("no instances");
    }

    /**
     * Recognizes the first nonblank line independently of the input extension.
     *
     * @param line candidate provider header
     *
     * @return whether this profile owns the input
     */
    @PackageAccess(reason = "DiagInputs selects a profile from its initial header before handing it to the reader.")
    static boolean recognizes(final String line) {
        return HEADER.matcher(line).matches();
    }

    /**
     * Streams complete JUL records with source positions, preserving stack traces as continuation text.
     *
     * @param lines input positioned immediately after the first header
     * @param source original file location
     * @param firstHeader first record header
     * @param time source clock settings for provider timestamps
     * @param output physical-order consumer
     *
     * @throws IOException when an input is invalid or unreadable
     */
    @PackageAccess(reason = "DiagInputs selects this profile and supplies its already opened original file.")
    static void read(
        final DiagInputLines lines,
        final String source,
        final String firstHeader,
        final DiagInputTime time,
        final Consumer<DiagEvent> output
    ) throws IOException {
        final StringBuilder message = new StringBuilder();
        @Nullable String heading = firstHeader;
        while (heading != null) {
            final long start = lines.number();
            final Matcher header = HEADER.matcher(heading);
            if (!header.matches()) {
                throw new IOException("expected a JUL header at " + source + ':' + start);
            }
            final Matcher severity = readSeverity(lines, source, start);
            message.setLength(0);
            append(message, severity.group(2), source, start);
            heading = lines.readLine();
            while (heading != null && !recognizes(heading)) {
                message.append('\n');
                append(message, heading, source, start);
                heading = lines.readLine();
            }
            output.accept(observation(source, start, header, severity, message.toString(), time));
        }
    }

    /**
     * Reads and validates the required severity line immediately after an entry header.
     *
     * @param lines input positioned after the header
     * @param source original file location
     * @param start source line of the header
     *
     * @return match exposing recorded severity and first message line
     *
     * @throws IOException when the line is missing or malformed
     */
    private static Matcher readSeverity(
        final DiagInputLines lines, final String source, final long start
    ) throws IOException {
        final String severityLine = lines.readLine();
        final Matcher severity = LEVEL_LINE.matcher(severityLine == null ? "" : severityLine);
        if (!severity.matches() || !LEVELS.containsKey(severity.group(1))) {
            throw new IOException("expected a JUL severity line after " + source + ':' + start);
        }
        return severity;
    }

    /**
     * Appends a message line within the per-record text budget.
     *
     * @param message retained lines of the current record
     * @param line next line to append
     * @param source original file location
     * @param start source line of the header
     *
     * @throws IOException when the record exceeds the supported text size
     */
    private static void append(
        final StringBuilder message, final String line, final String source, final long start
    ) throws IOException {
        if (line.length() > MAXIMUM_MESSAGE_LENGTH - message.length()) {
            throw new IOException(
                "JUL record exceeds " + MAXIMUM_MESSAGE_LENGTH + " characters at "
                + source + ':' + start
            );
        }
        message.append(line);
    }

    /**
     * Creates an observation from the recorded coordinates, with an explicit distinction for delivery-only lines.
     *
     * @param source original file location
     * @param start source line of the header
     * @param header matched provider header
     * @param severity matched severity and message
     * @param message preserved rendered message and continuation lines
     * @param time source clock settings for provider delivery timestamps
     *
     * @return normalized event with the evidence available in JUL text
     *
     * @throws IOException when a recorded coordinate is invalid
     */
    private static DiagEvent observation(
        final String source,
        final long start,
        final Matcher header,
        final Matcher severity,
        final String message,
        final DiagInputTime time
    ) throws IOException {
        final String category = header.group(2);
        final Matcher occurrence = OCCURRENCE.matcher(severity.group(2));
        final boolean hasOccurrence = isDiagLogSource(category) && occurrence.lookingAt();
        try {
            return new DiagEvent(
                DiagEvent.CURRENT_FORMAT,
                source,
                start,
                (hasOccurrence ? "jul-occurrence:" : "jul-delivery:") + source,
                hasOccurrence ? Instant.parse(occurrence.group(1)) : deliveryTime(header.group(1), time),
                hasOccurrence ? Long.parseLong(occurrence.group(2)) : start,
                start,
                category,
                hasOccurrence ? DiagLevel.valueOf(occurrence.group(3)) : LEVELS.get(severity.group(1)),
                hasOccurrence ? DiagRecordKind.valueOf(occurrence.group(4)) : DiagRecordKind.MESSAGE,
                0,
                "",
                0,
                0,
                0,
                Map.of(),
                List.of(),
                null,
                message,
                null,
                hasOccurrence ? DiagEventBasis.JUL_OCCURRENCE : DiagEventBasis.JUL_DELIVERY,
                null,
                null
            );
        } catch (final DateTimeException | IllegalArgumentException failure) {
            throw new IOException(
                "invalid JUL coordinates at " + source + ':' + start
                + ": " + failure.getMessage(),

                failure
            );
        }
    }

    /**
     * Resolves a provider header timestamp: an ISO 8601 UTC instant as written, or an English local time in the
     * recording host's zone.
     *
     * @param encoded time in the provider header
     * @param time source clock settings, used only for local times
     *
     * @return observed provider delivery time
     */
    private static Instant deliveryTime(final String encoded, final DiagInputTime time) {
        if (encoded.endsWith("Z")) {
            return Instant.parse(encoded);
        }
        return time.resolveLocal(LocalDateTime.parse(encoded, LOCAL_TIME));
    }

    /**
     * Recognizes the delivery bridge in current and archived JUL recordings.
     *
     * @param category category/source text from the JUL header
     *
     * @return whether the source supplies DiagLog occurrence coordinates
     */
    private static boolean isDiagLogSource(final String category) {
        return DIAGLOG_SINKS.contains(category);
    }
}
