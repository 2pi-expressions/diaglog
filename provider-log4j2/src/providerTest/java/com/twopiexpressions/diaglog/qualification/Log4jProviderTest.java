// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagLevelCriteria;
import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagScope;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.message.SimpleMessage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Runs the shared provider contract with exactly one provider in this JVM.
 */
@SuppressWarnings("PMD.UnitTestShouldIncludeAssert") // The cross-provider oracle owns all assertions.
final class Log4jProviderTest {
    /**
     * Selects the only provider before the qualification uses SLF4J.
     */
    @BeforeAll
    static void selectProvider() {
        System.setProperty("slf4j.provider", "org.apache.logging.slf4j.SLF4JServiceProvider");
    }

    /**
     * Constructs the test fixture for JUnit.
     */
    Log4jProviderTest() {
    }

    /**
     * Uses the native logger and configured appender to verify DiagLog's producer-side behavior.
     */
    @Test
    void preservesContextAndSortCoordinates() {
        ProviderContract.preservesContextAndSortCoordinates(new Log4jProviderFixture());
    }

    /**
     * Verifies both directions of the provider mapping and the level of directly delivered history.
     */
    @Test
    void preservesConcreteSeverities() {
        ProviderContract.preservesConcreteSeverities(
            new Log4jProviderFixture(),
            List.of("TRACE", "DEBUG", "INFO", "WARN", "ERROR", "FATAL"),
            List.of(DiagLevel.TRACE, DiagLevel.DEBUG, DiagLevel.INFO, DiagLevel.WARN, DiagLevel.ERROR, DiagLevel.FATAL),
            List.of("TRACE", "TRACE", "DEBUG", "INFO", "INFO", "WARN", "ERROR", "FATAL")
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
        ProviderContract.isolatesConcurrentRequests(new Log4jProviderFixture());
    }

    /**
     * Only the native FATAL activates this request, and the prerequisite ERROR keeps its own level.
     */
    @Test
    void nativeFatalReleasesBufferedErrorInOriginalOrder() {
        final DiagLoggingConfiguration settings = (
            DiagLoggingConfiguration.builder()
            .immediateThreshold(DiagLevelCriteria.OFF)
            .activationThreshold(DiagLevelCriteria.FATAL)
            .build()
        );
        final String fatal = Level.FATAL.name();
        final List<ProviderFixture.Observation> observed = new ArrayList<>();
        try (Log4jProviderFixture fixture = new Log4jProviderFixture()) {
            final DiagLogManager manager = fixture.manager(settings);
            final DiagLogger log = manager.logger(ProviderFixture.CATEGORY);
            fixture.install(manager.providerCapture(), observed::add);
            try (DiagScope request = log.openScope("operation")) {
                log.error("pending error");
                assertFalse(request.isActivated(), "ERROR must remain buffered with a FATAL threshold");
                fixture.nativeAtLevel(fatal);
                assertTrue(request.isActivated(), "native Log4j FATAL must activate the request");
            }
        }
        assertEquals(
            List.of("ERROR", fatal),

            observed.stream()
            .filter(event -> List.of("pending error", fatal).contains(event.message()))
            .map(ProviderFixture.Observation::nativeLevel).toList(),

            "the native destination must receive the replayed ERROR before the activating FATAL"
        );
    }

    /**
     * A reusable provider event still has to reach the wrapper from its producer thread.
     */
    @Test
    void refusesAnEventFromAnotherProducer() {
        final List<ProviderFixture.Observation> observed = new ArrayList<>();
        try (Log4jProviderFixture fixture = new Log4jProviderFixture()) {
            final DiagLogManager manager = fixture.manager(DiagLoggingConfiguration.defaults());
            fixture.install(manager.providerCapture(), observed::add);
            final LoggerContext context = (LoggerContext) LogManager.getContext(false);
            final Appender wrapper = context.getConfiguration().getRootLogger().getAppenders().get("wrapper");
            final Thread otherProducer = (
                Thread.ofVirtual()
                .unstarted(() -> { /* Only the thread identity is needed. */ })
            );
            final LogEvent misplaced = (
                new Log4jLogEvent.Builder()
                .setLoggerName(ProviderFixture.CATEGORY)
                .setLevel(Level.INFO)
                .setMessage(new SimpleMessage("lost producer context"))
                .setThreadId(otherProducer.threadId())
                .build()
            );
            final IllegalStateException failure = assertThrows(
                IllegalStateException.class,
                () -> wrapper.append(misplaced),
                "a wrapper installed after a thread handoff must refuse the event"
            );
            assertTrue(failure.getMessage().contains("producer thread"), "the refusal must identify misconfiguration");
            assertTrue(observed.isEmpty(), "the refused event must never reach the appender");
        }
    }

    /**
     * Uses the actual provider to check both kinds of producer coordinates.
     */
    @Test
    void capturesCallSites() {
        ProviderContract.capturesCallSites(new Log4jProviderFixture());
    }
}
