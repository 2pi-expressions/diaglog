// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.slf4j;

import com.twopiexpressions.diaglog.DiagFields;
import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.diaglog.DiagValue;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.spi.LoggingEventBuilder;

/**
 * Turns one DiagLog record into an SLF4J event and the MDC that accompanies it.
 */
@PackageAccess(reason = "Only the SLF4J destination builds events; applications see neither class.")
final class Slf4jEvents {
    /**
     * Prevents instances of the stateless translation.
     */
    private Slf4jEvents() {
    }

    /**
     * Selects the matching fluent SLF4J level. Fatal intentionally maps to error plus a key/value marker.
     *
     * @param logger category logger
     * @param level diagnostic level
     *
     * @return enabled or no-op fluent event builder supplied by SLF4J
     */
    @PackageAccess(reason = "The destination asks for the builder first, to skip a record its binding disables.")
    static LoggingEventBuilder builder(final Logger logger, final DiagLevel level) {
        return switch (level) {
            case FINEST, TRACE -> logger.atTrace();
            case DEBUG -> logger.atDebug();
            case CONFIG, INFO -> logger.atInfo();
            case WARN -> logger.atWarn();
            case ERROR, FATAL -> logger.atError();
        };
    }

    /**
     * Builds the MDC projection for one selected record.
     *
     * @param record selected record
     * @param fullContext whether to repeat the complete effective context
     *
     * @return mutable map consumed immediately by SLF4J
     */
    @PackageAccess(reason = "The destination installs this projection around its call into SLF4J.")
    static LinkedHashMap<String, String> context(final DiagRecord record, final boolean fullContext) {
        final LinkedHashMap<String, String> projected = (
            fullContext
            ? escaped(record.context().values())
            : new LinkedHashMap<>()
        );
        projected.put(DiagFields.SEQUENCE, Long.toString(record.sequence()));
        projected.put(DiagFields.LEVEL, record.level().name());
        projected.put(DiagFields.KIND, record.kind().name());
        putCoordinate(projected, DiagFields.REQUEST, record.requestSequence());
        putCoordinate(projected, DiagFields.SCOPE, record.scopeSequence());
        return projected;
    }

    /**
     * Builds the structured event for one selected record.
     *
     * @param enabled provider event builder that accepted this severity
     * @param record selected record
     *
     * @return fluent event awaiting its lazy message
     */
    @PackageAccess(reason = "The destination logs the event inside DiagLog's forwarding call.")
    static LoggingEventBuilder event(final LoggingEventBuilder enabled, final DiagRecord record) {
        LoggingEventBuilder event = (
            enabled
            .addKeyValue(DiagFields.TIMESTAMP, record.timestamp())
            .addKeyValue(DiagFields.SEQUENCE, record.sequence())
            .addKeyValue(DiagFields.LEVEL, record.level())
            .addKeyValue(DiagFields.KIND, record.kind())
        );
        event = addCoordinate(event, DiagFields.REQUEST, record.requestSequence());
        event = addCoordinate(event, DiagFields.SCOPE, record.scopeSequence());

        final Throwable failure = record.throwable();
        if (failure != null) {
            event = event.setCause(failure);
        }
        final StackTraceElement callSite = record.callSite();
        if (callSite != null) event = event.addKeyValue(DiagFields.CALL_SITE, callSite.toString());
        if (record.level() == DiagLevel.FATAL) {
            event = event.addKeyValue("fatal", true);
        }
        if (!record.contextChange().additions().isEmpty()) {
            event = event.addKeyValue(DiagFields.CONTEXT_ADDITIONS, escaped(record.contextChange().additions()));
        }
        if (!record.contextChange().removals().isEmpty()) {
            event = event.addKeyValue(DiagFields.CONTEXT_REMOVALS, record.contextChange().removals());
        }
        return addCoordinate(event, DiagFields.OUTER_SCOPE, record.outerScopeSequence());
    }

    /**
     * Adds a nonzero coordinate to an MDC projection.
     *
     * @param context projection being assembled
     * @param key structural coordinate key
     * @param coordinate structural coordinate, or zero when absent
     */
    private static void putCoordinate(
        final Map<String, String> context,
        final String key,
        final long coordinate
    ) {
        if (coordinate != 0) {
            context.put(key, Long.toString(coordinate));
        }
    }

    /**
     * Adds a nonzero coordinate to a structured event.
     *
     * @param event event being assembled
     * @param key structural coordinate key
     * @param coordinate structural coordinate, or zero when absent
     *
     * @return original or enriched fluent event
     */
    private static LoggingEventBuilder addCoordinate(
        final LoggingEventBuilder event,
        final String key,
        final long coordinate
    ) {
        return coordinate == 0 ? event : event.addKeyValue(key, coordinate);
    }

    /**
     * Copies and escapes context values before they enter text-oriented logging providers.
     *
     * @param values original structured context values
     *
     * @return insertion-ordered values safe for one-line rendering
     */
    private static LinkedHashMap<String, String> escaped(final Map<String, DiagValue> values) {
        final LinkedHashMap<String, String> result = new LinkedHashMap<>();
        values.forEach((key, value) -> result.put(key, DiagProviderCapture.lineText(value.toLogString())));
        return result;
    }
}
