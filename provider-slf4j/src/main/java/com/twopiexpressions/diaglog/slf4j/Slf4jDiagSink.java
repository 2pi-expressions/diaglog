// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.slf4j;

import com.twopiexpressions.diaglog.DiagAmbientContext;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.diaglog.DiagSink;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.spi.LoggingEventBuilder;
import org.slf4j.spi.NOPLoggingEventBuilder;

/**
 * Delivers selected records through the SLF4J 2.x API, and keeps DiagLog's context in the thread's MDC for events
 * that application code writes directly through SLF4J.
 */
@PackageAccess(reason = "The public factory chooses the context policy without exposing the destination's class.")
final class Slf4jDiagSink implements DiagSink, DiagAmbientContext {
    /**
     * Whether this sink repeats the effective context in the provider's MDC.
     */
    private final boolean fullContext;

    /**
     * Selects the provider's context projection.
     *
     * @param fullContext true for layouts which need complete per-event context
     */
    private Slf4jDiagSink(final boolean fullContext) {
        this.fullContext = fullContext;
    }

    /**
     * Creates an SLF4J sink for a compatibility policy chosen through the public factory.
     *
     * @param fullContext whether to repeat effective context at every event
     *
     * @return stateless sink for this context policy
     */
    @PackageAccess(reason = "The public factory supplies the sink without exposing its concrete class.")
    static DiagSink create(final boolean fullContext) {
        final String provider = System.getProperty("slf4j.provider");
        if (provider == null || provider.isBlank()) {
            throw new IllegalStateException(
                "Set -Dslf4j.provider to the selected SLF4J binding before using its DiagLog sink"
            );
        }
        return new Slf4jDiagSink(fullContext);
    }

    /**
     * Writes with the logger identified by the record category and restores the caller's MDC afterward.
     *
     * @param record selected diagnostic record
     */
    @Override
    public void write(final DiagRecord record) {
        Objects.requireNonNull(record, "record");
        final Logger logger = LoggerFactory.getLogger(DiagProviderCapture.lineText(record.category()));
        final LoggingEventBuilder enabled = Slf4jEvents.builder(logger, record.level());
        if (enabled instanceof NOPLoggingEventBuilder) {
            return;
        }
        final Map<String, String> previous = MDC.getCopyOfContextMap();
        try {
            MDC.setContextMap(Slf4jEvents.context(record, fullContext));
            DiagSink.forward(
                record,

                () ->
                Slf4jEvents.event(enabled, record).log(() -> DiagProviderCapture.lineText(record.message()))
            );
        } finally {
            restoreMdc(previous);
        }
    }

    /**
     * Saves the thread's MDC before an operation starts on it.
     *
     * @return the saved MDC, which {@link #restore} reinstates
     */
    @Override
    public Object save() {
        return new SavedMdc(MDC.getCopyOfContextMap());
    }

    /**
     * Replaces DiagLog's entries in the thread's MDC and keeps every entry that other code put there.
     *
     * @param previous names of the entries DiagLog set at the preceding transition
     * @param entries entries to set now
     */
    @Override
    public void replace(final Set<String> previous, final Map<String, String> entries) {
        final Map<String, String> current = MDC.getCopyOfContextMap();
        final LinkedHashMap<String, String> ambient = (
            current == null
            ? new LinkedHashMap<>() : new LinkedHashMap<>(current)
        );
        previous.forEach(ambient::remove);
        ambient.putAll(entries);
        MDC.setContextMap(ambient);
    }

    /**
     * Reinstates the MDC saved when the operation started on this thread, or clears it when nothing was saved.
     *
     * @param saved what {@link #save} returned
     */
    @Override
    public void restore(@Nullable final Object saved) {
        restoreMdc(saved instanceof SavedMdc mdc ? mdc.context() : null);
    }

    /**
     * Reinstates one MDC snapshot, distinguishing a thread that had no MDC map from one with an empty map.
     *
     * @param previous snapshot taken by SLF4J, or null when the thread had none
     */
    private static void restoreMdc(@Nullable final Map<String, String> previous) {
        if (previous == null) {
            MDC.clear();
        } else {
            MDC.setContextMap(previous);
        }
    }

    /**
     * The MDC saved when an operation started on a thread.
     *
     * @param context SLF4J's copy of the map, or null when the thread had none
     */
    private record SavedMdc(@Nullable Map<String, String> context) {
    }
}
