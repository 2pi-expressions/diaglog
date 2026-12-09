// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.DiagScope;
import com.twopiexpressions.diaglog.DiagSink;
import com.twopiexpressions.diaglog.DiagValue;
import com.twopiexpressions.diaglog.jul.JulDiagLog;
import com.twopiexpressions.diaglog.jul.JulTextDestination;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.ErrorManager;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import java.util.logging.StreamHandler;
import org.junit.jupiter.api.Test;

/**
 * Qualifies the provider-owned compact text destination.
 */
final class JulTextLayoutProviderTest {
    /**
     * Header used by the test formatter.
     */
    private static final String TEST_HEADER = "# test layout";

    /**
     * Creates the JUnit fixture.
     */
    JulTextLayoutProviderTest() {
    }

    /**
     * Verifies diags can reach the dedicated handler even when their category is disabled in JUL.
     */
    @Test
    void deliversSelectedRecordsDirectlyAndCapturesNativeFields() {
        final ByteArrayOutputStream text = new ByteArrayOutputStream();
        final Handler destination = new StreamHandler(text, new SimpleFormatter());
        destination.setLevel(Level.INFO);
        destination.setFilter(_ -> false);
        final JulTextDestination sink = JulTextDestination.withProviderFields(
            destination,
            TEST_HEADER,

            (record, fields) -> record.kind().name() + '/' + record.level() + ' '
            + fields.values().get("level").toLogString() + ' ' + record.message(),

            JulTextDestination.Filtering.DISABLE
        );
        final DiagLogManager manager = DiagLogManager.create(DiagLoggingConfiguration.defaults(), sink);
        final Handler capture = sink.captureNative(manager.providerCapture());
        final Logger category = Logger.getLogger("example.diaglogDirectDestination");
        final Level previous = category.getLevel();
        category.setLevel(Level.OFF);
        try {
            final DiagLogger log = manager.logger(category.getName());
            try (DiagScope scope = log.openScope("filtered category")) {
                log.error("selected error");
                assertTrue(scope.sequence() > 0, "use an actual runtime scope");
            }
            final LogRecord nativeEvent = new LogRecord(Level.WARNING, "direct JUL event");
            nativeEvent.setSourceClassName("example.Library");
            nativeEvent.setSourceMethodName("notice");
            capture.publish(nativeEvent);
            capture.flush();
            assertEquals(Level.ALL, destination.getLevel(), "the dedicated handler admits selected levels");
            assertEquals(
                List.of(
                    TEST_HEADER,
                    "SCOPE_OPENED/TRACE FINER scope opened: filtered category",
                    "MESSAGE/ERROR SEVERE selected error",
                    "AUTOMATIC_ACTIVATION/TRACE FINER activation threshold reached",
                    "SCOPE_CLOSED/TRACE FINER scope closed: filtered category",
                    "MESSAGE/WARN WARNING direct JUL event"
                ),
                text.toString(StandardCharsets.UTF_8).lines().toList(),
                "the direct sink keeps structural records and the captured JUL label"
            );
        } finally {
            category.setLevel(previous);
            capture.close();
            destination.close();
        }
    }

    /**
     * Qualifies the optional diagnostic for a record refused by the handler.
     */
    @Test
    void canRespectAndReportHandlerFiltering() {
        final ByteArrayOutputStream text = new ByteArrayOutputStream();
        final Handler destination = new StreamHandler(text, new SimpleFormatter());
        destination.setLevel(Level.INFO);
        final List<String> reported = new ArrayList<>();
        destination.setErrorManager(new ErrorManager() {
            @Override
            public void error(final String message, final Exception failure, final int code) {
                reported.add(message);
            }
        });
        final JulTextDestination sink = new JulTextDestination(
            destination, "# respect", DiagRecord::message, JulTextDestination.Filtering.RESPECT_AND_REPORT
        );
        final DiagLogger log = DiagLogManager.create(DiagLoggingConfiguration.defaults(), sink).logger("example.logs");
        try {
            log.trace("should be filtered");
            log.info("admitted");
            destination.flush();
            assertEquals(Level.INFO, destination.getLevel(), "respect mode retains the native threshold");
            assertEquals(
                List.of("# respect", "admitted"),
                text.toString(StandardCharsets.UTF_8).lines().toList(),
                "preserve the configured filter"
            );
            assertEquals(List.of("JUL filtered DiagLog sequence #1 (MESSAGE)"), reported, "identify the refused event");
        } finally {
            destination.close();
        }
    }

    /**
     * Applies the initialized layout to both forwarded DiagLog records and direct JUL events.
     */
    @Test
    void typedLayoutUsesOriginalRecordsAndTheProviderStreamHeader() {
        final List<DiagRecord> application = new ArrayList<>();
        final List<DiagRecord> rendered = new ArrayList<>();
        final DiagLogManager manager = DiagLogManager.create(DiagLoggingConfiguration.defaults(), application::add);
        final ByteArrayOutputStream text = new ByteArrayOutputStream();
        final Handler destination = new StreamHandler(text, new SimpleFormatter());
        destination.setLevel(Level.ALL);
        final Handler handler = JulDiagLog.wrapWithText(
            DiagProviderCapture.using(manager),
            destination,
            TEST_HEADER,
            record -> {
                rendered.add(record);
                return record.level() + " " + record.message();
            }
        );
        handler.setLevel(Level.ALL);
        try {
            manager.logger("app").with("count", 42).info("application message");
            final DiagRecord original = application.getFirst();
            final LogRecord forwarded = new LogRecord(Level.INFO, "provider projection");
            forwarded.setLoggerName(original.category());
            DiagSink.forward(original, () -> handler.publish(forwarded));
            assertSame(original, rendered.getFirst(), "the text layout receives the original selected record");
            assertEquals(DiagValue.Kind.NUMBER, rendered.getFirst().contextChange().additions().get("count").getKind());

            try (DiagScope scope = manager.logger("app").with("phase", "prepare").openScope("operation")) {
                final LogRecord nativeEvent = new LogRecord(Level.SEVERE, "processed {0}");
                nativeEvent.setLoggerName("library");
                nativeEvent.setParameters(new Object[] { "invoice" });
                final Throwable failure = new IOException("bad invoice");
                nativeEvent.setThrown(failure);
                handler.publish(nativeEvent);
                assertEquals(DiagRecordKind.SCOPE_OPENED, rendered.get(1).kind());
                final DiagRecord recorded = rendered.getLast();
                assertEquals(scope.sequence(), recorded.scopeSequence());
                assertSame(failure, recorded.throwable(), "native failure remains structural");
                assertEquals("prepare", recorded.context().values().get("phase").toLogString());
            }
            handler.flush();
            assertEquals(
                List.of(
                    TEST_HEADER,
                    "INFO application message",
                    "TRACE scope opened: operation",
                    "TRACE provider event reached activation threshold",
                    "ERROR processed invoice"
                ),
                text.toString(StandardCharsets.UTF_8).lines().toList()
            );
        } finally {
            handler.close();
            destination.close();
        }
    }
}
