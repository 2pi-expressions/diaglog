// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Submission of diagnostic events, underlying the level methods of {@link DiagLogger}.
 *
 * <p>Applications normally call a level's methods, such as {@code debug} and {@code debugLazy}. The methods named
 * {@code log} and {@code logLazy} offer the same forms for a level chosen at run time, for a component that
 * deliberately accepts any level. The three {@code emit} methods are what an implementation provides; every other
 * method calls one of them.</p>
 *
 * <p>A message supplier may return text, which is the message as written, or any other object, such as a
 * {@link Loggable}, which is written as a template argument would be: through its diagnostic representation when it
 * has one, otherwise through {@code toString()}. A supplier that fails or returns {@code null} leaves a marker in
 * place of the message.</p>
 */
@SuppressWarnings({
    "InconsistentOverloads", // An attributed object and a failure lead, so they cannot be taken for arguments.
    "PMD.TooManyMethods", // Every level offers the same fifteen forms; splitting them would hide that symmetry.
})
public interface DiagLogEmitter {
    /**
     * Submits an event for the current operation. Implementations provide this method.
     *
     * @param level the event's level
     * @param message builds the message, called at most once and only if the event is delivered
     * @param failure failure that the destination renders separately, or {@code null}
     */
    void emit(DiagLevel level, Supplier<?> message, @Nullable Throwable failure);

    /**
     * Submits an event attributed to an object. Implementations provide this method.
     *
     * @param instance object to which the event is attributed
     * @param level the event's level
     * @param message builds the message, called at most once and only if the event is delivered
     * @param failure failure that the destination renders separately, or {@code null}
     */
    void emit(Object instance, DiagLevel level, Supplier<?> message, @Nullable Throwable failure);

    /**
     * Submits an event attributed to an object that supplies its own diagnostic identifier. Implementations provide
     * this method.
     *
     * @param instance object to which the event is attributed, supplying its own diagnostic identifier
     * @param level the event's level
     * @param message builds the message, called at most once and only if the event is delivered
     * @param failure failure that the destination renders separately, or {@code null}
     */
    void emit(LoggingObject instance, DiagLevel level, Supplier<?> message, @Nullable Throwable failure);

    /**
     * Submits a message at a level chosen at run time.
     *
     * @param level the event's level
     * @param message message text
     */
    default void log(final DiagLevel level, final String message) {
        emit(level, DiagMessageArguments.fixed(message), null);
    }

    /**
     * Submits a message at a level chosen at run time, built from a template on delivery.
     *
     * @param level the event's level
     * @param template message template whose {@code {}} placeholders take the arguments in order
     * @param arguments values captured now and substituted on delivery
     */
    default void log(final DiagLevel level, final String template, final Object... arguments) {
        emit(level, DiagMessageArguments.formatted(template, arguments), null);
    }

    /**
     * Submits a message at a level chosen at run time, attributed to an object.
     *
     * @param instance object to which the event is attributed
     * @param level the event's level
     * @param template message template whose {@code {}} placeholders take the arguments in order
     * @param arguments values captured now and substituted on delivery
     */
    default void log(final Object instance, final DiagLevel level, final String template, final Object... arguments) {
        emit(instance, level, DiagMessageArguments.formatted(template, arguments), null);
    }

    /**
     * Submits a message at a level chosen at run time, attributed to an object that supplies its own diagnostic
     * identifier.
     *
     * @param instance object to which the event is attributed, supplying its own diagnostic identifier
     * @param level the event's level
     * @param template message template whose {@code {}} placeholders take the arguments in order
     * @param arguments values captured now and substituted on delivery
     */
    default void log(
        final LoggingObject instance, final DiagLevel level, final String template, final Object... arguments
    ) {
        emit(instance, level, DiagMessageArguments.formatted(template, arguments), null);
    }

    /**
     * Submits a message with a failure at a level chosen at run time.
     *
     * @param level the event's level
     * @param failure failure that the destination renders separately from the message
     * @param message message text
     */
    default void log(final DiagLevel level, final Throwable failure, final String message) {
        emit(level, DiagMessageArguments.fixed(message), DiagMessageArguments.requireFailure(failure));
    }

    /**
     * Submits a message with a failure at a level chosen at run time, built from a template on delivery.
     *
     * @param level the event's level
     * @param failure failure that the destination renders separately from the message
     * @param template message template whose {@code {}} placeholders take the arguments in order
     * @param arguments values captured now and substituted on delivery
     */
    default void log(final DiagLevel level, final Throwable failure, final String template, final Object... arguments) {
        emit(level, DiagMessageArguments.formatted(template, arguments), DiagMessageArguments.requireFailure(failure));
    }

    /**
     * Submits a message with a failure at a level chosen at run time, attributed to an object.
     *
     * @param instance object to which the event is attributed
     * @param level the event's level
     * @param failure failure that the destination renders separately from the message
     * @param template message template whose {@code {}} placeholders take the arguments in order
     * @param arguments values captured now and substituted on delivery
     */
    default void log(
        final Object instance,
        final DiagLevel level,
        final Throwable failure,
        final String template,
        final Object... arguments
    ) {
        emit(
            instance,
            level,
            DiagMessageArguments.formatted(template, arguments),
            DiagMessageArguments.requireFailure(failure)
        );
    }

    /**
     * Submits a message with a failure at a level chosen at run time, attributed to an object that supplies its own
     * diagnostic identifier.
     *
     * @param instance object to which the event is attributed, supplying its own diagnostic identifier
     * @param level the event's level
     * @param failure failure that the destination renders separately from the message
     * @param template message template whose {@code {}} placeholders take the arguments in order
     * @param arguments values captured now and substituted on delivery
     */
    default void log(
        final LoggingObject instance,
        final DiagLevel level,
        final Throwable failure,
        final String template,
        final Object... arguments
    ) {
        emit(
            instance,
            level,
            DiagMessageArguments.formatted(template, arguments),
            DiagMessageArguments.requireFailure(failure)
        );
    }

    /**
     * Submits a message at a level chosen at run time, built only if it is delivered.
     *
     * @param level the event's level
     * @param message builds the message, called at most once and only if the event is delivered
     */
    default void logLazy(final DiagLevel level, final Supplier<?> message) {
        emit(level, message, null);
    }

    /**
     * Submits a message at a level chosen at run time, attributed to an object, built only if it is delivered.
     *
     * @param instance object to which the event is attributed
     * @param level the event's level
     * @param message builds the message, called at most once and only if the event is delivered
     */
    default void logLazy(final Object instance, final DiagLevel level, final Supplier<?> message) {
        emit(instance, level, message, null);
    }

    /**
     * Submits a message at a level chosen at run time, attributed to an object that supplies its own diagnostic
     * identifier, built only if it is delivered.
     *
     * @param instance object to which the event is attributed, supplying its own diagnostic identifier
     * @param level the event's level
     * @param message builds the message, called at most once and only if the event is delivered
     */
    default void logLazy(final LoggingObject instance, final DiagLevel level, final Supplier<?> message) {
        emit(instance, level, message, null);
    }

    /**
     * Submits a message with a failure at a level chosen at run time, built only if it is delivered.
     *
     * @param level the event's level
     * @param failure failure that the destination renders separately from the message
     * @param message builds the message, called at most once and only if the event is delivered
     */
    default void logLazy(final DiagLevel level, final Throwable failure, final Supplier<?> message) {
        emit(level, message, DiagMessageArguments.requireFailure(failure));
    }

    /**
     * Submits a message with a failure at a level chosen at run time, attributed to an object, built only if it is
     * delivered.
     *
     * @param instance object to which the event is attributed
     * @param level the event's level
     * @param failure failure that the destination renders separately from the message
     * @param message builds the message, called at most once and only if the event is delivered
     */
    default void logLazy(
        final Object instance, final DiagLevel level, final Throwable failure, final Supplier<?> message
    ) {
        emit(instance, level, message, DiagMessageArguments.requireFailure(failure));
    }

    /**
     * Submits a message with a failure at a level chosen at run time, attributed to an object that supplies its own
     * diagnostic identifier, built only if it is delivered.
     *
     * @param instance object to which the event is attributed, supplying its own diagnostic identifier
     * @param level the event's level
     * @param failure failure that the destination renders separately from the message
     * @param message builds the message, called at most once and only if the event is delivered
     */
    default void logLazy(
        final LoggingObject instance, final DiagLevel level, final Throwable failure, final Supplier<?> message
    ) {
        emit(instance, level, message, DiagMessageArguments.requireFailure(failure));
    }
}
