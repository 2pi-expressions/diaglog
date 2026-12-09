// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import example.diaglog.runtime.PlatformProducer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

/**
 * Observes the default destination through the backend that the JDK's platform logging uses when the application
 * installs none, which is the JDK's own logging.
 */
final class PlatformDiagSinkTest {
    /**
     * Categories of the records this test writes: its own and the structural ones.
     */
    private static final List<String> CATEGORIES = List.of(
        PlatformDiagSinkTest.class.getName(), "diaglog.request", "diaglog.scope", "diaglog.context"
    );

    /**
     * The original time given to every record by the fixed clock.
     */
    private static final Instant TIME = Instant.parse("2026-01-01T12:00:00Z");

    /**
     * Creates the test fixture used by JUnit.
     */
    PlatformDiagSinkTest() {
    }

    @Test
    void writesTheFieldsBeforeTheMessageAtThePlatformLevels() {
        final List<LogRecord> observed = new CopyOnWriteArrayList<>();
        final Observation previous = observe(observed);
        final Logger destination = Logger.getLogger(getClass().getName());
        try {
            final DiagLogger log = DiagLogManager.create(
                DiagLoggingConfiguration.defaults(), PlatformDiagSink.INSTANCE, Clock.fixed(TIME, ZoneOffset.UTC)
            ).logger(getClass());
            destination.setLevel(Level.INFO);
            final AtomicInteger evaluated = new AtomicInteger();
            log.finestLazy(() -> {
                evaluated.incrementAndGet();
                return "filtered";
            });
            assertEquals(0, evaluated.get(), "a disabled record must not evaluate its message");
            assertTrue(observed.isEmpty(), "a disabled record must not reach the backend");

            destination.setLevel(Level.ALL);
            final Exception cause = new IllegalStateException("provider failure");
            for (final DiagLevel level : DiagLevel.values()) {
                log.logLazy(level, cause, level::name);
            }
            assertEquals(
                List.of(
                    Level.FINER,
                    Level.FINER,
                    Level.FINE,
                    Level.INFO,
                    Level.INFO,
                    Level.WARNING,
                    Level.SEVERE,
                    Level.SEVERE
                ),
                observed.stream().map(LogRecord::getLevel).toList(),
                "the platform's five levels reach the JDK backend"
            );
            final Iterator<LogRecord> records = observed.iterator();
            for (final DiagLevel written : DiagLevel.values()) {
                final LogRecord record = records.next();
                final String level = written.name();
                final String message = record.getMessage();
                assertTrue(
                    message.startsWith("diaglog.timestamp=2026-01-01T12:00:00Z diaglog.sequence="),
                    () -> "the original time leads the message: " + message
                );
                assertTrue(
                    message.contains(" diaglog.level=" + level + " diaglog.kind=MESSAGE ")
                    && message.endsWith(" " + level),

                    () -> "the exact level precedes the message: " + message
                );
                assertSame(cause, record.getThrown(), "the throwable stays separate");
            }
        } finally {
            restore(previous);
        }
    }

    @Test
    void writesTheCallSiteNestingAndContextChanges() {
        final List<LogRecord> observed = new CopyOnWriteArrayList<>();
        final Observation previous = observe(observed);
        try {
            final DiagLoggingConfiguration located = (
                DiagLoggingConfiguration.builder().captureCallSite(/* enabled= */ true).build()
            );
            final DiagLogger log = DiagLogManager.create(located, PlatformDiagSink.INSTANCE).logger(getClass());
            PlatformProducer.write(log);
            assertTrue(
                observed.getLast().getMessage().contains(
                    " diaglog.callSite=example.diaglog.runtime.PlatformProducer.write(PlatformProducer.java:"
                ),
                () -> "the call site names the producer: " + observed.getLast().getMessage()
            );

            try (
                DiagScope request = (
                    log.withContext(DiagContext.of("tenant", "north").with("obsolete", true)).openScope("operation")
                );
                DiagScope outer = log.openScope("outer");
                DiagScope inner = log.openScope("inner")
            ) {
                assertTrue(
                    request.sequence() < outer.sequence() && outer.sequence() < inner.sequence(),
                    "the scopes nest in order"
                );
                request.activate();
                log.info("inside");
            }
            final List<String> messages = new ArrayList<>(observed.stream().map(LogRecord::getMessage).toList());
            assertTrue(
                messages.stream().anyMatch(text -> text.contains(" context.additions={tenant=north, obsolete=true}")),
                () -> "the request opening carries its context: " + messages
            );
            assertTrue(
                messages.stream().anyMatch(
                    text -> text.contains(" diaglog.request=") && text.contains(" diaglog.scope=")
                    && text.contains(" diaglog.outerScope=")
                ),
                () -> "a nested record carries its request, scope and enclosing scope: " + messages
            );

            try (DiagScope request = log.withContext(DiagContext.of("tenant", "north")).openScope("operation")) {
                request.changeContext(DiagContextChange.of(DiagContext.empty(), Set.of("tenant")));
                request.activate();
            }
            final List<String> changes = observed.stream().map(LogRecord::getMessage).toList();
            assertTrue(
                changes.stream().anyMatch(text -> text.contains(" context.removals=[tenant]")),
                () -> "a context change carries its removals: " + changes
            );
        } finally {
            restore(previous);
        }
    }

    /**
     * Sends every record of the test's categories to one list, at every level, and nowhere else.
     *
     * @param observed list that receives the records
     *
     * @return the recorder and each logger's previous level, for {@link #restore}
     */
    private static Observation observe(final List<LogRecord> observed) {
        final Handler recorder = new Handler() {
            @Override
            public void publish(final LogRecord record) {
                observed.add(record);
            }

            @Override
            public void flush() {
                // Nothing buffered by the recorder.
            }

            @Override
            public void close() {
                // The recorder owns no native resources.
            }
        };
        final LinkedHashMap<Logger, Level> levels = new LinkedHashMap<>();
        for (final String category : CATEGORIES) {
            final Logger logger = Logger.getLogger(category);
            levels.put(logger, logger.getLevel());
            logger.setLevel(Level.ALL);
            logger.setUseParentHandlers(false);
            logger.addHandler(recorder);
        }
        return new Observation(recorder, levels);
    }

    /**
     * Returns the observed loggers to their previous state.
     *
     * @param previous what {@link #observe} returned
     */
    private static void restore(final Observation previous) {
        previous.levels().forEach((logger, level) -> {
            logger.removeHandler(previous.recorder());
            logger.setUseParentHandlers(true);
            logger.setLevel(level);
        });
    }

    /**
     * The handler installed by {@link #observe} and the levels it replaced.
     *
     * @param recorder handler added to every observed logger
     * @param levels each observed logger's level before the test
     */
    private record Observation(Handler recorder, Map<Logger, Level> levels) {
    }
}
