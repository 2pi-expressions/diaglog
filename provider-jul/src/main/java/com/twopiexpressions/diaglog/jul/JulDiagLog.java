// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.jul;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.diaglog.DiagSink;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.InvalidObjectException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serial;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.jspecify.annotations.Nullable;

/**
 * Writes DiagLog's records to JUL, and adds DiagLog metadata before JUL forwards a record to an application-owned
 * handler.
 */
public final class JulDiagLog {
    /**
     * Prevents instances of the adapter factory namespace.
     */
    private JulDiagLog() {
    }

    /**
     * Returns a destination that writes each record to the JUL logger named by its category. Unlike DiagLog's default
     * destination, which goes through the JDK's platform logging, it gives JUL the record's original time, its exact
     * level among JUL's seven, and its call site as the source when call sites are captured.
     *
     * @return
     *     stateless destination to pass to {@code DiagLogging.initialize(...)} or {@code DiagLogManager.create(...)}
     */
    public static DiagSink sink() {
        return JulDiagSink.INSTANCE;
    }

    /**
     * Wraps a configured handler. Register the wrapper once on the producer thread. It delegates flush but leaves
     * destination ownership and closing to the caller.
     *
     * @param capture capture hook for the active DiagLog manager
     * @param delegate downstream JUL handler
     *
     * @return handler to register with JUL
     */
    public static Handler wrap(final DiagProviderCapture capture, final Handler delegate) {
        return new CaptureHandler(capture, delegate);
    }

    /**
     * Installs an original-record layout on a JUL handler while leaving its output and rotation with JUL.
     * Install once at startup before the handler writes its first record. Use an exclusive handler for this
     * recording, and register the returned wrapper in place of its delegate.
     *
     * @param capture typed capture hook obtained from the initialized manager
     * @param delegate application-owned JUL destination
     * @param header layout header without a newline, written by JUL at the start of each segment
     * @param layout renderer of one original record, without a terminating newline
     *
     * @return handler to register with JUL
     */
    public static Handler wrapWithText(
        final DiagProviderCapture capture,
        final Handler delegate,
        final String header,
        final Function<DiagRecord, String> layout
    ) {
        return new JulTextDestination(delegate, header, layout).captureNative(capture);
    }

    /**
     * Reads the structured fields of an enriched record in a downstream formatter or handler.
     *
     * @param record candidate record
     *
     * @return immutable metadata, empty for ordinary JUL records
     */
    public static Map<String, String> fields(final LogRecord record) {
        return record instanceof EnrichedRecord enriched ? enriched.fields : Map.of();
    }

    /**
     * Maps JUL's ordered severity, including custom levels, to the DiagLog activation scale.
     *
     * @param level native severity
     *
     * @return equivalent DiagLog level
     */
    @PackageAccess(reason = "The compact destination uses the same JUL severity thresholds.")
    static DiagLevel severity(final Level level) {
        final int value = level.intValue();
        if (value < Level.FINER.intValue()) return DiagLevel.FINEST;
        if (value < Level.FINE.intValue()) return DiagLevel.TRACE;
        if (value < Level.CONFIG.intValue()) return DiagLevel.DEBUG;
        if (value < Level.INFO.intValue()) return DiagLevel.CONFIG;
        if (value < Level.WARNING.intValue()) return DiagLevel.INFO;
        return value < Level.SEVERE.intValue() ? DiagLevel.WARN : DiagLevel.ERROR;
    }

    /**
     * Maps selected prerequisites back to JUL without routing them through a logger.
     *
     * @param level diagnostic severity
     *
     * @return native level for the delegate
     */
    @PackageAccess(reason = "Both JUL destinations deliver selected structural records on the same scale.")
    static Level nativeLevel(final DiagLevel level) {
        return switch (level) {
            case FINEST -> Level.FINEST;
            case TRACE -> Level.FINER;
            case DEBUG -> Level.FINE;
            case CONFIG -> Level.CONFIG;
            case INFO -> Level.INFO;
            case WARN -> Level.WARNING;
            case ERROR, FATAL -> Level.SEVERE;
        };
    }

    /**
     * Copies provider metadata needed by downstream handlers and the legacy formatters.
     *
     * @param event original native record
     * @param copy new record with the selected message and level
     */
    @PackageAccess(reason = "Both JUL adapters preserve the native LogRecord coordinates on delivery.")
    static void copyMetadata(final LogRecord event, final LogRecord copy) {
        copy.setLoggerName(event.getLoggerName());
        copy.setResourceBundleName(event.getResourceBundleName());
        copy.setResourceBundle(event.getResourceBundle());
        copy.setInstant(event.getInstant());
        copy.setSequenceNumber(event.getSequenceNumber());
        copy.setLongThreadID(event.getLongThreadID());
        copy.setSourceClassName(event.getSourceClassName());
        copy.setSourceMethodName(event.getSourceMethodName());
        final Object[] parameters = event.getParameters();
        if (parameters != null) copy.setParameters(parameters.clone());
        copy.setThrown(event.getThrown());
    }

    /**
     * Producer-side handler; buffers and I/O remain the responsibility of the native delegate.
     */
    private static final class CaptureHandler extends Handler {
        /**
         * Capture of original event coordinates.
         */
        private final DiagProviderCapture capture;

        /**
         * The user's configured delivery path.
         */
        private final Handler delegate;

        /**
         * Connects native capture to the selected destination.
         *
         * @param capture capture hook for the current manager
         * @param delegate application-owned handler
         */
        private CaptureHandler(final DiagProviderCapture capture, final Handler delegate) {
            super();
            this.capture = Objects.requireNonNull(capture, "capture");
            this.delegate = Objects.requireNonNull(delegate, "delegate");
        }

        /**
         * Captures on the calling JUL thread before forwarding the record to the delegate.
         *
         * @param event provider-owned record; JUL permits null to be ignored
         */
        @Override
        public void publish(@Nullable final LogRecord event) {
            if (event == null || !isLoggable(event) || !delegate.isLoggable(event)) return;
            if (event.getLongThreadID() != Thread.currentThread().getId()) {
                throw new IllegalStateException("DiagLog must wrap a JUL handler on the producer thread");
            }
            final String category = Objects.requireNonNullElse(event.getLoggerName(), "jul");
            final Map<String, String> context = capture.capture(
                category,
                severity(event.getLevel()),
                event.getInstant(),
                this::prerequisite
            );
            final String forwarded = capture.forwardedText(category);
            final String message = forwarded == null ? event.getMessage() : forwarded;
            final Level level = forwarded == null ? event.getLevel() : nativeLevel(
                DiagLevel.valueOf(context.get("diaglog.level"))
            );
            final EnrichedRecord copy = new EnrichedRecord(level, message, context);
            copyMetadata(event, copy);
            delegate.publish(copy);
        }

        /**
         * Forwards one original DiagLog dependency to the destination.
         *
         * @param record selected diagnostic event
         */
        private void prerequisite(final DiagRecord record) {
            final EnrichedRecord event = new EnrichedRecord(
                nativeLevel(record.level()), DiagProviderCapture.lineText(record.message()), capture.selected(record)
            );
            event.setLoggerName(record.category());
            event.setInstant(record.timestamp());
            event.setLongThreadID(record.threadId());
            event.setThrown(record.throwable());
            delegate.publish(event);
        }

        /**
         * Flushes the downstream destination.
         */
        @Override
        public void flush() {
            delegate.flush();
        }

        /**
         * Flushes without taking ownership of the delegate's lifecycle.
         */
        @Override
        public void close() {
            flush();
        }
    }

    /**
     * Live enriched event. Serialization is excluded because diagnostic data may only be encoded by a chosen layout.
     */
    private static final class EnrichedRecord extends LogRecord {
        /**
         * Required by the JUL base type, although these records cannot be serialized.
         */
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Preserves application and DiagLog metadata for downstream formatters.
         */
        private final transient Map<String, String> fields;

        /**
         * Carries provider metadata alongside the unformatted JUL message.
         *
         * @param level native severity
         * @param message provider message/template, if any
         * @param fields immutable enriched context
         */
        private EnrichedRecord(final Level level, @Nullable final String message, final Map<String, String> fields) {
            super(level, message);
            this.fields = Map.copyOf(fields);
        }

        /**
         * Forbids Java object serialization of this live event.
         *
         * @param out serialization driver
         *
         * @throws InvalidObjectException always
         */
        @Serial
        private void writeObject(final ObjectOutputStream out) throws InvalidObjectException {
            throw new InvalidObjectException("encode enriched logs using an explicit JUL formatter");
        }

        /**
         * Forbids restoring these events by deserialization.
         *
         * @param in serialization driver
         *
         * @throws InvalidObjectException always
         */
        @Serial
        private void readObject(final ObjectInputStream in) throws InvalidObjectException {
            throw new InvalidObjectException("enriched JUL records cannot be deserialized");
        }
    }
}
