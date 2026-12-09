// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * Protects the application and the rest of retained history from failed diagnostic callbacks.
 */
final class CallbackRecoveryTest {
    private static final String DETAILS = "details";

    /**
     * Creates a fixture for JUnit.
     */
    CallbackRecoveryTest() {
    }

    /**
     * Deferred templates detach containers and isolate ordinary object formatter failures.
     */
    @Test
    void templatesKeepCapturedCollectionsAndRecoverAThrowingToString() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add).logger(
            getClass()
        );
        final List<String> mutableList = new ArrayList<>(List.of("before"));
        final Object malformed = new Object() {
            @Override
            public String toString() {
                throw new IllegalArgumentException("formatter details");
            }
        };
        try (DiagScope request = log.openScope("operation")) {
            final LoggableSnapshotSource snapshot = TextLoggable::new;
            final Object[] inputs = {
                null,
                Map.of("items", mutableList),
                mutableList,
                new Object[] { "array" },
                snapshot,
                new TextLoggable(),
                malformed,
            };
            log.debug("deferred {} {} {} {} {} {} {}", inputs);
            mutableList.set(0, "changed");
            request.flush();
        }
        final String rendered = (
            records.stream().filter(record -> record.kind() == DiagRecordKind.MESSAGE)
            .findFirst().orElseThrow().message()
        );
        assertTrue(
            rendered.startsWith("deferred null {\"items\":[\"before\"]} [\"before\"] [\"array\"] healthy healthy "),
            "the formatted message must retain the original containers"
        );
        assertTrue(rendered.contains("IllegalArgumentException"), "a formatter failure must leave a type marker");
        assertFalse(rendered.contains("formatter details"), "a formatter failure must not expose its message");
    }

    @Test
    void preservesHistoryAndTopologyWhenDeferredCallbacksFail() {
        final List<DiagRecord> records = new ArrayList<>();
        final AtomicInteger names = new AtomicInteger();
        final DiagLogger log = DiagLogManager.create(
            DiagLoggingConfiguration.defaults(), records::add
        ).logger(getClass());
        try (
            DiagScope request = log.openScope("operation");
            DiagScope scope = log.openScope(() -> {
                names.incrementAndGet();
                throw new IllegalArgumentException("private scope name");
            })
        ) {
            log.debugLazy(() -> { throw new UnsupportedOperationException("private detail"); });
            log.debug("after failed callback");
            assertEquals(0, names.get(), "retention must leave the scope name lazy");
            assertTrue(scope.sequence() > request.sequence(), "the failed callback belongs to a nested scope");
            request.flush();
            records.forEach(DiagRecord::message);
        }
        final List<String> messages = records.stream().map(DiagRecord::message).toList();
        assertEquals(1, names.get(), "opening and closing must share one recovered name");
        assertTrue(
            messages.stream().anyMatch(message -> message.contains("UnsupportedOperationException")),
            "the ordinary replacement reports the callback exception type"
        );
        assertTrue(messages.contains("after failed callback"), "later retained records must still be delivered");
        assertFalse(
            messages.stream().anyMatch(message -> message.contains("private")),
            "callback exception messages may contain data that should never enter a log"
        );
        assertEquals(
            2,
            messages.stream().filter(message -> message.contains("IllegalArgumentException")).count(),
            "both scope boundaries must carry the same replacement"
        );
    }

    @Test
    @SuppressWarnings("PMD.GuardLogStatement") // Unconditional submission exercises the recovery boundary.
    void leavesRecordCoordinatesIntactWhenValueAndAttributionCallbacksFail() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = DiagLogManager.create(
            DiagLoggingConfiguration.defaults(), records::add
        ).logger(getClass());
        final LoggableSnapshotSource source = () -> { throw new IllegalStateException("private snapshot"); };
        log.with(DETAILS, List.of("kept", source)).info(new FailedIdentifier(), "entry with values {}", source);
        final DiagRecord event = records.getFirst();
        assertTrue(
            event.context().values().get(DETAILS).toLogString().contains("IllegalStateException")
            && event.context().values().get(DETAILS).toLogString().contains("kept"),

            "a failed structured context producer must leave an explicit marker"
        );
        assertTrue(
            event.context().values().get("instance.id").toLogString().contains("ArithmeticException"),
            "a failed identity producer must leave an explicit marker"
        );
        assertFalse(event.message().contains("private snapshot"), "template arguments must use the same safe marker");
        assertTrue(event.message().contains("IllegalStateException"), "a failed template argument must be recoverable");
    }

    @Test
    void discardsPartialWritesAndHonorsOmissionFromASnapshot() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = DiagLogManager.create(
            DiagLoggingConfiguration.defaults(), records::add
        ).logger(getClass());
        final LoggableSnapshotSource omittedState = HiddenSnapshot::new;

        log.with(DETAILS, new BrokenLoggable(), "credential", omittedState, "state", new TextLoggable())
        .info("converted state");

        final DiagContext context = records.getFirst().context();
        assertTrue(
            context.values().get(DETAILS).toLogString().contains("UnsupportedOperationException"),
            "a failed writer must leave a usable replacement"
        );
        assertFalse(
            context.values().get(DETAILS).toLogString().contains("partial"),
            "a value written before the callback failed must not be published"
        );
        assertTrue(
            context.values().get("credential").toLogString().contains("omitted"),
            "omission applies to the detached snapshot as well as the original value"
        );
        assertEquals(
            DiagValue.text("healthy"),
            context.values().get("state"),
            "a successful application callback in the same event must keep its normal value"
        );
    }

    private static final class BrokenLoggable implements Loggable {
        @Override
        public void writeLogValue(final DiagValueWriter writer) {
            writer.write("partial value");
            throw new UnsupportedOperationException("private implementation detail");
        }
    }

    private static final class TextLoggable implements Loggable {
        @Override
        public String toLoggableString() {
            return "healthy";
        }
    }

    private static final class HiddenSnapshot implements OmittedLoggable {
        // The snapshot conveys only that the data was omitted.
    }

    @Test
    void propagatesErrorsAndReleasesAnImplicitRequestThatCannotOpen() {
        final List<DiagRecord> records = new ArrayList<>();
        final AssertionError fatal = new AssertionError("assertion in application callback");
        final DiagLogger log = DiagLogManager.create(
            DiagLoggingConfiguration.builder().activationThreshold(DiagLevelCriteria.TRACE).build(),
            record -> {
                record.message();
                records.add(record);
            }
        ).logger(getClass());
        assertSame(
            fatal,
            assertThrows(
                AssertionError.class,
                () -> log.openScope(() -> { throw fatal; }),
                "an Error must leave the callback unchanged"
            ),
            "the original error must propagate"
        );
        log.info("outside the failed scope");
        assertEquals(0L, records.getLast().requestSequence(), "failed implicit scope must release its binding");
        assertSame(
            fatal,
            assertThrows(
                AssertionError.class,
                () -> log.info("{}", new FailedString(fatal)),
                "template formatting must not intercept an Error from toString"
            ),
            "the original error must propagate"
        );
    }

    private static final class FailedIdentifier implements LoggingObject {
        @Override
        public String getLoggingInstanceId() {
            throw new ArithmeticException("private identifier");
        }
    }

    private static final class FailedString {
        private final AssertionError failure;

        private FailedString(final AssertionError failure) {
            this.failure = failure;
        }

        @Override
        public String toString() {
            throw failure;
        }
    }
}
