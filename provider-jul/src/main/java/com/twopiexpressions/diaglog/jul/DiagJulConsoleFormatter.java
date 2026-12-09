// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.jul;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.format.DateTimeFormatter;
import java.util.logging.ConsoleHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.jspecify.annotations.Nullable;

/**
 * Writes JUL's familiar two-line console layout with a normalized ISO 8601 UTC time.
 *
 * <p>JUL's {@code SimpleFormatter} starts each record with the local time in an English, locale-dependent form such as
 * {@code Nov 27, 2026 3:42:09 PM}, which carries no zone and cannot be read without knowing the recording host. This
 * formatter keeps the same two lines and replaces only that time with the record's instant in UTC at full
 * precision:</p>
 *
 * <pre>
 * 2026-11-27T20:42:09.771103358Z com.example.Service start
 * INFO: message
 * </pre>
 *
 * <p>The first line then names the source class and method, or the logger when JUL inferred no source. The second
 * line holds the level's stable English name and the formatted message. A throwable follows as its stack trace. The
 * DiagLog inspection tools read this layout as well as {@code SimpleFormatter}'s.</p>
 */
public final class DiagJulConsoleFormatter extends Formatter {
    /**
     * Creates a stateless formatter.
     */
    public DiagJulConsoleFormatter() {
        super();
    }

    /**
     * Installs this formatter on every console handler of the JUL root logger.
     *
     * <p>Call it once at process start, before the first record is published, so that the whole console recording
     * uses one time format. Handlers of other kinds keep their own formatters.</p>
     */
    public static void useOnRootConsoleHandlers() {
        // The formatter holds no state, so every console handler can share one instance.
        final DiagJulConsoleFormatter formatter = new DiagJulConsoleFormatter();
        for (final Handler handler : Logger.getLogger("").getHandlers()) {
            if (handler instanceof ConsoleHandler) {
                handler.setFormatter(formatter);
            }
        }
    }

    /**
     * Formats one record as a header line, a level-and-message line and an optional stack trace.
     *
     * @param logRecord record to format
     *
     * @return the record's console text, ending with a line separator
     */
    @Override
    public String format(final LogRecord logRecord) {
        final StringBuilder text = (
            new StringBuilder(160)
            .append(DateTimeFormatter.ISO_INSTANT.format(logRecord.getInstant()))
            .append(' ')
            .append(source(logRecord))
            .append(System.lineSeparator())
            .append(logRecord.getLevel().getName())
            .append(": ")
            .append(formatMessage(logRecord))
        );
        final @Nullable Throwable thrown = logRecord.getThrown();
        if (thrown != null) {
            final StringWriter trace = new StringWriter();
            try (PrintWriter writer = new PrintWriter(trace)) {
                writer.println();
                thrown.printStackTrace(writer);
            }
            text.append(trace);
        }
        return text.append(System.lineSeparator()).toString();
    }

    /**
     * Names the record's source as {@code SimpleFormatter} does.
     *
     * @param logRecord record whose source is named
     *
     * @return the source class and method, the source class alone, or the logger name
     */
    private static String source(final LogRecord logRecord) {
        final @Nullable String sourceClass = logRecord.getSourceClassName();
        if (sourceClass == null) {
            return String.valueOf(logRecord.getLoggerName());
        }
        final @Nullable String method = logRecord.getSourceMethodName();
        return method == null ? sourceClass : sourceClass + ' ' + method;
    }
}
