// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Derives test invocations from the public overload shapes and checks their retained records.
 */
final class LoggingOverloadsTest {
    /**
     * A literal shared by the fixed and supplied-message forms.
     */
    private static final String MESSAGE = "queued work";

    /**
     * Independent formatting oracle for the template forms.
     */
    private static final String FORMATTED = "queued inner 23";

    /**
     * Forms each level offers: nine that take the message's value and six that take a supplier.
     */
    private static final int FORMS = 15;

    /**
     * Creates the test fixture used by JUnit.
     */
    LoggingOverloadsTest() {
    }

    @Test
    void everyConvenienceOverloadPreservesSeverityMessageInstanceAndFailure() throws ReflectiveOperationException {
        final List<DiagRecord> delivered = new ArrayList<>();
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.builder()
            .immediateThreshold(DiagLevelCriteria.OFF)
            .activationThreshold(DiagLevelCriteria.OFF)
            .build(),

            delivered::add
        );
        final DiagLogger logger = manager.logger(getClass());
        final Set<Set<String>> shapes = new HashSet<>();
        for (final DiagLevel level : DiagLevel.values()) {
            final String name = level.name().toLowerCase(Locale.ROOT);
            final List<Method> methods = (
                Arrays.stream(DiagLogger.class.getMethods())
                .filter(method -> name.equals(method.getName()) || (name + "Lazy").equals(method.getName()))
                .toList()
            );
            assertEquals(FORMS, methods.size(), () -> name + " must expose every value and supplier form");
            shapes.add(methods.stream().map(method -> shape(method, name)).collect(Collectors.toSet()));
            for (final Method method : methods) {
                verifyOverload(logger, delivered, level, method);
            }
        }
        assertEquals(1, shapes.size(), () -> "every level must offer the same forms, not " + shapes);
    }

    @Test
    void everyRunTimeLevelOverloadPreservesSeverityMessageInstanceAndFailure() throws ReflectiveOperationException {
        final List<DiagRecord> delivered = new ArrayList<>();
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.builder()
            .immediateThreshold(DiagLevelCriteria.OFF)
            .activationThreshold(DiagLevelCriteria.OFF)
            .build(),

            delivered::add
        );
        final DiagLogger logger = manager.logger(getClass());
        final List<Method> methods = (
            Arrays.stream(DiagLogger.class.getMethods())
            .filter(method -> "log".equals(method.getName()) || "logLazy".equals(method.getName()))
            .toList()
        );
        assertEquals(FORMS - 1, methods.size(), "the run-time level forms need no text-first template overload");
        for (final DiagLevel level : DiagLevel.values()) {
            for (final Method method : methods) {
                verifyOverload(logger, delivered, level, method);
            }
        }
    }

    /**
     * Names one overload's form independently of its level, such as {@code LLazy(Throwable, Supplier)}.
     *
     * @param method the overload
     * @param level the level's method name
     *
     * @return the form
     */
    private static String shape(final Method method, final String level) {
        return (
            method.getName().replaceFirst("^" + level, "L") + Arrays.stream(method.getParameterTypes())
            .map(Class::getSimpleName).collect(Collectors.joining(", ", "(", ")"))
        );
    }

    private static void verifyOverload(
        final DiagLogger logger, final List<DiagRecord> delivered, final DiagLevel level, final Method method
    ) throws ReflectiveOperationException {
        delivered.clear();
        final Invocation invocation = new Invocation(method, level);
        try (DiagScope request = logger.openScope("operation")) {
            method.invoke(logger, invocation.arguments());
            assertTrue(delivered.isEmpty(), () -> method + " bypassed the request buffer");
            assertEquals(0, invocation.evaluations(), () -> method + " evaluated a deferred message at submission");
            request.flush();

            final List<DiagRecord> entries = (
                delivered.stream()
                .filter(record -> record.kind() == DiagRecordKind.MESSAGE)
                .toList()
            );
            assertEquals(1, entries.size(), () -> method + " must submit one message");
            final DiagRecord entry = entries.getFirst();
            assertEquals(level, entry.level(), () -> method + " submitted the wrong severity");
            assertEquals(invocation.expectedMessage(), entry.message(), method::toString);
            assertEquals(invocation.expectedMessage(), entry.message(), method::toString);
            assertEquals(invocation.deferred() ? 1 : 0, invocation.evaluations(), method::toString);
            assertSame(invocation.expectedFailure(), entry.throwable(), method::toString);
            final DiagValue instance = entry.context().values().get("instance.id");
            if (invocation.expectedInstance() == null) {
                assertNull(instance, () -> method + " must not invent instance attribution");
            } else {
                assertEquals(DiagValue.text(invocation.expectedInstance()), instance, method::toString);
            }
        }
    }

    /**
     * Supplies valid arguments from the documented overload shapes, with independent expected record values.
     */
    private static final class Invocation {
        private final Object[] supplied;
        private final AtomicInteger supplierCalls = new AtomicInteger();
        private final boolean template;
        private final boolean supplier;
        private final @Nullable Throwable failure;
        private final @Nullable String instance;
        private final DiagLevel level;

        private Invocation(final Method method, final DiagLevel level) {
            this.level = level;
            final List<Class<?>> parameters = List.of(method.getParameterTypes());
            template = method.isVarArgs();
            supplier = parameters.contains(Supplier.class);
            failure = parameters.contains(Throwable.class) ? new IllegalStateException("test operation failed") : null;
            final boolean stringTail = parameters.stream().filter(String.class::equals).count() > 1;
            final Object actor = parameters.contains(LoggingObject.class) ? new Actor() : new Object();
            instance = (
                parameters.contains(Object.class) || parameters.contains(LoggingObject.class)
                ? Integer.toString(System.identityHashCode(actor)) : null
            );
            supplied = new Object[parameters.size()];
            final int firstText = parameters.indexOf(String.class);
            for (int index = 0; index < supplied.length; index++) {
                final Class<?> parameter = parameters.get(index);
                supplied[index] = (
                    String.class.equals(parameter)
                    ? textArgument(index == firstText)
                    : argument(parameter, actor, stringTail)
                );
            }
        }

        private String textArgument(final boolean firstString) {
            if (!firstString) return "inner";
            return template ? "queued {} {}" : MESSAGE;
        }

        private @Nullable Object argument(
            final Class<?> parameter, final Object actor, final boolean stringTail
        ) {
            if (Object[].class.equals(parameter)) {
                return stringTail ? new Object[] { 23 } : new Object[] { "inner", 23 };
            }
            if (Supplier.class.equals(parameter)) {
                return (Supplier<String>) () -> {
                    supplierCalls.incrementAndGet();
                    return MESSAGE;
                };
            }
            if (Throwable.class.equals(parameter)) return failure;
            if (DiagLevel.class.equals(parameter)) return level;
            if (Object.class.equals(parameter) || LoggingObject.class.equals(parameter)) return actor;
            throw new AssertionError("Unmodeled convenience argument " + parameter);
        }

        private Object[] arguments() {
            return supplied.clone();
        }

        private @Nullable Throwable expectedFailure() {
            return failure;
        }

        private @Nullable String expectedInstance() {
            return instance;
        }

        private String expectedMessage() {
            return template ? FORMATTED : MESSAGE;
        }

        private boolean deferred() {
            return supplier;
        }

        private int evaluations() {
            return supplierCalls.get();
        }
    }

    /**
     * Uses the interface's default identity without overriding lookup.
     */
    private static final class Actor implements LoggingObject {
    }
}
