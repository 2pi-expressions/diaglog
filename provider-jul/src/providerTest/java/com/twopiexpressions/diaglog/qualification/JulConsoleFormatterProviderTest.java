// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.jul.DiagJulConsoleFormatter;
import java.time.Instant;
import java.util.List;
import java.util.logging.ConsoleHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.StreamHandler;
import org.junit.jupiter.api.Test;

/**
 * Checks the normalized two-line JUL console layout and its installation on the root console handlers.
 */
final class JulConsoleFormatterProviderTest {
    /**
     * Instant with full nanosecond precision, as the engine's records carry it.
     */
    private static final Instant WHEN = Instant.parse("2026-11-27T20:42:09.771103358Z");

    /**
     * Platform line separator the formatter ends lines with.
     */
    private static final String EOL = System.lineSeparator();

    /**
     * Formatter under test.
     */
    private final DiagJulConsoleFormatter formatter = new DiagJulConsoleFormatter();

    /**
     * Creates the JUnit fixture.
     */
    JulConsoleFormatterProviderTest() {
    }

    @Test
    void writesTheUtcInstantSourceLevelAndMessageOnTwoLines() {
        final LogRecord logRecord = logRecord(Level.INFO, "started {0}", "pool");
        logRecord.setSourceClassName("com.example.Pool");
        logRecord.setSourceMethodName("start");

        assertEquals(
            "2026-11-27T20:42:09.771103358Z com.example.Pool start" + EOL + "INFO: started pool" + EOL,
            formatter.format(logRecord),
            "the header carries the ISO UTC instant and the source class and method"
        );
    }

    @Test
    void namesTheSourceClassOrTheLoggerWhenJulInferredLess() {
        final LogRecord classOnly = logRecord(Level.WARNING, "warned");
        classOnly.setSourceClassName("com.example.Pool");
        classOnly.setSourceMethodName(null);
        assertEquals(
            "2026-11-27T20:42:09.771103358Z com.example.Pool" + EOL + "WARNING: warned" + EOL,
            formatter.format(classOnly),
            "a source class without a method stands alone"
        );

        final LogRecord loggerOnly = logRecord(Level.FINE, "detail");
        loggerOnly.setSourceClassName(null);
        assertEquals(
            "2026-11-27T20:42:09.771103358Z example.logger" + EOL + "FINE: detail" + EOL,
            formatter.format(loggerOnly),
            "without a source the logger names the record"
        );
    }

    @Test
    void appendsTheStackTraceAfterTheMessage() {
        final LogRecord logRecord = logRecord(Level.SEVERE, "failed");
        logRecord.setSourceClassName("com.example.Pool");
        logRecord.setThrown(new IllegalStateException("broken pool"));

        final String text = formatter.format(logRecord);
        assertTrue(
            text.startsWith("2026-11-27T20:42:09.771103358Z com.example.Pool" + EOL + "SEVERE: failed" + EOL),
            text
        );
        assertTrue(text.contains("java.lang.IllegalStateException: broken pool"), "the throwable follows the message");
        assertTrue(text.endsWith(EOL), "the record ends with a line separator");
    }

    @Test
    void installsOnlyOnRootConsoleHandlers() {
        final Logger root = Logger.getLogger("");
        final List<Handler> original = List.of(root.getHandlers());
        final ConsoleHandler console = new ConsoleHandler();
        final StreamHandler other = new StreamHandler();
        final Formatter otherFormatter = other.getFormatter();
        original.forEach(root::removeHandler);
        root.addHandler(console);
        root.addHandler(other);
        try {
            DiagJulConsoleFormatter.useOnRootConsoleHandlers();

            assertTrue(
                console.getFormatter() instanceof DiagJulConsoleFormatter, "the console uses the normalized time"
            );
            assertSame(otherFormatter, other.getFormatter(), "other handlers keep their own formatter");
        } finally {
            root.removeHandler(console);
            root.removeHandler(other);
            original.forEach(root::addHandler);
        }
    }

    /**
     * Creates a record at the fixed instant on a named logger.
     *
     * @param level record level
     * @param message message pattern
     * @param parameters message parameters
     *
     * @return the record
     */
    private static LogRecord logRecord(final Level level, final String message, final Object... parameters) {
        final LogRecord logRecord = new LogRecord(level, message);
        logRecord.setInstant(WHEN);
        logRecord.setLoggerName("example.logger");
        logRecord.setParameters(parameters);
        return logRecord;
    }
}
