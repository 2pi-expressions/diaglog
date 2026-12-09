// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.logback;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxy;
import ch.qos.logback.core.Appender;
import ch.qos.logback.core.UnsynchronizedAppenderBase;
import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.DiagRecord;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Enriches Logback events while leaving delivery and layout to a caller-owned appender.
 */
public final class LogbackDiagLog {
    /**
     * Prevents instances of the adapter factory namespace.
     */
    private LogbackDiagLog() {
    }

    /**
     * Wraps a configured appender. Attach the wrapper once on the producer thread, before any async queue.
     * The caller owns starting and stopping both appenders.
     *
     * @param name wrapper name
     * @param capture capture hook for the active DiagLog manager
     * @param delegate appender that owns layout and destination
     *
     * @return wrapper to attach to the logger
     */
    public static Appender<ILoggingEvent> wrap(
        final String name, final DiagProviderCapture capture, final Appender<ILoggingEvent> delegate
    ) {
        final CaptureAppender wrapper = new CaptureAppender(capture, delegate);
        wrapper.setName(name);
        wrapper.setContext(delegate.getContext());
        return wrapper;
    }

    /**
     * Maps Logback's five operational levels to activation levels.
     *
     * @param level provider level
     *
     * @return corresponding DiagLog severity
     */
    private static DiagLevel severity(final Level level) {
        return switch (level.toInt()) {
            case Level.ERROR_INT -> DiagLevel.ERROR;
            case Level.WARN_INT -> DiagLevel.WARN;
            case Level.INFO_INT -> DiagLevel.INFO;
            case Level.DEBUG_INT -> DiagLevel.DEBUG;
            default -> DiagLevel.TRACE;
        };
    }

    /**
     * Projects levels that Logback does not represent directly; the exact level remains in event metadata.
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
            case ERROR, FATAL -> Level.ERROR;
        };
    }

    /**
     * Delivers enriched events and their prerequisites to the same appender.
     */
    private static final class CaptureAppender extends UnsynchronizedAppenderBase<ILoggingEvent> {
        /**
         * Captures original sequence and scope coordinates.
         */
        private final DiagProviderCapture capture;

        /**
         * Uses the caller's normal Logback delivery path.
         */
        private final Appender<ILoggingEvent> delegate;

        /**
         * Holds the selected producer-side capture and destination.
         *
         * @param capture adapter for the current manager
         * @param delegate downstream appender
         */
        private CaptureAppender(final DiagProviderCapture capture, final Appender<ILoggingEvent> delegate) {
            super();
            this.capture = Objects.requireNonNull(capture, "capture");
            this.delegate = Objects.requireNonNull(delegate, "delegate");
        }

        /**
         * Copies an event with enriched MDC, preserving its native template, arguments and throwable proxy.
         *
         * @param event original Logback event
         */
        @Override
        @SuppressWarnings("PMD.UseConcurrentHashMap") // No sharing until the replacement map is frozen.
        protected void append(final ILoggingEvent event) {
            final Map<String, String> metadata = capture.capture(
                event.getLoggerName(),
                severity(event.getLevel()),
                event.getInstant(),
                this::prerequisite
            );
            final Map<String, String> context = new LinkedHashMap<>(event.getMDCPropertyMap());
            context.keySet().removeIf(key -> key.startsWith("diaglog."));
            context.putAll(metadata);
            final EnrichedEvent copy = new EnrichedEvent(event.getThrowableProxy(), Map.copyOf(context));
            copy.setLoggerName(event.getLoggerName());
            copy.setLoggerContextRemoteView(event.getLoggerContextVO());
            copy.setInstant(event.getInstant());
            copy.setLevel(event.getLevel());
            copy.setThreadName(event.getThreadName());
            copy.setSequenceNumber(event.getSequenceNumber());
            copy.setMessage(event.getMessage());
            copy.setArgumentArray(event.getArgumentArray());
            copy.setKeyValuePairs(event.getKeyValuePairs());
            if (event.getMarkerList() != null) event.getMarkerList().forEach(copy::addMarker);
            if (event.hasCallerData()) copy.setCallerData(event.getCallerData());
            delegate.doAppend(copy);
        }

        /**
         * Writes a selected record before the external event without re-entering the logger.
         *
         * @param record dependency selected by the request
         */
        private void prerequisite(final DiagRecord record) {
            final Throwable failure = record.throwable();
            final EnrichedEvent event = new EnrichedEvent(
                failure == null ? null : new ThrowableProxy(failure), capture.selected(record)
            );
            event.setLoggerName(record.category());
            event.setLoggerContext((ch.qos.logback.classic.LoggerContext) getContext());
            event.setInstant(record.timestamp());
            event.setThreadName(record.threadName());
            event.setLevel(nativeLevel(record.level()));
            event.setMessage(DiagProviderCapture.lineText(record.message()));
            delegate.doAppend(event);
        }
    }

    /**
     * Retains arbitrary Logback throwable proxies alongside a frozen, replacement context map.
     */
    private static final class EnrichedEvent extends LoggingEvent {
        /**
         * The original Logback throwable view, if there is one.
         */
        private final @Nullable IThrowableProxy originalFailure;

        /**
         * Preserves the original exception representation and fixes the MDC before any async handoff.
         *
         * @param failure provider throwable view
         * @param context immutable enriched MDC
         */
        private EnrichedEvent(@Nullable final IThrowableProxy failure, final Map<String, String> context) {
            super();
            originalFailure = failure;
            setMDCPropertyMap(context);
        }

        /**
         * Returns the exception view already created on the producer thread.
         *
         * @return native throwable proxy, if present
         */
        @Override
        public @Nullable IThrowableProxy getThrowableProxy() {
            return originalFailure;
        }
    }
}
