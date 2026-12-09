// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.twopiexpressions.diaglog.DiagAmbientContext;
import com.twopiexpressions.diaglog.DiagContext;
import com.twopiexpressions.diaglog.DiagContextChange;
import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagScope;
import com.twopiexpressions.diaglog.slf4j.Slf4jDiagLog;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/**
 * Exercises runtime MDC projection through a real SLF4J binding and a conventional appender.
 */
final class Slf4jDeliveryProviderTest {
    private static final String PROVIDER_PROPERTY = "slf4j.provider";
    private static final String TENANT = "tenant";
    private static final String RECORD_TEXT = "statement refused";
    private static final String AMBIENT = "unrelated";

    /**
     * Creates the qualification fixture for JUnit.
     */
    Slf4jDeliveryProviderTest() {
    }

    /**
     * A destination cannot accidentally bind through discovery when the application has omitted its selection.
     */
    @Test
    void refusesMissingOrBlankProviderSelection() {
        final String saved = System.getProperty(PROVIDER_PROPERTY);
        try {
            System.clearProperty(PROVIDER_PROPERTY);
            assertThrows(IllegalStateException.class, Slf4jDiagLog::sink, "an absent binding must be refused");
            System.setProperty(PROVIDER_PROPERTY, "  ");
            assertThrows(
                IllegalStateException.class, Slf4jDiagLog::sinkWithFullContext, "a blank binding must be refused"
            );
        } finally {
            restoreProvider(saved);
        }
    }

    /**
     * Restoring a thread on which nothing was saved leaves it with no MDC, as a thread that had none before.
     */
    @Test
    void restoringWithNothingSavedClearsTheMdc() {
        final String saved = System.getProperty(PROVIDER_PROPERTY);
        System.setProperty(PROVIDER_PROPERTY, "ch.qos.logback.classic.spi.LogbackServiceProvider");
        final Map<String, String> previousMdc = MDC.getCopyOfContextMap();
        try {
            final DiagAmbientContext ambient = (DiagAmbientContext) Slf4jDiagLog.sink();
            MDC.put(AMBIENT, "left over");
            ambient.restore(null);
            assertNull(MDC.get(AMBIENT), "nothing saved means the thread had no MDC to return to");
        } finally {
            if (previousMdc == null) MDC.clear(); else MDC.setContextMap(previousMdc);
            restoreProvider(saved);
        }
    }

    /**
     * The native severity gate runs before formatting and full MDC carries only the effective DiagLog context.
     */
    @Test
    void preservesFullContextAndSkipsRejectedMessage() {
        final String saved = System.getProperty(PROVIDER_PROPERTY);
        System.setProperty(PROVIDER_PROPERTY, "ch.qos.logback.classic.spi.LogbackServiceProvider");
        final LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        final Logger destination = context.getLogger(getClass().getName());
        final Logger structural = context.getLogger("diaglog.context");
        final CapturingAppender observer = new CapturingAppender();
        final Map<String, String> previousMdc = MDC.getCopyOfContextMap();
        final Level previousLevel = destination.getLevel();
        final Level previousStructuralLevel = structural.getLevel();
        final boolean previousAdditivity = destination.isAdditive();
        observer.setContext(context);
        observer.start();
        destination.setLevel(Level.INFO);
        destination.setAdditive(false);
        destination.addAppender(observer);
        structural.setLevel(Level.TRACE);
        structural.addAppender(observer);
        try {
            MDC.put(AMBIENT, "keep");
            final DiagLogger log = DiagLogManager.create(
                DiagLoggingConfiguration.defaults(), Slf4jDiagLog.sinkWithFullContext()
            ).logger(getClass());
            final AtomicInteger evaluations = new AtomicInteger();
            log.debugLazy(() -> {
                evaluations.incrementAndGet();
                return "unselected";
            });
            assertEquals(0, evaluations.get(), "a provider-disabled DEBUG must leave the message unevaluated");
            assertTrue(observer.list.isEmpty(), "nothing may reach the destination at the disabled level");
            destination.setLevel(Level.TRACE);
            writeRequest(log, observer.list);
            assertEquals("keep", MDC.get(AMBIENT), "native writes and request close must restore ambient MDC");
        } finally {
            structural.detachAppender(observer);
            structural.setLevel(previousStructuralLevel);
            destination.detachAppender(observer);
            destination.setLevel(previousLevel);
            destination.setAdditive(previousAdditivity);
            observer.stop();
            if (previousMdc == null) MDC.clear(); else MDC.setContextMap(previousMdc);
            restoreProvider(saved);
        }
    }

    /**
     * Exercises replacement and removal during actual delivery and verifies separately transported failure details.
     * @param log diagnostic logger using full-context projection
     * @param events provider events captured synchronously
     */
    private static void writeRequest(final DiagLogger log, final List<ILoggingEvent> events) {
        final String removed = "obsolete";
        final IllegalStateException cause = new IllegalStateException("provider rejected statement");
        try (
            DiagScope request = log.withContext(DiagContext.of(TENANT, "north").with(removed, true)).openScope(
                "operation"
            )
        ) {
            request.changeContext(DiagContextChange.of(DiagContext.of(TENANT, "south"), Set.of(removed)));
            log.error(cause, RECORD_TEXT);
        }
        final ILoggingEvent delivered = (
            events.stream()
            .filter(event -> RECORD_TEXT.equals(event.getMessage())).findFirst().orElseThrow()
        );
        assertEquals("south", delivered.getMDCPropertyMap().get(TENANT), "full projection reflects scope changes");
        assertFalse(delivered.getMDCPropertyMap().containsKey(removed), "removed fields must stay out of context");
        assertFalse(delivered.getMDCPropertyMap().containsKey(AMBIENT), "unrelated MDC must stay out of the record");
        assertEquals(cause.getMessage(), delivered.getThrowableProxy().getMessage(), "native throwable stays separate");
        assertTrue(
            events.stream().flatMap(event -> event.getKeyValuePairs().stream())
            .anyMatch(field -> "context.removals".equals(field.key) && Set.of(removed).equals(field.value)),

            "the record must deliver a structural context removal"
        );
    }

    /**
     * Restores the test JVM selection for other provider contracts.
     * @param saved the previous property, if any
     */
    private static void restoreProvider(@org.jspecify.annotations.Nullable final String saved) {
        if (saved == null) System.clearProperty(PROVIDER_PROPERTY); else System.setProperty(PROVIDER_PROPERTY, saved);
    }

    /**
     * Snapshots lazy Logback fields while the producer MDC is still installed.
     */
    private static final class CapturingAppender extends ListAppender<ILoggingEvent> {
        /**
         * Creates an appender dedicated to this observation.
         */
        private CapturingAppender() {
            super();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        protected void append(final ILoggingEvent event) {
            event.prepareForDeferredProcessing();
            super.append(event);
        }
    }
}
