// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.jul;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.diaglog.DiagSink;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * Writes selected records to JUL with their original time, exact level and call site.
 */
@PackageAccess(reason = "The public factory supplies this destination without exposing its class.")
enum JulDiagSink implements DiagSink {
    /**
     * Stateless destination shared across process configuration transitions.
     */
    INSTANCE;

    /**
     * Forwards a selected record to the JUL logger and preserves its original time and throwable.
     *
     * @param record original DiagLog record
     */
    @Override
    public void write(final DiagRecord record) {
        final Level severity = levelFor(record.level());
        final Logger destination = Logger.getLogger(DiagProviderCapture.lineText(record.category()));
        if (!destination.isLoggable(severity)) {
            return;
        }
        final LogRecord event = new LogRecord(severity, DiagProviderCapture.lineText(record.message()));
        event.setLoggerName(destination.getName());
        event.setInstant(record.timestamp());
        final StackTraceElement location = record.callSite();
        if (location == null) {
            event.setSourceClassName(destination.getName());
            event.setSourceMethodName("write");
        } else {
            event.setSourceClassName(location.getClassName());
            event.setSourceMethodName(location.toString());
        }
        event.setThrown(record.throwable());
        DiagSink.forward(record, () -> destination.log(event));
    }

    /**
     * Maps exact DiagLog severities to JUL's native levels.
     *
     * @param level selected record severity
     *
     * @return JUL level
     */
    private static Level levelFor(final DiagLevel level) {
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
}
