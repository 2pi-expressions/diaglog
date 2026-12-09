// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.tinylog.TinylogDiagLog;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.tinylog.Level;
import org.tinylog.core.LogEntry;
import org.tinylog.core.LogEntryValue;
import org.tinylog.runtime.PreciseTimestamp;
import org.tinylog.writers.Writer;

/**
 * Verifies writer ownership and boundary checks that the ordinary TinyLog pipeline enforces upstream.
 */
final class TinylogWriterProviderTest {
    /**
     * Creates one isolated writer witness.
     */
    TinylogWriterProviderTest() {
    }

    @Test
    void refusesOffThreadAndNonEventInputsAndProtectsItsOwnCoordinates() throws Exception {
        final Destination destination = new Destination();
        final DiagLogManager manager = TinylogDiagLog.manager(DiagLoggingConfiguration.defaults(), destination);
        final Writer writer = TinylogDiagLog.wrap(manager.providerCapture(), destination);
        final Thread producer = Thread.currentThread();
        assertThrows(
            IllegalStateException.class,
            () -> writer.write(event(null, Level.INFO, null)),
            "an event without its producer identity cannot be enriched"
        );
        final Thread other = Thread.ofPlatform().unstarted(() -> { /* This thread is only a foreign identity. */ });
        assertThrows(
            IllegalStateException.class,
            () -> writer.write(event(other, Level.INFO, null)),
            "an off-thread event cannot inherit the caller's scope"
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> writer.write(event(producer, Level.OFF, null)),
            "OFF is a filter setting"
        );
        writer.write(event(producer, Level.INFO, null));
        writer.write(event(producer, Level.INFO, Map.of("diaglog.scope", "forged", "user", "valid")));
        assertEquals(2, destination.events.size(), "both accepted events must reach the selected writer");
        final Map<String, String> fields = destination.events.getLast().getContext();
        assertEquals("valid", fields.get("user"), "ordinary provider context must survive");
        assertFalse(fields.containsKey("diaglog.scope"), "native context must not invent DiagLog topology");

        writer.flush();
        writer.close();
        assertEquals(2, destination.flushes, "the wrapper flushes at both boundaries");
        assertEquals(0, destination.closes, "the application still owns the writer");
    }

    @Test
    void preservesCheckedDestinationFailures() {
        final Destination destination = new Destination();
        final IOException failure = new IOException("failed writer");
        destination.failure = failure;
        final AtomicReference<Exception> reported = new AtomicReference<>();
        final DiagLoggingConfiguration configuration = (
            DiagLoggingConfiguration.builder()
            .errorManager((kind, description, error) -> reported.set(error))
            .build()
        );
        final DiagLogManager manager = TinylogDiagLog.manager(configuration, destination);
        manager.logger(getClass()).info("attempt");
        final IllegalStateException refused = assertInstanceOf(
            IllegalStateException.class, reported.get(), "the error manager receives the destination failure"
        );
        assertSame(failure, refused.getCause(), "the original I/O failure must be available");
    }

    private static LogEntry event(
        @Nullable final Thread producer, final Level level, @Nullable final Map<String, String> fields
    ) {
        return new LogEntry(
            new PreciseTimestamp(), producer, fields, null, null, null, -1, null, level, "native", null
        );
    }

    private static final class Destination implements Writer {
        private final List<LogEntry> events = new ArrayList<>();
        private @Nullable IOException failure;
        private int flushes;
        private int closes;

        @Override
        public Set<LogEntryValue> getRequiredLogEntryValues() {
            return Set.of(LogEntryValue.CONTEXT);
        }

        @Override
        public void write(final LogEntry entry) throws IOException {
            if (failure != null) throw failure;
            events.add(entry);
        }

        @Override
        public void flush() {
            flushes++;
        }

        @Override
        public void close() {
            closes++;
        }
    }
}
