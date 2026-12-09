// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Lazy messages and scope names written from supplied objects, and context values computed on first read.
 */
final class SuppliedValuesTest {
    /**
     * Context key used by the deferred entries.
     */
    private static final String KEY = "state";

    /**
     * Text that the test loggable writes.
     */
    private static final String HEALTHY = "healthy";

    /**
     * Creates the fixture for JUnit.
     */
    SuppliedValuesTest() {
    }

    @Test
    void lazyMessagesWriteSuppliedObjectsAsTemplateArguments() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add).logger(
            getClass()
        );
        final Object malformed = new Object() {
            @Override
            public String toString() {
                throw new IllegalArgumentException("private formatter detail");
            }
        };
        final List<Supplier<?>> suppliers = List.of(
            () -> "plain text",
            TextLoggable::new,
            StructuredLoggable::new,
            () -> List.of("first", 2),
            () -> 42,
            () -> malformed,
            () -> null
        );
        suppliers.forEach(log::infoLazy);

        final List<String> messages = records.stream().map(DiagRecord::message).toList();
        assertEquals(
            List.of("plain text", HEALTHY, "{\"remaining\":3,\"credential\":\"[redacted]\"}", "[\"first\",2]", "42"),
            messages.subList(0, 5),
            "text is written as supplied and other objects as template arguments are"
        );
        assertTrue(
            messages.get(5).contains("IllegalArgumentException") && !messages.get(5).contains("private"),
            () -> "a failing conversion leaves a marker without its detail: " + messages.get(5)
        );
        assertTrue(
            messages.get(6).contains("NullPointerException"),
            () -> "a supplier that returns nothing leaves a marker: " + messages.get(6)
        );
    }

    @Test
    void lazyScopeNamesWriteSuppliedObjects() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add).logger(
            getClass()
        );
        try (DiagScope request = log.openScope("operation"); DiagScope named = request.openScope(TextLoggable::new)) {
            try (DiagScope blank = log.openScope(BlankLoggable::new)) {
                assertTrue(blank.sequence() > named.sequence(), "the blank-named scope nests in the named one");
            }
            request.flush();
        }
        final List<String> messages = records.stream().map(DiagRecord::message).toList();
        assertTrue(
            messages.contains(DiagScope.OPENING_MESSAGE_PREFIX + HEALTHY),
            () -> "a supplied object names the scope through its representation: " + messages
        );
        assertTrue(
            messages.stream().anyMatch(message -> message.contains("IllegalArgumentException")),
            () -> "a blank supplied name leaves a marker: " + messages
        );
    }

    @Test
    void deferredContextRunsItsSupplierOnceWhenFirstRead() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add).logger(
            getClass()
        );
        final AtomicInteger evaluations = new AtomicInteger();
        final DiagLogger contextual = log.withLazy(
            KEY,
            () -> {
                evaluations.incrementAndGet();
                return new TextLoggable();
            }
        );
        contextual.info("first");
        contextual.info("second");
        assertEquals(0, evaluations.get(), "creating and submitting records must not run the supplier");

        final DiagValue value = records.getFirst().context().values().get(KEY);
        assertEquals(DiagValue.Kind.TEXT, value.getKind(), "the result is captured as an eager value would be");
        assertEquals(HEALTHY, value.toNativeValue(), "a loggable result is captured through its representation");
        assertEquals(HEALTHY, records.getLast().context().values().get(KEY).toLogString(), "records share the value");
        assertEquals(HEALTHY, value.toString(), "the value's text is its provider projection");
        assertEquals(1, evaluations.get(), "the supplier runs once for every record and reader");
    }

    @Test
    void deferredContextCapturesNullsAndRecoversFailures() {
        final DiagContext context = (
            DiagContext.ofLazy("absent", () -> null)
            .withLazy("failed", () -> { throw new IllegalStateException("private value"); })
            .withLazy("structured", () -> Map.of("items", List.of("kept")))
        );

        assertEquals(DiagValue.Kind.NULL, context.values().get("absent").getKind(), "a null result is the null value");
        final String failed = context.values().get("failed").toLogString();
        assertTrue(
            failed.contains("IllegalStateException") && !failed.contains("private"),
            () -> "a failing supplier leaves a marker without its detail: " + failed
        );
        assertEquals(
            "{\"items\":[\"kept\"]}",
            context.values().get("structured").toLogString(),
            "a structured result is captured as an eager value would be"
        );
    }

    @Test
    void deferredValuesCompareByIdentityWithoutRunningTheirSuppliers() {
        final AtomicInteger evaluations = new AtomicInteger();
        final Supplier<Object> source = evaluations::incrementAndGet;
        final DiagValue value = DiagContext.ofLazy(KEY, source).values().get(KEY);
        final DiagValue sameSource = DiagContext.empty().withLazy(KEY, source).values().get(KEY);

        assertEquals(value, value, "a deferred value equals itself");
        assertNotEquals(value, sameSource, "two deferred values are distinct even with the same supplier");
        assertEquals(System.identityHashCode(value), value.hashCode(), "a deferred value hashes by identity");
        assertEquals(0, evaluations.get(), "comparing context must never run a supplier");

        final DiagContext replaced = DiagContext.of(KEY, "eager").withLazy(KEY, () -> "deferred");
        assertEquals("deferred", replaced.values().get(KEY).toLogString(), "a deferred entry replaces an eager one");
        assertFalse(replaced.values().get(KEY).hasLogString("eager"), "the replaced value is gone");
    }

    /**
     * Loggable written as text.
     */
    private static final class TextLoggable implements Loggable {
        @Override
        public String toLoggableString() {
            return HEALTHY;
        }
    }

    /**
     * Loggable whose text is blank, which is not a valid scope name.
     */
    private static final class BlankLoggable implements Loggable {
        @Override
        public String toLoggableString() {
            return " ";
        }
    }

    /**
     * Loggable written as a structure that leaves out its secret.
     */
    private static final class StructuredLoggable implements Loggable {
        @Override
        public void writeLogValue(final DiagValueWriter writer) {
            writer.writeObject(object -> object.put("remaining", 3).put("credential", "[redacted]"));
        }
    }
}
