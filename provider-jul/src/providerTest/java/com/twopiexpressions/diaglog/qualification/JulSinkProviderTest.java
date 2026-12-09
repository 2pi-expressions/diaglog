// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.jul.JulDiagLog;
import example.diaglog.jul.JulSinkProducer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

/**
 * Uses actual JUL level selection and native throwable delivery from the JUL destination.
 */
final class JulSinkProviderTest {
    /**
     * Creates the test fixture used by JUnit.
     */
    JulSinkProviderTest() {
    }

    @Test
    void preservesConcreteJulLevelsAndSkipsDisabledMessages() {
        final Logger destination = Logger.getLogger(getClass().getName());
        final List<LogRecord> observed = new ArrayList<>();
        final Handler observer = new Handler() {
            @Override
            public void publish(final LogRecord record) {
                observed.add(record);
            }

            @Override
            public void flush() {
                // Nothing buffered by the observer.
            }

            @Override
            public void close() {
                // This handler owns no native resources.
            }
        };
        final boolean previousPropagation = destination.getUseParentHandlers();
        final Level previousLevel = destination.getLevel();
        destination.setUseParentHandlers(false);
        destination.addHandler(observer);
        try {
            final Instant time = Instant.parse("2026-01-01T12:00:00Z");
            final DiagLogger log = DiagLogManager.create(
                DiagLoggingConfiguration.defaults(), JulDiagLog.sink(), Clock.fixed(time, ZoneOffset.UTC)
            ).logger(getClass());
            destination.setLevel(Level.INFO);
            final AtomicInteger evaluated = new AtomicInteger();
            log.finestLazy(() -> {
                evaluated.incrementAndGet();
                return "filtered";
            });
            assertEquals(0, evaluated.get(), "a JUL-disabled record must not evaluate its message");
            assertEquals(0, observed.size(), "a JUL-disabled record must not reach the handler");
            destination.setLevel(Level.ALL);
            final Exception cause = new IllegalStateException("provider failure");
            for (final DiagLevel level : DiagLevel.values()) {
                log.logLazy(level, cause, level::name);
            }
            assertEquals(
                List.of(
                    Level.FINEST,
                    Level.FINER,
                    Level.FINE,
                    Level.CONFIG,
                    Level.INFO,
                    Level.WARNING,
                    Level.SEVERE,
                    Level.SEVERE
                ),
                observed.stream().map(LogRecord::getLevel).toList(),
                "the JDK must receive exact supported levels"
            );
            for (final LogRecord event : observed) {
                assertEquals(time, event.getInstant(), "the JDK must receive the original timestamp");
                assertSame(cause, event.getThrown(), "throwables must survive through the native path");
            }

            final DiagLoggingConfiguration capture = (
                DiagLoggingConfiguration.builder().captureCallSite(/* enabled= */ true).build()
            );
            final DiagLogger located = DiagLogManager.create(capture, JulDiagLog.sink()).logger(getClass());
            JulSinkProducer.write(located);
            final LogRecord locatedEvent = observed.getLast();
            assertEquals(9, observed.size(), "the unwrapped JUL destination must emit the new record");
            assertEquals(
                JulSinkProducer.class.getName(), locatedEvent.getSourceClassName(), "source class is the producer"
            );
            final String source = locatedEvent.getSourceMethodName();
            assertTrue(
                source.matches(".*\\.write\\(JulSinkProducer\\.java:[1-9][0-9]*\\)"),
                () -> "the destination should retain the producer method, file and line: " + source
            );
        } finally {
            destination.removeHandler(observer);
            destination.setUseParentHandlers(previousPropagation);
            destination.setLevel(previousLevel);
        }
    }
}
