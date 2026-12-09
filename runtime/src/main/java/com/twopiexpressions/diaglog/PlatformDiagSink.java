// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.LinkedHashMap;

/**
 * Writes selected records through the JDK's platform logging, {@link System.Logger}, so that they reach whatever
 * logging the application routes platform logging to, and the JDK's own logging when it routes it nowhere.
 *
 * <p>Platform logging accepts only a level, a message and a throwable. The message therefore begins with DiagLog's
 * {@link DiagFields fields}, so that a delayed record keeps its original time, sequence, level and nesting.</p>
 */
@PackageAccess(reason = "Only the packaged runtime selects this default destination.")
enum PlatformDiagSink implements DiagSink {
    /**
     * Stateless destination shared across process configuration transitions.
     */
    INSTANCE;

    /**
     * Writes one record with the platform logger named by its category, when that logger accepts the level.
     *
     * @param record selected diagnostic record
     */
    @Override
    public void write(final DiagRecord record) {
        final Level severity = levelFor(record.level());
        final Logger destination = System.getLogger(DiagProviderCapture.lineText(record.category()));
        if (!destination.isLoggable(severity)) {
            return;
        }
        final String text = message(record);
        ProviderForwarding.write(record, () -> destination.log(severity, text, record.throwable()));
    }

    /**
     * Puts DiagLog's fields in front of the record's message, in the order the inspection tools read them.
     *
     * @param record selected record
     *
     * @return one line of fields followed by the escaped message
     */
    private static String message(final DiagRecord record) {
        final StringBuilder text = (
            new StringBuilder(128)
            .append(DiagFields.TIMESTAMP).append('=').append(record.timestamp())
            .append(' ').append(DiagFields.SEQUENCE).append('=').append(record.sequence())
            .append(' ').append(DiagFields.LEVEL).append('=').append(record.level().name())
            .append(' ').append(DiagFields.KIND).append('=').append(record.kind().name())
        );
        appendCoordinate(text, DiagFields.REQUEST, record.requestSequence());
        appendCoordinate(text, DiagFields.SCOPE, record.scopeSequence());
        final StackTraceElement callSite = record.callSite();
        if (callSite != null) {
            text.append(' ').append(DiagFields.CALL_SITE).append('=').append(callSite);
        }
        if (!record.contextChange().additions().isEmpty()) {
            final LinkedHashMap<String, String> additions = new LinkedHashMap<>();
            record.contextChange().additions().forEach(
                (key, value) -> additions.put(key, DiagProviderCapture.lineText(value.toLogString()))
            );
            text.append(' ').append(DiagFields.CONTEXT_ADDITIONS).append('=').append(additions);
        }
        if (!record.contextChange().removals().isEmpty()) {
            text.append(' ').append(DiagFields.CONTEXT_REMOVALS).append('=').append(record.contextChange().removals());
        }
        appendCoordinate(text, DiagFields.OUTER_SCOPE, record.outerScopeSequence());
        return text.append(' ').append(DiagProviderCapture.lineText(record.message())).toString();
    }

    /**
     * Appends a nonzero coordinate.
     *
     * @param text message being assembled
     * @param key structural coordinate field
     * @param coordinate structural coordinate, or zero when absent
     */
    private static void appendCoordinate(final StringBuilder text, final String key, final long coordinate) {
        if (coordinate != 0) {
            text.append(' ').append(key).append('=').append(coordinate);
        }
    }

    /**
     * Maps DiagLog's levels to the platform's five. The exact level stays in the message's level field.
     *
     * @param level selected record severity
     *
     * @return platform level
     */
    private static Level levelFor(final DiagLevel level) {
        return switch (level) {
            case FINEST, TRACE -> Level.TRACE;
            case DEBUG -> Level.DEBUG;
            case CONFIG, INFO -> Level.INFO;
            case WARN -> Level.WARNING;
            case ERROR, FATAL -> Level.ERROR;
        };
    }
}
