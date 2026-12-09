// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.tinylog;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.tinylog.Level;
import org.tinylog.core.LogEntry;
import org.tinylog.core.LogEntryValue;
import org.tinylog.runtime.PreciseTimestamp;
import org.tinylog.writers.Writer;

/**
 * Enriches synchronous TinyLog events before the selected writer applies its layout.
 */
@PackageAccess(
    reason = "The TinyLog adapter factories construct the writer without publishing its implementation type."
)
final class CaptureWriter implements Writer {
    /**
     * Resolves coordinates and retained scopes on the producer thread.
     */
    private final DiagProviderCapture capture;

    /**
     * Provider-owned output and layout.
     */
    private final Writer delegate;

    /**
     * Fields the actual TinyLog pipeline must populate for this writer.
     */
    private final Set<LogEntryValue> required;

    /**
     * Adds the capture requirements to those of the selected destination.
     *
     * @param capture manager's provider hook
     * @param delegate TinyLog output writer
     */
    @PackageAccess(reason = "The public adapter factory supplies the destination and manager for this internal writer.")
    CaptureWriter(final DiagProviderCapture capture, final Writer delegate) {
        this.capture = Objects.requireNonNull(capture, "capture");
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        final Set<LogEntryValue> requested = EnumSet.of(
            LogEntryValue.DATE, LogEntryValue.THREAD, LogEntryValue.LEVEL, LogEntryValue.TAG
        );
        requested.addAll(delegate.getRequiredLogEntryValues());
        required = Set.copyOf(requested);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Set<LogEntryValue> getRequiredLogEntryValues() {
        return required;
    }

    /**
     * Enriches a native event after replaying any retained prerequisites to the same destination.
     *
     * @param entry native provider entry
     *
     * @throws Exception when the underlying TinyLog writer fails
     */
    @Override
    @SuppressWarnings("PMD.UseConcurrentHashMap") // This mutable projection remains local until frozen.
    public void write(final LogEntry entry) throws Exception {
        final Thread producer = entry.getThread();
        if (producer == null || producer.getId() != Thread.currentThread().getId()) {
            throw new IllegalStateException("DiagLog must wrap a TinyLog writer on its producer thread");
        }
        final String category = Objects.requireNonNullElse(entry.getTag(), "tinylog");
        final Map<String, String> fields = new LinkedHashMap<>();
        final Map<String, String> nativeContext = entry.getContext();
        if (nativeContext != null) {
            nativeContext.forEach((key, value) -> {
                if (!key.startsWith("diaglog.")) fields.put(key, value);
            });
        }
        fields.putAll(capture.capture(
            category,
            diagnosticLevel(entry.getLevel()),
            entry.getTimestamp().toInstant(),
            this::writeSelected
        ));
        delegate.write(new LogEntry(
            entry.getTimestamp(),
            entry.getThread(),
            Map.copyOf(fields),
            entry.getClassName(),
            entry.getMethodName(),
            entry.getFileName(),
            entry.getLineNumber(),
            entry.getTag(),
            entry.getLevel(),
            entry.getMessage(),
            entry.getException()
        ));
    }

    /**
     * Passes an original DiagLog event to TinyLog, preserving logical severity in the context map.
     *
     * @param record selected DiagLog event
     */
    // TinyLog Writer declares checked Exception.
    @PackageAccess(reason = "The TinyLog sink and native prerequisite path delegate through the same writer mapping.")
    @SuppressWarnings({ "PMD.AvoidCatchingGenericException", "JavaInstantGetSecondsGetNano" })
    void writeSelected(final DiagRecord record) {
        final Instant time = record.timestamp();
        final StackTraceElement location = record.callSite();
        try {
            delegate.write(new LogEntry(
                new PreciseTimestamp(time.toEpochMilli(), time.getNano() % 1_000_000),
                Thread.currentThread(),
                capture.selected(record),
                location == null ? record.category() : location.getClassName(),
                location == null ? null : location.getMethodName(),
                location == null ? null : location.getFileName(),
                location == null ? -1 : location.getLineNumber(),
                null,
                nativeLevel(record.level()),
                DiagProviderCapture.lineText(record.message()),
                record.throwable()
            ));
        } catch (final Exception failure) {
            throw new IllegalStateException("TinyLog writer could not deliver a DiagLog record", failure);
        }
    }

    /**
     * Maps TinyLog's concrete severities onto the activation scale.
     *
     * @param level native severity
     *
     * @return the corresponding DiagLog severity
     */
    private static DiagLevel diagnosticLevel(final Level level) {
        return switch (level) {
            case TRACE -> DiagLevel.TRACE;
            case DEBUG -> DiagLevel.DEBUG;
            case INFO -> DiagLevel.INFO;
            case WARN -> DiagLevel.WARN;
            case ERROR -> DiagLevel.ERROR;
            case OFF -> throw new IllegalArgumentException("TinyLog OFF is not an event severity");
        };
    }

    /**
     * Projects DiagLog severities without introducing provider-specific levels into the API.
     *
     * @param level original diagnostic severity
     *
     * @return TinyLog severity used by its writer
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
     * {@inheritDoc}
     */
    @Override
    public void flush() throws Exception {
        delegate.flush();
    }

    /**
     * Flushes the borrowed writer. Its original owner remains responsible for closing it.
     *
     * @throws Exception when flushing fails
     */
    @Override
    public void close() throws Exception {
        flush();
    }
}
