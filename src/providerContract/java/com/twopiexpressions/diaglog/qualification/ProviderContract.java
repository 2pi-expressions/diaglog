// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagContext;
import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagLevelCriteria;
import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.DiagScope;
import com.twopiexpressions.diaglog.OmittedLoggable;
import example.diaglog.provider.CallSiteProducer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.MDC;

/**
 * The same public contract must hold when each real provider owns the output path.
 */
public final class ProviderContract {
    /**
     * Name of the outer block used by the provider fixtures.
     */
    private static final String WORK_SCOPE = "provider operation";

    /**
     * Keeps the common contract as a runnable test helper.
     */
    private ProviderContract() {
    }

    /**
     * Verifies that a native error drains deferred history while preserving lifetime, cause and sequence.
     *
     * @param fixture initialized and closed by this contract
     */
    public static void preservesContextAndSortCoordinates(final ProviderFixture fixture) {
        final List<ProviderFixture.Observation> observed = new ArrayList<>();
        final DiagLogManager manager = fixture.manager(DiagLoggingConfiguration.defaults());
        final DiagLogger log = manager.logger(ProviderFixture.CATEGORY);
        final DiagProviderCapture capture = DiagProviderCapture.using(manager);
        final AtomicInteger evaluations = new AtomicInteger();
        try (fixture) {
            fixture.install(capture, observed::add);
            MDC.put("diaglog.scope", "forged");
            try {
                try (DiagScope request = manager.openScope(WORK_SCOPE, DiagContext.of("tenant", new Secret()))) {
                    assertTrue(request.sequence() > 0);
                    try (DiagScope scope = log.with("operation", "booking").openScope("checkout")) {
                        assertTrue(scope.sequence() > 0);
                        log.debugLazy(() -> { evaluations.incrementAndGet(); return "deferred"; });
                        assertEquals(0, evaluations.get());
                        fixture.nativeEvent("outside DiagLog API", new IllegalStateException("provider exception"));
                    }
                }
                final int firstCount = observed.size();
                try (DiagScope request = manager.openScope(WORK_SCOPE, DiagContext.empty())) {
                    assertTrue(request.sequence() > 0);
                    log.debugLazy(() -> { evaluations.incrementAndGet(); return "discarded"; });
                }
                assertEquals(firstCount, observed.size());
                log.info("literal \\n and actual \nline");
                fixture.nativeEvent("later", null);
            } finally {
                MDC.clear();
            }
        }
        assertEquals(1, evaluations.get());
        assertDelivery(observed);
    }

    /**
     * Drives the standard native levels, all DiagLog levels and the separately delivered history path.
     *
     * @param fixture real configured provider
     * @param nativeLevels names supplied to the provider itself
     * @param inbound DiagLog levels expected for those native events
     * @param outbound native projections in DiagLog enum order,
     */
    public static void preservesConcreteSeverities(
        final ProviderFixture fixture,
        final List<String> nativeLevels,
        final List<DiagLevel> inbound,
        final List<String> outbound
    ) {
        final DiagLoggingConfiguration settings = (
            DiagLoggingConfiguration.builder()
            .immediateThreshold(DiagLevelCriteria.ERROR)
            .build()
        );
        final DiagLogManager manager = fixture.manager(settings);
        final DiagLogger log = manager.logger(ProviderFixture.CATEGORY);
        final List<ProviderFixture.Observation> observed = new ArrayList<>();
        try (fixture) {
            fixture.install(manager.providerCapture(), observed::add);
            nativeLevels.forEach(fixture::nativeAtLevel);
            assertEquals(
                nativeLevels,
                observed.stream().map(ProviderFixture.Observation::nativeLevel).toList(),
                "native input must keep its own concrete levels"
            );
            assertEquals(
                inbound.stream().map(DiagLevel::name).toList(),

                observed.stream()
                .map(event -> event.fields().get("diaglog.level")).toList(),

                "native input must obtain the expected logical levels"
            );
            observed.clear();

            final List<DiagLevel> logged = List.of(DiagLevel.values());
            logged.forEach(level -> log.logLazy(level, level::name));
            assertEquals(
                outbound,
                observed.stream().map(ProviderFixture.Observation::nativeLevel).toList(),
                "all DiagLog events must arrive at their intended provider levels"
            );
            assertEquals(
                logged.stream().map(DiagLevel::name).toList(),

                observed.stream()
                .map(event -> event.fields().get("diaglog.level")).toList(),

                "projected levels must remain recoverable"
            );
            observed.clear();

            final List<DiagLevel> buffered = logged.subList(0, logged.indexOf(DiagLevel.ERROR));
            final IllegalArgumentException bufferedFailure = new IllegalArgumentException("recoverable issue");
            try (DiagScope request = log.openScope(WORK_SCOPE)) {
                for (final DiagLevel level : buffered) {
                    if (level == DiagLevel.WARN) {
                        log.logLazy(level, bufferedFailure, level::name);
                    } else {
                        log.logLazy(level, level::name);
                    }
                }
                fixture.nativeEvent("provider trigger", new IllegalStateException("activates"));
                assertTrue(request.isActivated(), "native ERROR must activate buffered records");
            }
            final List<String> originalLevels = buffered.stream().map(DiagLevel::name).toList();
            final List<ProviderFixture.Observation> replayed = (
                observed.stream().filter(event -> originalLevels.contains(event.message())).toList()
            );
            assertEquals(
                outbound.subList(0, buffered.size()),
                replayed.stream().map(ProviderFixture.Observation::nativeLevel).toList(),
                "every replayed severity must use the same mapping as a direct delivery"
            );
            assertEquals(
                originalLevels,
                replayed.stream().map(event -> event.fields().get("diaglog.level")).toList(),
                "prerequisites must keep exact original severities and order"
            );
            assertEquals(
                bufferedFailure.getMessage(),
                replayed.getLast().failureMessage(),
                "a replayed throwable must reach the provider separately from its message"
            );
        }
    }

    /**
     * Verifies distinct producer frames through an application logger and a direct provider call.
     *
     * @param fixture native provider installation
     */
    public static void capturesCallSites(final ProviderFixture fixture) {
        final DiagLogManager manager = fixture.manager(
            DiagLoggingConfiguration.builder().captureCallSite(/* enabled= */ true).build()
        );
        final DiagLogger log = manager.logger(ProviderFixture.CATEGORY);
        final List<ProviderFixture.Observation> observed = new ArrayList<>();
        try (fixture) {
            fixture.install(manager.providerCapture(), observed::add);
            try (DiagScope request = log.openScope(WORK_SCOPE)) {
                CallSiteProducer.writeDiagLog(log);
                CallSiteProducer.writeProvider(fixture);
                request.flush();
            }
        }
        assertProducer(observed, "from DiagLog", "writeDiagLog");
        assertProducer(observed, "from provider", "writeProvider");
    }

    /**
     * Validates producer identity plus one real source coordinate in the native destination fields.
     *
     * @param observed all observed events
     * @param message expected event message
     * @param method expected application method
     */
    private static void assertProducer(
        final List<ProviderFixture.Observation> observed, final String message, final String method
    ) {
        final String caller = (
            observed.stream()
            .filter(event -> message.equals(event.message()))
            .map(event -> event.fields().get("diaglog.callSite"))
            .filter(java.util.Objects::nonNull).findFirst().orElse("")
        );
        assertTrue(
            caller.matches(".*CallSiteProducer\\." + method + "\\(CallSiteProducer\\.java:[1-9][0-9]*\\)"),
            () -> method + " must be the producer with a source line: " + caller
        );
    }

    /**
     * Exercises concurrent native failures under distinct active request scopes.
     *
     * @param fixture provider pipeline to exercise
     *
     * @throws InterruptedException when the waiting test thread is interrupted
     * @throws ExecutionException when any worker fails
     * @throws TimeoutException when a worker fails to finish
     */
    public static void isolatesConcurrentRequests(final ProviderFixture fixture)
    throws InterruptedException, ExecutionException, TimeoutException {
        final int workers = 8;
        final int operations = 128;
        final ConcurrentLinkedQueue<ProviderFixture.Observation> observed = new ConcurrentLinkedQueue<>();
        final DiagLogManager manager = fixture.manager(DiagLoggingConfiguration.defaults());
        try (fixture; ExecutorService threads = Executors.newFixedThreadPool(workers)) {
            fixture.install(DiagProviderCapture.using(manager), observed::add);
            final List<Future<?>> jobs = new ArrayList<>();
            for (int worker = 0; worker < workers; worker++) {
                final int lane = worker;
                jobs.add(threads.submit(() -> exerciseLane(manager, fixture, lane, operations)));
            }
            for (final Future<?> job : jobs) job.get(20, TimeUnit.SECONDS);
        }
        assertEquals(
            (long) workers * operations * 7,
            observed.size(),
            "Every request and scope must have one opening and closure, both messages, and one activation per operation"
        );
        assertEquals(
            observed.size(),

            observed.stream()
            .map(event -> event.fields().get("diaglog.sequence")).distinct().count(),

            "A shared event order must assign unique coordinates across producers"
        );
        assertTrue(
            observed.stream().filter(event -> event.message().startsWith("native:"))
            .allMatch(event -> event.message().equals("native:" + event.fields().get("lane"))),

            "Each native event must inherit only its own request context"
        );
    }

    /**
     * Opens independent requests on one worker, allowing deferred and direct events to interleave.
     *
     * @param manager shared manager
     * @param fixture native event source
     * @param lane worker coordinate used as diagnostic data
     * @param operations repetitions for this worker
     */
    private static void exerciseLane(
        final DiagLogManager manager, final ProviderFixture fixture, final int lane, final int operations
    ) {
        final String label = Integer.toString(lane);
        final DiagLogger log = manager.logger(ProviderFixture.CATEGORY);
        final DiagContext context = DiagContext.of("lane", label);
        final IllegalStateException failure = new IllegalStateException("native failure");
        for (int index = 0; index < operations; index++) {
            try (
                DiagScope request = manager.openScope(WORK_SCOPE, context); DiagScope scope = request.openScope("work")
            ) {
                assertTrue(scope.sequence() > request.sequence(), "A scope joins the active request");
                log.debug("deferred");
                fixture.nativeEvent("native:" + label, failure);
            }
        }
    }

    /**
     * Checks log order, cause transfer, and the exact lifetime of context on the delivered records.
     *
     * @param observed events received by the provider destination
     */
    private static void assertDelivery(final List<ProviderFixture.Observation> observed) {
        assertEquals(
            List.of(
                "scope opened: provider operation", "scope opened: checkout", "deferred",
                "provider event reached activation threshold", "outside DiagLog API",
                "scope closed: checkout", "scope closed: provider operation",
                "literal \\\\n and actual \\nline", "later"
            ),
            observed.stream().map(ProviderFixture.Observation::message).toList()
        );
        final List<Map<String, String>> fields = observed.stream().map(ProviderFixture.Observation::fields).toList();
        assertEquals(1, fields.stream().map(field -> field.get("diaglog.runtime")).distinct().count());
        assertEquals(
            List.of("1", "2", "3", "5", "4", "6", "7", "11", "12"),
            fields.stream().map(field -> field.get("diaglog.sequence")).toList()
        );
        assertEquals("provider exception", observed.get(4).failureMessage());
        assertEquals("2", fields.get(4).get("diaglog.scope"));
        assertEquals("booking", fields.get(4).get("operation"));
        assertTrue(fields.get(4).get("tenant").startsWith("<<omitted:"));
        assertFalse(fields.getLast().containsKey("tenant"));
        assertNull(fields.getLast().get("diaglog.scope"));
    }

    /**
     * Can stand in for an object with an unsafe ordinary string representation.
     */
    private static final class Secret implements OmittedLoggable {
        /**
         * Creates a stand-in for a value that must be omitted.
         */
        private Secret() {
        }

        /**
         * Simulates an ordinary representation that would disclose protected state if called.
         *
         * @return string representation that DiagLog must never request
         */
        @Override
        public String toString() {
            throw new AssertionError("secret toString must never run");
        }
    }
}
