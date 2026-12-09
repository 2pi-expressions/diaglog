// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * Unit evidence for diagnostic lifecycle, buffering, context, ordering, and lazy evaluation.
 */
final class DiagLogManagerTest {
    /**
     * Name of the outer block used by the fixture.
     */
    private static final String OPERATION_SCOPE = "operation";

    /**
     * Fixed time that proves sequence rather than timestamps owns ordering.
     */
    private static final Instant FIXED_TIME = Instant.parse("2026-11-22T12:00:00Z");

    /**
     * Context composition alone performs no logging action and establishes no ambient lifecycle.
     */
    @Test
    void contextCompositionIsInert() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagLogger logger = manager.logger(getClass());

        final DiagLogger contextual = logger.with(
            "requestId", "request-1",
            "http.method", "GET",
            "http.path", "/health"
        );

        assertNotNull(contextual, "context composition returns a usable logger");
        assertTrue(sink.records.isEmpty(), "composing context emits no records");

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.empty())) {
            assertTrue(request.sequence() > 0, "opening later establishes a request coordinate");
        }
        assertTrue(sink.records.isEmpty(), "closing the unused request emits no records");
    }

    /**
     * A context-bearing ordinary entry retains its local delta without changing ambient thread context.
     */
    @Test
    void contextualEntryCarriesLocalContextOnly() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagLogger logger = manager.logger(getClass());

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.of("requestId", "request-2"))) {
            assertTrue(request.sequence() > 0, "the contextual message runs in an open request");
            logger.with("entityId", "entity-1", "attempt", 2).info("read");
            logger.info("after");
        }

        final DiagRecord read = (
            sink.records.stream()
            .filter(record -> record.kind() == DiagRecordKind.MESSAGE)
            .findFirst()
            .orElseThrow()
        );

        final DiagRecord after = (
            sink.records.stream()
            .filter(record -> record.kind() == DiagRecordKind.MESSAGE)
            .skip(1)
            .findFirst()
            .orElseThrow()
        );

        assertEquals(
            DiagValue.text("entity-1"),
            read.context().values().get("entityId"),
            "the contextual message carries its entity identifier"
        );
        assertEquals(
            DiagValue.number(2),
            read.contextChange().additions().get("attempt"),
            "the attempt is a change owned by the message"
        );
        assertFalse(
            after.context().values().containsKey("entityId"), "message-local values do not enter the request context"
        );
    }

    /**
     * Direct scope convenience owns an implicit request and emits its complete structural envelope when selected.
     */
    @Test
    void contextualScopeIsTheOutermostBlock() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagLogger logger = manager.logger(getClass());

        try (DiagScope scope = logger.with("requestId", "request-3").openScope("dispatch")) {
            assertTrue(scope.sequence() > 0, "the scope owns a live coordinate");
            logger.info("visible");
        }

        assertEquals(
            List.of(
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.MESSAGE,
                DiagRecordKind.SCOPE_CLOSED
            ),
            sink.kinds(),
            "the visible scope has a complete, ordered outer lifetime"
        );
        assertEquals(
            DiagValue.text("request-3"),
            sink.records.getFirst().context().values().get("requestId"),
            "the implicit opening records the inherited request identifier"
        );
        assertEquals(
            DiagValue.text("request-3"),
            sink.records.get(1).context().values().get("requestId"),
            "the message inherits that identifier"
        );
    }

    /**
     * Each block can discard or deliver its history independently, including history of closed nested blocks.
     */
    @Test
    void nestedHistoryControlsPreserveOuterMessages() {
        final String itemDetail = "work item retained";
        final RecordingSink sink = new RecordingSink();
        final DiagLogger log = manager(DiagLoggingConfiguration.defaults(), sink).logger(getClass());

        try (DiagScope outer = log.openScope("whole job")) {
            log.debug("outer retained");
            try (DiagScope inner = outer.openScope("work item")) {
                try (DiagScope silent = inner.openScope("successful part")) {
                    assertTrue(silent.sequence() > inner.sequence(), "the nested block has its own coordinate");
                    log.debug("discard after success");
                }
                inner.clear();
                log.debug(itemDetail);
                inner.flush();
                assertEquals(List.of(itemDetail), sink.ordinaryMessages(), "flush selects only the inner block");
                assertEquals(
                    List.of(DiagRecordKind.SCOPE_OPENED, DiagRecordKind.SCOPE_OPENED, DiagRecordKind.MESSAGE),
                    sink.kinds(),
                    "a nested flush emits the necessary outer and inner openings"
                );
                inner.activate();
                try (DiagScope part = inner.openScope("active part")) {
                    assertTrue(part.isActivated(), "nested blocks inherit pass-through from an activated block");
                    log.debug("inner active");
                }
                inner.reset();
                log.debug("inner retained again");
                assertFalse(inner.isActivated(), "reset returns the inner block to buffering");
                assertFalse(outer.isActivated(), "inner activation leaves the outer block buffered");
                assertEquals(
                    List.of(itemDetail, "inner active"), sink.ordinaryMessages(), "reset retains new history"
                );
            }
            outer.flush();
            assertEquals(
                List.of(itemDetail, "inner active", "outer retained", "inner retained again"),
                sink.ordinaryMessages(),
                "the outer flush delivers all remaining messages, including from the closed inner block"
            );
        }
    }

    /**
     * Direct scope convenience remains entirely buffered when no selected entry requires its boundaries.
     */
    @Test
    void silentContextualScopeIsDiscarded() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagLogger logger = manager.logger(getClass());

        try (DiagScope scope = logger.with("requestId", "request-4").openScope("silent")) {
            assertTrue(scope.sequence() > 0, "a silent scope still acquires a live coordinate");
            logger.debug("retained only");
        }

        assertTrue(sink.records.isEmpty(), "successful closure discards the silent scope and its outer lifetime");
    }

    /**
     * Contextual scope convenience composes with an explicit request and restores its exact outer state.
     */
    @Test
    void contextualScopeWithinRequestRestoresOuterContext() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagLogger logger = manager.logger(getClass());

        try (DiagScope request = logger.with("requestId", "request-5").openScope(OPERATION_SCOPE)) {
            try (DiagScope scope = logger.with("phase", "inner").openScope("work")) {
                assertTrue(
                    scope.sequence() > request.sequence(), "the nested scope gets its own coordinate after the opening"
                );
                logger.info("inside");
            }
            logger.info("outside");
        }

        final List<DiagRecord> messages = (
            sink.records.stream()
            .filter(record -> record.kind() == DiagRecordKind.MESSAGE)
            .toList()
        );

        assertEquals(
            DiagValue.text("inner"),
            messages.getFirst().context().values().get("phase"),
            "the message inside the block sees the inner phase"
        );
        assertFalse(
            messages.getLast().context().values().containsKey("phase"),
            "closing removes the phase introduced by the block"
        );
    }

    /**
     * Alternating convenience arguments reject incomplete or non-string key/value pairs before any record exists.
     */
    @Test
    void contextConvenienceValidatesAlternatingEntries() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogger logger = manager(DiagLoggingConfiguration.defaults(), sink).logger(getClass());

        assertThrows(
            IllegalArgumentException.class,
            () -> {
                final DiagLogger invalid = logger.with("first", 1, "second");
                assertNotNull(invalid, "an incomplete context call unexpectedly returned");
            }
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> {
                final DiagLogger invalid = logger.with("first", 1, 2, "second");
                assertNotNull(invalid, "a non-string context key unexpectedly returned");
            }
        );
        assertTrue(sink.records.isEmpty(), "invalid context arguments emit no records");
    }

    /**
     * Context captures an explicit null as a typed scalar instead of omitting the entry.
     */
    @Test
    void contextConvenienceCapturesNullScalar() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogger logger = manager(DiagLoggingConfiguration.defaults(), sink).logger(getClass());

        logger.with("optional", null).info("captured");

        assertEquals(
            DiagValue.nullValue(),
            sink.records.getFirst().context().values().get("optional"),
            "explicit null should remain a typed diagnostic value"
        );
    }

    /**
     * Template calls snapshot their caller-owned argument array before buffered delivery.
     */
    @Test
    void templateArgumentsRetainSubmissionTimeArrayMembership() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagLogger logger = manager.logger(getClass());
        final Object[] arguments = { "before" };

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.empty())) {
            assertTrue(request.sequence() > 0, "the template is submitted into a live buffer");
            logger.debug("value {}", arguments);
            arguments[0] = "after";
            logger.error("activate");
        }

        assertTrue(sink.messages().contains("value before"), "the retained template uses the original array element");
    }

    /**
     * Scope templates avoid caller-side string construction and retain the submitted argument-array membership
     * until a selected record needs the structural description.
     */
    @Test
    void scopeTemplateArgumentsRemainDeferredAndStable() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagLogger logger = manager.logger(getClass());
        final Object[] arguments = { "GET", "/health" };

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.empty())) {
            try (DiagScope scope = request.openScope("dispatch {} {}", arguments)) {
                arguments[0] = "POST";
                logger.info("visible");
                assertTrue(scope.sequence() > request.sequence(), "the deferred scope opens inside the request");
            }
        }

        assertTrue(
            sink.messages().contains("scope opened: dispatch GET /health"),
            "the opening uses the original deferred template"
        );
        assertTrue(
            sink.messages().contains("scope closed: dispatch GET /health"), "the closing uses the same original name"
        );
    }

    /**
     * Discarded low-level history never constructs its lazy message.
     */
    @Test
    void discardedHistoryRemainsUnevaluated() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(
            DiagLoggingConfiguration.builder()
            .immediateThreshold(DiagLevelCriteria.INFO)
            .activationThreshold(DiagLevelCriteria.ERROR)
            .closePassthroughThreshold(DiagLevelCriteria.OFF)
            .build(),

            sink
        );
        final DiagLogger logger = manager.logger(getClass());
        final AtomicInteger evaluations = new AtomicInteger();

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.of("request", "discarded"))) {
            assertTrue(request.sequence() > 0, "the lazy event is submitted into a live request");
            logger.debugLazy(() -> {
                evaluations.incrementAndGet();
                return "expensive detail";
            });
        }

        assertTrue(sink.records.isEmpty(), "discarding history emits no records");
        assertEquals(0, evaluations.get(), "discarding history never evaluates the supplier");
    }

    /**
     * An error flushes earlier history, keeps its throwable separate, and leaves later boundaries visible.
     */
    @Test
    void errorActivatesHistoryAndPreservesThrowable() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagLogger logger = manager.logger(getClass());
        final IllegalStateException failure = new IllegalStateException("broken");

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.of("requestId", "r-1"))) {
            try (DiagScope scope = request.openScope(
                "transaction",
                DiagContextChange.adding(DiagContext.of("transactionId", "t-1"))
            )) {
                assertTrue(scope.sequence() > request.sequence(), "the failing scope has an independent coordinate");
                logger.debugLazy(() -> "before failure");
                logger.error(failure, "transaction failed");
            }
        }

        assertEquals(
            List.of(
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.MESSAGE,
                DiagRecordKind.MESSAGE,
                DiagRecordKind.AUTOMATIC_ACTIVATION,
                DiagRecordKind.SCOPE_CLOSED,
                DiagRecordKind.SCOPE_CLOSED
            ),
            sink.kinds(),
            "failure delivers history inside one balanced envelope"
        );
        assertEquals(
            List.of(
                "scope opened: operation", "scope opened: transaction", "before failure", "transaction failed",
                "activation threshold reached", "scope closed: transaction", "scope closed: operation"
            ),
            sink.messages(),
            "retained history appears before the triggering error"
        );
        assertSame(failure, sink.records.get(3).throwable(), "delivery preserves the original throwable instance");
        assertTrue(strictlyIncreasing(sink.records), "the activated batch preserves creation order");
    }

    /**
     * Immediate delivery writes the scope envelope first and later writes its close despite trace severity.
     */
    @Test
    void immediateEntryCarriesRequiredStructuralEnvelope() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagLogger logger = manager.logger(getClass());

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.of("requestId", "r-2"))) {
            try (DiagScope scope = request.openScope("read")) {
                assertTrue(
                    scope.sequence() > request.sequence(), "the immediate event runs in a distinct nested scope"
                );
                logger.info("visible");
            }
        }

        assertEquals(
            List.of(
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.MESSAGE,
                DiagRecordKind.SCOPE_CLOSED,
                DiagRecordKind.SCOPE_CLOSED
            ),
            sink.kinds(),
            "the immediate message has both openings and both endings"
        );
        final DiagRecord message = sink.records.get(2);
        assertEquals(
            sink.records.get(0).sequence(),
            message.requestSequence(),
            "the message points to the enclosing request opening"
        );
        assertEquals(
            sink.records.get(1).sequence(), message.scopeSequence(), "the message points to the nested scope opening"
        );
    }

    /**
     * Explicit changes shadow outer values and closing restores rather than merely removing inner keys.
     */
    @Test
    void scopeCloseRestoresExactOuterContext() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagLogger logger = manager.logger(getClass());

        try (DiagScope request = manager.openScope(
            OPERATION_SCOPE,
            DiagContext.of("requestId", "r-3").with("tenant", "outer")
        )) {
            try (DiagScope scope = request.openScope(
                "inner",
                DiagContextChange.of(
                    DiagContext.of("tenant", "inner").with("transaction", "t-3"),
                    Set.of("requestId")
                )
            )) {
                logger.info("inside");
                scope.changeContext(DiagContextChange.adding(DiagContext.of("phase", "validated")));
                logger.info("changed");
            }
            logger.info("outside");
        }

        final List<DiagRecord> messages = (
            sink.records.stream()
            .filter(record -> record.kind() == DiagRecordKind.MESSAGE)
            .toList()
        );

        assertEquals(
            DiagValue.text("inner"),
            messages.get(0).context().values().get("tenant"),
            "the inner context shadows the outer tenant"
        );
        assertFalse(
            messages.get(0).context().values().containsKey("requestId"),
            "the inner removal hides the outer request identifier"
        );
        assertEquals(
            DiagValue.text("validated"),
            messages.get(1).context().values().get("phase"),
            "an explicit context change takes effect inside the scope"
        );
        assertEquals(
            DiagValue.text("outer"),
            messages.get(2).context().values().get("tenant"),
            "closing restores the shadowed tenant"
        );
        assertEquals(
            DiagValue.text("r-3"),
            messages.get(2).context().values().get("requestId"),
            "closing restores the removed request identifier"
        );
        assertFalse(
            messages.get(2).context().values().containsKey("phase"), "closing removes keys introduced inside the scope"
        );
    }

    /**
     * Drop-oldest overflow emits bounded gap evidence without evaluating the discarded message.
     */
    @Test
    void dropOldestOverflowEmitsGapEvidence() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(
            DiagLoggingConfiguration.builder()
            .maxBufferedRecords(2)
            .immediateThreshold(DiagLevelCriteria.OFF)
            .activationThreshold(DiagLevelCriteria.ERROR)
            .closePassthroughThreshold(DiagLevelCriteria.OFF)
            .overflowPolicy(BufferOverflowPolicy.DROP_OLDEST)
            .build(),

            sink
        );
        final DiagLogger logger = manager.logger(getClass());
        final AtomicInteger droppedEvaluations = new AtomicInteger();

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.empty())) {
            logger.debugLazy(() -> {
                droppedEvaluations.incrementAndGet();
                return "dropped";
            });
            logger.debugLazy(() -> "kept-1");
            logger.debugLazy(() -> "kept-2");
            logger.error(new IllegalStateException("activate"), "activate");
            assertTrue(request.isActivated(), "the error activates the request after an eviction");
        }

        assertEquals(0, droppedEvaluations.get(), "eviction never evaluates the discarded supplier");
        assertEquals(
            1,
            sink.kinds().stream().filter(kind -> kind == DiagRecordKind.BUFFER_GAP).count(),
            "the eviction is represented by one gap record"
        );
        assertTrue(
            sink.messages().stream().anyMatch(message -> message.contains("retention dropped 1 record")),
            "the gap identifies the exact number of evicted records"
        );
        assertTrue(strictlyIncreasing(sink.records), "the gap and retained records keep their sequence order");
    }

    /**
     * Activation overflow switches to pass-through and preserves every record without a gap.
     */
    @Test
    void activationOverflowFlushesWithoutLoss() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(
            DiagLoggingConfiguration.builder()
            .maxBufferedRecords(2)
            .immediateThreshold(DiagLevelCriteria.OFF)
            .activationThreshold(DiagLevelCriteria.OFF)
            .closePassthroughThreshold(DiagLevelCriteria.OFF)
            .overflowPolicy(BufferOverflowPolicy.ACTIVATE)
            .build(),

            sink
        );
        final DiagLogger logger = manager.logger(getClass());

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.empty())) {
            logger.debugLazy(() -> "one");
            logger.debugLazy(() -> "two");
            logger.debugLazy(() -> "three");
            assertTrue(request.isActivated(), "overflow activates delivery at the configured capacity");
        }

        assertEquals(
            List.of(
                "scope opened: operation",
                "one",
                "two",
                "three",
                "message retention limit reached",
                "scope closed: operation"
            ),
            sink.messages(),
            "activation keeps all three retained messages in order"
        );
        assertFalse(
            sink.kinds().contains(DiagRecordKind.BUFFER_GAP), "activation preserves history without recording a gap"
        );
    }

    /**
     * A snapshot from an ended inner block cannot resurrect that block's context.
     *
     * @throws InterruptedException when the test thread is interrupted
     * @throws ExecutionException when an attached worker's assertion fails
     * @throws TimeoutException when the worker does not finish
     */
    @Test
    void snapshotAttachmentFailsAfterCapturedScopeEnds()
    throws InterruptedException, ExecutionException, TimeoutException {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.empty())) {
            final DiagContextSnapshot snapshot;
            try (DiagScope scope = request.openScope("temporary")) {
                assertTrue(scope.sequence() > request.sequence(), "the snapshot is captured inside the nested scope");
                snapshot = request.capture();
            }
            try (ExecutorService workers = Executors.newSingleThreadExecutor()) {
                workers.submit(() -> {
                    final IllegalStateException failure = assertThrows(IllegalStateException.class, snapshot::attach);
                    assertTrue(
                        failure.getMessage().contains("captured diagnostic scope is no longer active"),
                        "the refusal must come from expiry of the captured scope"
                    );
                }).get(10, TimeUnit.SECONDS);
            }
        }
    }

    /**
     * A live snapshot can attach another thread and contributes to the same ordered request history.
     *
     * @throws InterruptedException when the unit-test thread is interrupted while joining its worker
     */
    @Test
    void liveSnapshotAttachesAnotherThread() throws InterruptedException {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagLogger logger = manager.logger(getClass());
        final AtomicReference<Throwable> workerFailure = new AtomicReference<>();

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.of("requestId", "cross-thread"))) {
            final DiagContextSnapshot snapshot = request.capture();
            final Thread worker = Thread.ofPlatform().start(() -> {
                try (DiagAttachment attachment = snapshot.attach()) {
                    assertNotNull(attachment, "a live snapshot creates the worker attachment");
                    logger.info("worker");
                } catch (Throwable failure) {
                    workerFailure.set(failure);
                }
            });
            worker.join();
            assertNull(workerFailure.get(), "the attached worker must complete without failure");
        }

        final DiagRecord worker = (
            sink.records.stream()
            .filter(record -> record.kind() == DiagRecordKind.MESSAGE)
            .findFirst()
            .orElseThrow()
        );

        assertEquals(
            DiagValue.text("cross-thread"),
            worker.context().values().get("requestId"),
            "the worker event inherits the captured identifier"
        );
    }

    /**
     * An attached callback retains the inner scope it captured until its binding is detached.
     *
     * @throws InterruptedException when the unit-test thread is interrupted while coordinating its worker
     */
    @Test
    void attachedCallbackRetainsCapturedScopeLifetime() throws InterruptedException {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final CountDownLatch attached = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicReference<Throwable> workerFailure = new AtomicReference<>();

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.empty())) {
            request.activate();
            try (DiagScope scope = request.openScope("retained")) {
                final DiagContextSnapshot snapshot = request.capture();
                final Thread worker = Thread.ofPlatform().start(() -> {
                    try (DiagAttachment attachment = snapshot.attach()) {
                        assertNotNull(attachment, "the captured scope is held by an explicit attachment");
                        attached.countDown();
                        release.await();
                    } catch (InterruptedException failure) {
                        Thread.currentThread().interrupt();
                        workerFailure.set(failure);
                    } catch (Throwable failure) {
                        workerFailure.set(failure);
                    }
                });
                try {
                    assertTrue(attached.await(5, TimeUnit.SECONDS), "the worker must attach the captured context");
                    assertThrows(
                        IllegalStateException.class, scope::close, "the active attachment keeps the block live"
                    );
                } finally {
                    release.countDown();
                    assertTrue(worker.join(Duration.ofSeconds(5)), "the worker must detach");
                }
                assertNull(workerFailure.get(), "the retained-scope worker must complete without failure");
            }
        }

        assertEquals(
            List.of(
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.EXPLICIT_ACTIVATION,
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.SCOPE_CLOSED,
                DiagRecordKind.SCOPE_CLOSED
            ),
            sink.kinds(),
            "detaching permits a single balanced close of both blocks"
        );
    }

    /**
     * Flushing a request makes its structural opening visible exactly once even when later messages are immediate.
     */
    @Test
    void flushDoesNotRepeatAlreadyEmittedStructure() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagLogger logger = manager.logger(getClass());

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.empty())) {
            logger.debugLazy(() -> "retained");
            request.flush();
            logger.info("immediate");
        }

        assertEquals(
            1,
            sink.records.stream().filter(
                record -> record.kind() == DiagRecordKind.SCOPE_OPENED && record.outerScopeSequence() == 0
            ).count(),
            "flushing does not re-emit the request opening"
        );
        assertEquals(
            List.of("scope opened: operation", "retained", "immediate", "scope closed: operation"),
            sink.messages(),
            "the retained message is delivered before the immediate one"
        );
    }

    /**
     * Clearing ordinary history preserves the un-emitted live scope structure required by a later entry.
     */
    @Test
    void clearPreservesRequiredLiveStructure() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagLogger logger = manager.logger(getClass());

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.of("requestId", "clear"))) {
            try (DiagScope scope = request.openScope(
                "inner",
                DiagContextChange.adding(DiagContext.of("phase", "inside"))
            )) {
                assertTrue(
                    scope.sequence() > request.sequence(), "clearing ordinary history occurs inside a live nested scope"
                );
                logger.debugLazy(() -> "discarded");
                request.clear();
                logger.info("visible");
            }
        }

        assertEquals(
            List.of(
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.SCOPE_OPENED,
                DiagRecordKind.MESSAGE,
                DiagRecordKind.SCOPE_CLOSED,
                DiagRecordKind.SCOPE_CLOSED
            ),
            sink.kinds(),
            "clearing keeps the structure required by the later message"
        );
        assertEquals(
            DiagValue.text("inside"),
            sink.records.get(2).context().values().get("phase"),
            "the later message still inherits the live context"
        );
        assertFalse(sink.messages().contains("discarded"), "flushing does not recover the cleared ordinary message");
    }

    /**
     * Closing the same handle twice produces visible lifecycle-error evidence instead of silently ignoring the
     * programming defect.
     */
    @Test
    @SuppressWarnings("PMD.CloseResource")
    void repeatedScopeCloseIsLoggedAsAnError() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.of("requestId", "repeat-close"))) {
            final DiagScope scope = request.openScope("work");
            scope.close();
            scope.close();
        }

        final DiagRecord error = (
            sink.records.stream()
            .filter(record -> "diaglog.lifecycle".equals(record.category()))
            .findFirst()
            .orElseThrow()
        );
        assertEquals(DiagLevel.ERROR, error.level(), "repeated close must be an error");
        assertTrue(error.message().contains("was closed again"), "error must identify repeated close");
    }

    /**
     * An outer close repairs malformed nesting by reporting the defect, closing every inner scope first, and
     * restoring the request-root context before the requested outer close completes.
     */
    @Test
    @SuppressWarnings("PMD.CloseResource")
    void outOfOrderCloseLogsAndUnwindsInnerScopes() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagLogger logger = manager.logger(getClass());

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.of("requestId", "out-of-order"))) {
            final DiagScope outer = request.openScope(
                "outer",
                DiagContextChange.adding(DiagContext.of("level", "outer"))
            );
            final DiagScope inner = request.openScope(
                "inner",
                DiagContextChange.adding(DiagContext.of("level", "inner"))
            );

            final IllegalStateException reason = new IllegalStateException("application failure");
            assertThrows(IllegalStateException.class, () -> outer.failure(reason), "only the innermost scope may fail");
            outer.close();
            assertThrows(IllegalStateException.class, () -> inner.failure(reason), "a retired scope cannot fail");
            logger.info("after repair");
            inner.close();
        }

        assertTrue(
            sink.messages().contains("scope closed implicitly: inner"),
            "inner scope must close implicitly before its outer scope"
        );
        assertTrue(sink.messages().contains("scope closed: outer"), "requested outer scope must close");
        assertEquals(
            "after repair",
            sink.messages().get(sink.messages().size() - 3),
            "logging must continue after stack repair"
        );
        assertFalse(
            sink.records.stream()
            .filter(record -> "after repair".equals(record.message()))
            .findFirst()
            .orElseThrow()
            .context()
            .values()
            .containsKey("level"),

            "repair must restore request-root context"
        );
        assertEquals(
            2,

            sink.records.stream()
            .filter(record -> "diaglog.lifecycle".equals(record.category()))
            .count(),

            "out-of-order and later repeated close must each be visible"
        );
    }

    /**
     * Reset refuses a live scope but first delivers the retained history and explicit lifecycle error, even when
     * configured thresholds would otherwise retain both.
     */
    @Test
    void resetWithOpenScopeLogsErrorAndFlushesHistory() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(
            DiagLoggingConfiguration.builder()
            .immediateThreshold(DiagLevelCriteria.OFF)
            .activationThreshold(DiagLevelCriteria.OFF)
            .closePassthroughThreshold(DiagLevelCriteria.OFF)
            .build(),

            sink
        );
        final DiagLogger logger = manager.logger(getClass());

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.of("requestId", "bad-reset"))) {
            try (DiagScope scope = request.openScope("still-open")) {
                logger.debug("retained detail");
                assertThrows(
                    IllegalStateException.class,
                    request::reset,
                    "reset must reject an open scope"
                );
                assertTrue(sink.messages().contains("retained detail"), "reset error must flush retained detail");
                assertTrue(
                    sink.messages().contains("scope reset while nested diagnostic scopes remained open"),
                    "reset error itself must be delivered"
                );
                assertTrue(scope.sequence() > request.sequence(), "rejected reset must leave the scope live");
            }
        }
    }

    /**
     * A request closed before its inner scope still closes: the misuse is reported, the scope is closed implicitly
     * first, snapshots are invalidated, and the thread is free for a later request.
     */
    @Test
    void requestClosedBeforeItsScopeClosesBothAndReleasesTheThread() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(DiagLoggingConfiguration.defaults(), sink);
        final DiagScope malformed = manager.openScope(OPERATION_SCOPE, DiagContext.of("requestId", "malformed"));
        final DiagScope leaked = malformed.openScope("left-open");
        final DiagContextSnapshot snapshot = malformed.capture();

        malformed.close();
        assertEquals(
            List.of(
                DiagRecordKind.MESSAGE,
                DiagRecordKind.AUTOMATIC_ACTIVATION,
                DiagRecordKind.SCOPE_CLOSED,
                DiagRecordKind.SCOPE_CLOSED
            ),
            sink.records.stream().skip(sink.records.size() - 4L).map(DiagRecord::kind).toList(),
            "the lifecycle error, the implicit scope close and the request close are written in that order"
        );
        final String misuse = "scope " + malformed.sequence() + " was closed before its inner scopes";
        assertTrue(
            sink.records.stream().anyMatch(record -> misuse.equals(record.message())),
            "the misuse is reported"
        );
        assertTrue(
            sink.records.stream().anyMatch(record -> "scope closed implicitly: left-open".equals(record.message())),
            "the inner scope is closed implicitly"
        );
        assertThrows(IllegalStateException.class, snapshot::attach);
        leaked.close();
        assertTrue(
            sink.records.stream()
            .anyMatch(
                record -> "diaglog.lifecycle".equals(record.category())
                && record.message().contains("was closed again: left-open")
            ),

            "closing an invalidated scope must diagnose the repeat with its original name"
        );

        try (DiagScope later = manager.openScope(OPERATION_SCOPE, DiagContext.of("requestId", "later"))) {
            assertTrue(
                later.sequence() > malformed.sequence(), "the thread can open a new request after the repaired close"
            );
        }
    }

    /**
     * Structural retention activates rather than dropping a block opening required to interpret later records.
     */
    @Test
    void structuralCapacityActivatesWithoutDroppingBlockTopology() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogManager manager = manager(
            DiagLoggingConfiguration.builder()
            .maxStructuralRecords(2)
            .immediateThreshold(DiagLevelCriteria.OFF)
            .activationThreshold(DiagLevelCriteria.OFF)
            .closePassthroughThreshold(DiagLevelCriteria.OFF)
            .build(),

            sink
        );

        try (DiagScope request = manager.openScope(OPERATION_SCOPE, DiagContext.empty())) {
            try (DiagScope first = request.openScope("first")) {
                try (DiagScope second = request.openScope("second")) {
                    assertTrue(request.isActivated(), "structural capacity activates delivery");
                    assertTrue(
                        second.sequence() > first.sequence(), "successive openings retain distinct creation coordinates"
                    );
                }
            }
        }

        assertEquals(
            1,
            sink.records.stream().filter(
                record -> record.kind() == DiagRecordKind.SCOPE_OPENED && record.outerScopeSequence() == 0
            ).count(),
            "capacity activation writes the request opening once"
        );
        assertEquals(
            2,
            sink.records.stream().filter(
                record -> record.kind() == DiagRecordKind.SCOPE_OPENED && record.outerScopeSequence() != 0
            ).count(),
            "capacity activation writes both scope openings"
        );
    }

    /**
     * Text selected for a one-line sink cannot forge physical lines or terminal controls.
     */
    @Test
    void sinkEscapesControlCharactersOnlyAtDelivery() {
        assertEquals("ordinary", DiagProviderCapture.lineText("ordinary"), "plain text passes through unchanged");
        assertEquals(
            "line\\nnext\\tcolumn\\u{2028}break",
            DiagProviderCapture.lineText("line\nnext\tcolumn\u2028break"),
            "all physical line and display controls are escaped on output"
        );
    }

    /**
     * Object-attributed calls capture either the identity hash or the declared logging identifier without
     * retaining a per-instance logger or depending on the variable's static type.
     */
    @Test
    void objectAttributedEntriesCaptureImmediateInstanceIdentifiers() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogger logger = manager(DiagLoggingConfiguration.defaults(), sink).logger(getClass());
        final Object ordinary = new Object();
        final LoggingObject named = new NamedLoggingObject("worker-7");
        final Object erasedNamed = named;

        logger.info(ordinary, "ordinary {}", "entry");
        logger.info(named, "named {}", "entry");
        logger.info(erasedNamed, "erased {}", "entry");

        assertEquals(3, sink.records.size(), "each attributed call writes one event");
        assertEquals(
            Integer.toString(System.identityHashCode(ordinary)),
            sink.records.get(0).context().values().get("instance.id").toLogString(),
            "a plain object is represented by its diagnostic identity"
        );
        assertEquals(
            DiagValue.text("worker-7"),
            sink.records.get(1).context().values().get("instance.id"),
            "the object supplies its named diagnostic identity"
        );
        assertEquals(
            DiagValue.text("worker-7"),
            sink.records.get(2).context().values().get("instance.id"),
            "the same name survives the erased call path"
        );
        assertEquals(
            List.of("ordinary entry", "named entry", "erased entry"),
            sink.messages(),
            "object attribution keeps the original message text"
        );
    }

    /**
     * Structured context and deferred messages snapshot mutable sources at their logging calls.
     */
    @Test
    void loggableSnapshotsPreserveStructuredCallTimeState() {
        final RecordingSink sink = new RecordingSink();
        final DiagLogger logger = manager(DiagLoggingConfiguration.defaults(), sink).logger(getClass());
        final MutableLogState state = new MutableLogState(2);

        final DiagLogger contextual = logger.with("work", state);
        logger.debug("state {}", state);
        state.setQuantity(9);
        contextual.error("activate retained history");

        final String expected = (
            "{\"quantity\":2,\"credential\":\"[redacted]\",\"labels\":[\"mutable\",\"snapshot\"]}"
        );
        assertEquals(
            expected,
            sink.messages().getFirst().substring("state ".length()),
            "deferred message should preserve submission-time state"
        );
        assertEquals(
            expected,
            sink.records.getLast().context().values().get("work").toLogString(),
            "context should preserve composition-time state"
        );
    }

    /**
     * The simple Loggable default remains an explicit text-scalar fallback.
     */
    @Test
    void loggableObjectDefaultUsesLoggableText() {
        assertEquals(
            DiagValue.text("safe summary"),
            DiagValue.capture(new TextLoggable()),
            "default Loggable should write its safe text representation"
        );
    }

    /**
     * Creates a deterministic manager for unit evidence.
     *
     * @param configuration logging policy under test
     * @param sink recording destination
     *
     * @return manager using the fixed test clock
     */
    private static DiagLogManager manager(
        final DiagLoggingConfiguration configuration,
        final RecordingSink sink
    ) {
        return DiagLogManager.create(configuration, sink, Clock.fixed(FIXED_TIME, ZoneOffset.UTC));
    }

    /**
     * Tests strict ordering without assuming adjacent numeric sequences after eviction.
     *
     * @param records delivered records to inspect
     *
     * @return {@code true} when every sequence is greater than the preceding sequence
     */
    private static boolean strictlyIncreasing(final List<DiagRecord> records) {
        for (int index = 1; index < records.size(); index++) {
            if (records.get(index - 1).sequence() >= records.get(index).sequence()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Test object with a domain-selected diagnostic identifier.
     */
    private static final class NamedLoggingObject implements LoggingObject {
        /**
         * Identifier returned to object-attributed logging calls.
         */
        private final String loggingInstanceId;

        /**
         * Creates one test object.
         *
         * @param loggingInstanceId identifier to expose
         */
        private NamedLoggingObject(final String loggingInstanceId) {
            this.loggingInstanceId = loggingInstanceId;
        }

        /**
         * Returns the test-selected identifier instead of the default identity hash.
         *
         * @return stable test identifier
         */
        @Override
        public String getLoggingInstanceId() {
            return loggingInstanceId;
        }
    }

    /**
     * Mutable test state that produces detached secret-aware diagnostic snapshots.
     */
    private static final class MutableLogState implements LoggableSnapshotSource {
        /**
         * Mutable quantity whose call-time value must be retained.
         */
        private int quantity;

        /**
         * Creates mutable state with one initial quantity.
         *
         * @param quantity initial quantity
         */
        private MutableLogState(final int quantity) {
            this.quantity = quantity;
        }

        /**
         * Changes the state after a diagnostic snapshot has been captured.
         *
         * @param quantity replacement quantity
         */
        private void setQuantity(final int quantity) {
            this.quantity = quantity;
        }

        /**
         * Captures the current quantity without retaining this mutable object.
         *
         * @return detached diagnostic snapshot
         */
        @Override
        public Loggable snapshotForLogging() {
            return new LogStateSnapshot(quantity);
        }
    }

    /**
     * Detached structured snapshot used by {@link MutableLogState}.
     */
    private static final class LogStateSnapshot implements Loggable {
        /**
         * Quantity captured before later source mutation.
         */
        private final int quantity;

        /**
         * Creates one detached snapshot.
         *
         * @param quantity captured quantity
         */
        private LogStateSnapshot(final int quantity) {
            this.quantity = quantity;
        }

        /**
         * Writes structured state while deliberately redacting a credential.
         *
         * @param writer structure-aware writer
         */
        @Override
        public void writeLogValue(final DiagValueWriter writer) {
            writer.writeObject(fields -> {
                fields.put("quantity", quantity)
                .put("credential", "[redacted]")
                .putArray(
                    "labels",
                    items -> items.add("mutable").add("snapshot")
                );
            });
        }
    }

    /**
     * Text-only implementation exercising the default writer path.
     */
    private static final class TextLoggable implements Loggable {
        /**
         * Creates one text-only test value.
         */
        private TextLoggable() {
        }

        /**
         * Returns the safe diagnostic text selected by this object.
         *
         * @return safe text
         */
        @Override
        public String toLoggableString() {
            return "safe summary";
        }
    }

    /**
     * In-memory unit sink that evaluates messages only after policy selects records.
     */
    private static final class RecordingSink implements DiagSink {
        /**
         * Selected records in delivery order.
         */
        private final List<DiagRecord> records = new ArrayList<>();

        /**
         * Retains one selected record without changing its fields.
         *
         * @param record selected record
         */
        @Override
        public synchronized void write(final DiagRecord record) {
            records.add(record);
        }

        /**
         * @return delivered record kinds in delivery order
         */
        private List<DiagRecordKind> kinds() {
            return records.stream().map(DiagRecord::kind).toList();
        }

        /**
         * Returns message records separately from the structural records.
         *
         * @return ordinary messages in delivery order
         */
        private List<String> ordinaryMessages() {
            return (
                records.stream()
                .filter(record -> record.kind() == DiagRecordKind.MESSAGE)
                .map(DiagRecord::message)
                .toList()
            );
        }

        /**
         * @return evaluated messages in delivery order
         */
        private List<String> messages() {
            return records.stream().map(DiagRecord::message).toList();
        }
    }
}
