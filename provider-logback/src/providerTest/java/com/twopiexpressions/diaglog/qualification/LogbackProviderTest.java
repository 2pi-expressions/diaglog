// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import static org.junit.jupiter.api.Assertions.assertEquals;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.core.Appender;
import ch.qos.logback.core.read.ListAppender;
import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.logback.LogbackDiagLog;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.Marker;
import org.slf4j.MarkerFactory;

/**
 * Runs the shared provider contract with exactly one provider in this JVM.
 */
@SuppressWarnings("PMD.UnitTestShouldIncludeAssert") // The cross-provider oracle owns all assertions.
final class LogbackProviderTest {
    /**
     * Selects the only provider before the qualification uses SLF4J.
     */
    @BeforeAll
    static void selectProvider() {
        System.setProperty("slf4j.provider", "ch.qos.logback.classic.spi.LogbackServiceProvider");
    }

    /**
     * Constructs the test fixture for JUnit.
     */
    LogbackProviderTest() {
    }

    /**
     * Uses the native logger and configured appender to verify DiagLog's producer-side behavior.
     */
    @Test
    void preservesContextAndSortCoordinates() {
        ProviderContract.preservesContextAndSortCoordinates(new LogbackProviderFixture());
    }

    /**
     * Verifies both directions of the provider mapping and the level of directly delivered history.
     */
    @Test
    void preservesConcreteSeverities() {
        ProviderContract.preservesConcreteSeverities(
            new LogbackProviderFixture(),
            List.of("TRACE", "DEBUG", "INFO", "WARN", "ERROR"),
            List.of(DiagLevel.TRACE, DiagLevel.DEBUG, DiagLevel.INFO, DiagLevel.WARN, DiagLevel.ERROR),
            List.of("TRACE", "TRACE", "DEBUG", "INFO", "INFO", "WARN", "ERROR", "ERROR")
        );
    }

    /**
     * Verifies isolation and unique original sequences when native errors interleave.
     *
     * @throws InterruptedException when the waiting test thread is interrupted
     * @throws ExecutionException when any worker fails
     * @throws TimeoutException when a worker fails to finish
     */
    @Test
    void isolatesConcurrentRequests() throws InterruptedException, ExecutionException, TimeoutException {
        ProviderContract.isolatesConcurrentRequests(new LogbackProviderFixture());
    }

    /**
     * Retains provider-specific markers and pre-resolved caller coordinates in the delivered event.
     */
    @Test
    void keepsNativeMarkersAndCallerData() {
        final LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        final Logger logger = context.getLogger(getClass().getName());
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.defaults(), _ -> { /* Native provider output is observed below. */ }
        );
        final ListAppender<ILoggingEvent> destination = new ListAppender<>();
        destination.setContext(context);
        destination.start();
        final Appender<ILoggingEvent> wrapper = LogbackDiagLog.wrap(
            "test-native-metadata", manager.providerCapture(), destination
        );
        wrapper.setContext(context);
        wrapper.start();
        logger.addAppender(wrapper);
        try {
            final LoggingEvent nativeEvent = new LoggingEvent(
                getClass().getName(), logger, Level.INFO, "accepted", null, null
            );
            final Marker marker = MarkerFactory.getDetachedMarker("AUDIT");
            final StackTraceElement caller = new StackTraceElement("example.app.Shop", "buy", "Shop.java", 42);
            nativeEvent.addMarker(marker);
            nativeEvent.setCallerData(new StackTraceElement[] { caller });
            logger.callAppenders(nativeEvent);
            assertEquals(1, destination.list.size(), "a matching native event must reach the provider destination");
            final ILoggingEvent delivered = destination.list.getFirst();
            assertEquals(List.of(marker), delivered.getMarkerList(), "the wrapper must preserve native markers");
            assertEquals(
                List.of(caller), List.of(delivered.getCallerData()), "native caller data must survive enrichment"
            );
        } finally {
            logger.detachAppender(wrapper);
            wrapper.stop();
            destination.stop();
        }
    }

    /**
     * Uses the actual provider to check both kinds of producer coordinates.
     */
    @Test
    void capturesCallSites() {
        ProviderContract.capturesCallSites(new LogbackProviderFixture());
    }
}
