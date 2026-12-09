// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.jul;

import com.twopiexpressions.diaglog.DiagContext;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.diaglog.DiagSink;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.logging.ErrorManager;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.jspecify.annotations.Nullable;

/**
 * Sends selected records directly to a dedicated JUL handler. The application retains ownership of the handler,
 * including its encoding, rotation and closing. Install before the handler receives its first record.
 */
public final class JulTextDestination implements DiagSink {
    /**
     * Application-owned destination.
     */
    private final Handler delegate;

    /**
     * Policy for the delegate's level and filter.
     */
    private final Filtering filtering;

    /**
     * Formatter that supplies the segment header and preserves each rendered line.
     */
    private final TextFormatter formatter;

    /**
     * Renderer for destinations that use DiagLog fields alone.
     */
    private final @Nullable Function<DiagRecord, String> layout;

    /**
     * Renderer with optional typed provider fields.
     */
    private final @Nullable BiFunction<DiagRecord, DiagContext, String> providerLayout;

    /**
     * Installs the compact layout with JUL handler filtering disabled.
     *
     * @param delegate dedicated handler
     * @param header segment header without a newline
     * @param layout renderer of one physical line without a newline
     */
    public JulTextDestination(
        final Handler delegate, final String header, final Function<DiagRecord, String> layout
    ) {
        this(delegate, header, layout, Filtering.DISABLE);
    }

    /**
     * Installs the compact layout with the specified native handler policy.
     *
     * @param delegate dedicated handler
     * @param header segment header without a newline
     * @param layout renderer of one physical line without a newline
     * @param filtering policy for the handler's filtering
     */
    public JulTextDestination(
        final Handler delegate,
        final String header,
        final Function<
            DiagRecord, String
        > layout,
        final Filtering filtering
    ) {
        this(delegate, header, Objects.requireNonNull(layout, "layout"), filtering, null);
    }

    /**
     * Installs the selected recording writer and policy.
     *
     * @param delegate dedicated handler
     * @param header segment header without a newline
     * @param layout renderer for DiagLog fields alone
     * @param filtering policy for the handler's filtering
     * @param providerLayout renderer that receives native fields
     */
    private JulTextDestination(
        final Handler delegate,
        final String header,
        @Nullable final Function<DiagRecord, String> layout,
        final Filtering filtering,
        @Nullable final BiFunction<DiagRecord, DiagContext, String> providerLayout
    ) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.filtering = Objects.requireNonNull(filtering, "filtering");
        this.layout = layout;
        this.providerLayout = providerLayout;
        formatter = new TextFormatter(header);
        delegate.setFormatter(formatter);
        if (filtering == Filtering.DISABLE) {
            delegate.setLevel(Level.ALL);
            delegate.setFilter(null);
        }
    }

    /**
     * Installs a layout that also gets typed JUL fields. The capture wrapper supplies the original JUL level and
     * a source coordinate when available. Direct DiagLog delivery supplies the level projected for the handler.
     *
     * @param delegate dedicated handler
     * @param header segment header without a newline
     * @param providerLayout renderer of one physical line, using a selected record and native fields
     * @param filtering policy for the handler's filtering
     *
     * @return configured compact destination
     */
    public static JulTextDestination withProviderFields(
        final Handler delegate,
        final String header,
        final BiFunction<DiagRecord, DiagContext, String> providerLayout,
        final Filtering filtering
    ) {
        return new JulTextDestination(
            delegate, header, null, filtering, Objects.requireNonNull(providerLayout, "providerLayout")
        );
    }

    /**
     * Delivers a record already selected by DiagLog without another logger-level admission decision.
     *
     * @param record original diagnostic event
     */
    @Override
    public void write(final DiagRecord record) {
        publish(record, JulDiagLog.nativeLevel(record.level()), null);
    }

    /**
     * Connects direct JUL calls to the same recording. Register this handler once, on the synchronous path of
     * the native events. Use this destination itself as the DiagLog sink for the recording.
     *
     * @param capture hook from the manager using this destination
     *
     * @return JUL handler that captures native events admitted by their loggers
     */
    public Handler captureNative(final DiagProviderCapture capture) {
        return new NativeEvents(capture);
    }

    /**
     * Renders a typed event and tells the JUL handler to publish its complete line.
     *
     * @param record original diagnostic event
     * @param severity level the delegate receives
     * @param original native event, if there is one
     */
    @SuppressWarnings("PMD.GuardLogStatement") // ErrorManager is a failure callback, and the policy guards it.
    private void publish(final DiagRecord record, final Level severity, @Nullable final LogRecord original) {
        final String line = (
            providerLayout == null
            ? Objects.requireNonNull(layout).apply(record) : providerLayout.apply(record, fields(severity, original))
        );
        final LogRecord event = new LogRecord(severity, line);
        event.setLoggerName(record.category());
        event.setInstant(record.timestamp());
        event.setSequenceNumber(record.sequence());
        event.setLongThreadID(record.threadId());
        event.setThrown(record.throwable());
        if (original == null) {
            final StackTraceElement site = record.callSite();
            event.setSourceClassName(site == null ? record.category() : site.getClassName());
            event.setSourceMethodName(site == null ? null : site.getMethodName());
        } else {
            JulDiagLog.copyMetadata(original, event);
        }
        if (filtering == Filtering.RESPECT_AND_REPORT && !delegate.isLoggable(event)) {
            delegate.getErrorManager().error(
                "JUL filtered DiagLog sequence #" + record.sequence() + " (" + record.kind() + ')',
                null,
                ErrorManager.WRITE_FAILURE
            );
            return;
        }
        delegate.publish(event);
    }

    /**
     * Prepares the fields a compact layout can retain from JUL.
     *
     * @param severity original or projected JUL level at this destination
     * @param original native input, if available
     *
     * @return typed provider fields
     */
    private static DiagContext fields(final Level severity, @Nullable final LogRecord original) {
        final DiagContext fields = DiagContext.copyOf(Map.of(
            "backend", "jul", "level", severity.getName(), "levelValue", severity.intValue()
        ));
        if (original == null) {
            return fields;
        }
        final String sourceClass = original.getSourceClassName();
        if (sourceClass == null || sourceClass.isBlank()) {
            return fields;
        }
        final String sourceMethod = original.getSourceMethodName();
        final String source = (
            sourceMethod == null || sourceMethod.isBlank()
            ? sourceClass : sourceClass + '.' + sourceMethod
        );
        return fields.with("callSite", source);
    }

    /**
     * Sets how a dedicated compact destination handles JUL's configured handler filters.
     */
    public enum Filtering {
        /**
         * Sets the dedicated handler to ALL and clears its custom filter during installation.
         */
        DISABLE,

        /**
         * Keeps the handler's configured level and filter.
         */
        RESPECT,

        /**
         * Keeps the filter and reports a selected event refused by the handler's loggability check to its error
         * manager.
         */
        RESPECT_AND_REPORT,
    }

    /**
     * Adds provider-native observations on their producer thread.
     */
    private final class NativeEvents extends Handler {
        /**
         * Runtime hook for original event coordinates.
         */
        private final DiagProviderCapture capture;

        /**
         * Registers with JUL using the runtime of the direct sink.
         *
         * @param capture manager's capture hook
         */
        private NativeEvents(final DiagProviderCapture capture) {
            super();
            this.capture = Objects.requireNonNull(capture, "capture");
            setLevel(Level.ALL);
        }

        /**
         * Captures eligible direct JUL records and sends any prerequisites through the same destination.
         *
         * @param event provider event, if any
         */
        @Override
        public void publish(@Nullable final LogRecord event) {
            if (event == null || !isLoggable(event)) {
                return;
            }
            if (filtering != Filtering.DISABLE && !delegate.isLoggable(event)) {
                return;
            }
            if (event.getLongThreadID() != Thread.currentThread().getId()) {
                throw new IllegalStateException("DiagLog must wrap a JUL handler on the producer thread");
            }
            final Level severity = event.getLevel();
            final DiagRecord captured = capture.captureRecord(
                Objects.requireNonNullElse(event.getLoggerName(), "jul"),
                JulDiagLog.severity(severity),
                event.getInstant(),
                JulTextDestination.this::write,
                () -> Objects.requireNonNullElse(formatter.formatMessage(event), ""),
                event.getThrown()
            );
            JulTextDestination.this.publish(captured, severity, event);
        }

        /**
         * Flushes the dedicated destination.
         */
        @Override
        public void flush() {
            delegate.flush();
        }

        /**
         * Flushes native capture without closing the application-owned handler.
         */
        @Override
        public void close() {
            flush();
        }
    }

    /**
     * Supplies the header and writes the already formatted line.
     */
    private static final class TextFormatter extends Formatter {
        /**
         * Header including its newline.
         */
        private final String header;

        /**
         * Prepares the first line of each rotation.
         *
         * @param header segment header without a newline
         */
        private TextFormatter(final String header) {
            super();
            this.header = Objects.requireNonNull(header, "header") + '\n';
        }

        /**
         * Returns the first line of each segment.
         *
         * @param handler provider destination opening the segment
         *
         * @return complete header line
         */
        @Override
        public String getHead(final Handler handler) {
            return header;
        }

        /**
         * Returns the prepared line with a terminator.
         *
         * @param record provider record carrying the complete line as its message
         *
         * @return one complete line
         */
        @Override
        public String format(final LogRecord record) {
            return record.getMessage() + '\n';
        }
    }
}
