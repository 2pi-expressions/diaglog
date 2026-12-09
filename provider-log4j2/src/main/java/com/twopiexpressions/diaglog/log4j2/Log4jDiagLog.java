// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.log4j2;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.DiagRecord;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.AppenderControl;
import org.apache.logging.log4j.core.config.Property;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.message.SimpleMessage;
import org.apache.logging.log4j.util.SortedArrayStringMap;

/**
 * Enriches Log4j 2 events directly before they reach an application-owned appender.
 */
public final class Log4jDiagLog {
    /**
     * Prevents instances of the adapter factory namespace.
     */
    private Log4jDiagLog() {
    }

    /**
     * Wraps one already configured delegate. Install the returned appender once, on a synchronous logger upstream
     * of any async appender. The caller owns starting and stopping both appenders.
     *
     * @param name wrapper's configured name
     * @param capture capture hook for the active DiagLog manager
     * @param delegate downstream appender that owns layout and destination
     *
     * @return wrapper to register with the logger configuration
     */
    public static Appender wrap(final String name, final DiagProviderCapture capture, final Appender delegate) {
        return new CaptureAppender(name, capture, delegate);
    }

    /**
     * Converts native levels to the activation scale, retaining the original level in delegated events.
     *
     * @param level native event level
     *
     * @return DiagLog threshold level
     */
    private static DiagLevel severity(final Level level) {
        if (!level.isMoreSpecificThan(Level.DEBUG)) return DiagLevel.TRACE;
        if (!level.isMoreSpecificThan(Level.INFO)) return DiagLevel.DEBUG;
        if (!level.isMoreSpecificThan(Level.WARN)) return DiagLevel.INFO;
        if (!level.isMoreSpecificThan(Level.ERROR)) return DiagLevel.WARN;
        return level.isMoreSpecificThan(Level.FATAL) ? DiagLevel.FATAL : DiagLevel.ERROR;
    }

    /**
     * Converts selected DiagLog entries to levels understood by Log4j 2.
     *
     * @param level DiagLog event level
     *
     * @return native destination level
     */
    private static Level nativeLevel(final DiagLevel level) {
        return switch (level) {
            case FINEST, TRACE -> Level.TRACE;
            case DEBUG -> Level.DEBUG;
            case CONFIG, INFO -> Level.INFO;
            case WARN -> Level.WARN;
            case ERROR -> Level.ERROR;
            case FATAL -> Level.FATAL;
        };
    }

    /**
     * Sends enriched events and their prerequisites to the same native destination.
     */
    private static final class CaptureAppender extends AbstractAppender {
        /**
         * Captures coordinates from the producer thread.
         */
        private final DiagProviderCapture capture;

        /**
         * Preserves the delegate's native filtering and exception behavior.
         */
        private final AppenderControl delegate;

        /**
         * Connects the application-owned pipeline.
         *
         * @param name wrapper name
         * @param capture adapter for the current manager
         * @param delegate downstream appender
         */
        private CaptureAppender(final String name, final DiagProviderCapture capture, final Appender delegate) {
            super(name, null, null, /* ignoreExceptions= */ false, Property.EMPTY_ARRAY);
            this.capture = Objects.requireNonNull(capture, "capture");
            this.delegate = new AppenderControl(Objects.requireNonNull(delegate, "delegate"), null, null);
        }

        /**
         * Preserves native arguments and throwable, and replaces reserved context with DiagLog coordinates.
         *
         * @param event original Log4j 2 event
         */
        @Override
        public void append(final LogEvent event) {
            if (event.getThreadId() != Thread.currentThread().getId()) {
                throw new IllegalStateException("DiagLog must wrap an appender on the Log4j producer thread");
            }
            final org.apache.logging.log4j.core.time.Instant timestamp = event.getInstant();
            final Map<String, String> metadata = capture.capture(
                event.getLoggerName(),
                severity(event.getLevel()),
                Instant.ofEpochSecond(timestamp.getEpochSecond(), timestamp.getNanoOfSecond()),
                this::prerequisite
            );
            final SortedArrayStringMap fields = new SortedArrayStringMap(event.getContextData());
            event.getContextData().forEach((key, value) -> {
                if (key.startsWith("diaglog.")) fields.remove(key);
            });
            metadata.forEach(fields::putValue);
            fields.freeze();
            // Freeze the provider's reusable event before an asynchronous delegate can retain it.
            final Log4jLogEvent.Builder forwarded = new Log4jLogEvent.Builder(event.toImmutable()).setContextData(
                fields
            );
            if (Level.ERROR.equals(event.getLevel()) && "FATAL".equals(metadata.get("diaglog.level"))) {
                forwarded.setLevel(Level.FATAL);
            }
            delegate.callAppender(forwarded.build());
        }

        /**
         * Sends a selected DiagLog record straight to the delegate, avoiding recursive Log4j appender dispatch.
         *
         * @param record dependency selected before an external event
         */
        private void prerequisite(final DiagRecord record) {
            final SortedArrayStringMap fields = new SortedArrayStringMap(capture.selected(record));
            fields.freeze();
            delegate.callAppender(
                new Log4jLogEvent.Builder()
                .setLoggerName(record.category())
                .setLevel(nativeLevel(record.level()))
                .setTimeMillis(record.timestamp().toEpochMilli())
                .setThreadId(record.threadId())
                .setThreadName(record.threadName())
                .setContextData(fields)
                .setMessage(new SimpleMessage(DiagProviderCapture.lineText(record.message())))
                .setThrown(record.throwable())
                .build()
            );
        }
    }
}
