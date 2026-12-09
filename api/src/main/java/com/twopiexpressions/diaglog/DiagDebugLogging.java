// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.function.Supplier;

/**
 * Debug-level methods composed into {@link DiagLogger}, for diagnostic detail that helps troubleshooting.
 *
 * <p>The methods named {@code debug} take the message itself: fixed text, or a template whose {@code {}}
 * placeholders are filled on delivery. The methods named {@code debugLazy} take a supplier that builds the message
 * only if the event is delivered; the supplier may return text or another object, such as a {@link Loggable},
 * which is written as a template argument would be. Each form exists with and without a failure, and with and
 * without an object to which the event is attributed. Every level offers the same methods.</p>
 */
@SuppressWarnings({
    "InconsistentOverloads", // An attributed object and a failure lead, so they cannot be taken for arguments.
    "PMD.GuardLogStatement", // DiagLog selects events itself and keeps deferred messages unbuilt.
    "PMD.TooManyMethods", // Every level offers the same fifteen forms; splitting them would hide that symmetry.
})
public interface DiagDebugLogging extends DiagLogEmitter {
    /**
     * Submits a debug message.
     *
     * @param message message text
     */
    default void debug(final String message) {
        emit(DiagLevel.DEBUG, DiagMessageArguments.fixed(message), null);
    }

    /**
     * Submits a debug message built from a template on delivery.
     *
     * @param template message template whose {@code {}} placeholders take the arguments in order
     * @param arguments values captured now and substituted on delivery
     */
    default void debug(final String template, final Object... arguments) {
        emit(DiagLevel.DEBUG, DiagMessageArguments.formatted(template, arguments), null);
    }

    /**
     * Submits a debug message built from a template whose first argument is text. This form keeps such a call from
     * being read as one attributed to the template.
     *
     * @param template message template whose {@code {}} placeholders take the arguments in order
     * @param firstArgument first value substituted on delivery
     * @param additionalArguments remaining values captured now and substituted on delivery
     */
    default void debug(final String template, final String firstArgument, final Object... additionalArguments) {
        debug(template, DiagMessageArguments.prepend(firstArgument, additionalArguments));
    }

    /**
     * Submits a debug message attributed to an object.
     *
     * @param instance object to which the event is attributed
     * @param template message template whose {@code {}} placeholders take the arguments in order
     * @param arguments values captured now and substituted on delivery
     */
    default void debug(final Object instance, final String template, final Object... arguments) {
        emit(instance, DiagLevel.DEBUG, DiagMessageArguments.formatted(template, arguments), null);
    }

    /**
     * Submits a debug message attributed to an object that supplies its own diagnostic identifier.
     *
     * @param instance object to which the event is attributed, supplying its own diagnostic identifier
     * @param template message template whose {@code {}} placeholders take the arguments in order
     * @param arguments values captured now and substituted on delivery
     */
    default void debug(final LoggingObject instance, final String template, final Object... arguments) {
        emit(instance, DiagLevel.DEBUG, DiagMessageArguments.formatted(template, arguments), null);
    }

    /**
     * Submits a debug message with a failure.
     *
     * @param failure failure that the destination renders separately from the message
     * @param message message text
     */
    default void debug(final Throwable failure, final String message) {
        emit(DiagLevel.DEBUG, DiagMessageArguments.fixed(message), DiagMessageArguments.requireFailure(failure));
    }

    /**
     * Submits a debug message with a failure, built from a template on delivery.
     *
     * @param failure failure that the destination renders separately from the message
     * @param template message template whose {@code {}} placeholders take the arguments in order
     * @param arguments values captured now and substituted on delivery
     */
    default void debug(final Throwable failure, final String template, final Object... arguments) {
        emit(
            DiagLevel.DEBUG,
            DiagMessageArguments.formatted(template, arguments),
            DiagMessageArguments.requireFailure(failure)
        );
    }

    /**
     * Submits a debug message with a failure, attributed to an object.
     *
     * @param instance object to which the event is attributed
     * @param failure failure that the destination renders separately from the message
     * @param template message template whose {@code {}} placeholders take the arguments in order
     * @param arguments values captured now and substituted on delivery
     */
    default void debug(
        final Object instance, final Throwable failure, final String template, final Object... arguments
    ) {
        emit(
            instance,
            DiagLevel.DEBUG,
            DiagMessageArguments.formatted(template, arguments),
            DiagMessageArguments.requireFailure(failure)
        );
    }

    /**
     * Submits a debug message with a failure, attributed to an object that supplies its own diagnostic identifier.
     *
     * @param instance object to which the event is attributed, supplying its own diagnostic identifier
     * @param failure failure that the destination renders separately from the message
     * @param template message template whose {@code {}} placeholders take the arguments in order
     * @param arguments values captured now and substituted on delivery
     */
    default void debug(
        final LoggingObject instance, final Throwable failure, final String template, final Object... arguments
    ) {
        emit(
            instance,
            DiagLevel.DEBUG,
            DiagMessageArguments.formatted(template, arguments),
            DiagMessageArguments.requireFailure(failure)
        );
    }

    /**
     * Submits a debug message that is built only if it is delivered.
     *
     * @param message builds the message, called at most once and only if the event is delivered
     */
    default void debugLazy(final Supplier<?> message) {
        emit(DiagLevel.DEBUG, message, null);
    }

    /**
     * Submits a debug message attributed to an object, built only if it is delivered.
     *
     * @param instance object to which the event is attributed
     * @param message builds the message, called at most once and only if the event is delivered
     */
    default void debugLazy(final Object instance, final Supplier<?> message) {
        emit(instance, DiagLevel.DEBUG, message, null);
    }

    /**
     * Submits a debug message attributed to an object that supplies its own diagnostic identifier, built only if it is
     * delivered.
     *
     * @param instance object to which the event is attributed, supplying its own diagnostic identifier
     * @param message builds the message, called at most once and only if the event is delivered
     */
    default void debugLazy(final LoggingObject instance, final Supplier<?> message) {
        emit(instance, DiagLevel.DEBUG, message, null);
    }

    /**
     * Submits a debug message with a failure, built only if it is delivered.
     *
     * @param failure failure that the destination renders separately from the message
     * @param message builds the message, called at most once and only if the event is delivered
     */
    default void debugLazy(final Throwable failure, final Supplier<?> message) {
        emit(DiagLevel.DEBUG, message, DiagMessageArguments.requireFailure(failure));
    }

    /**
     * Submits a debug message with a failure, attributed to an object, built only if it is delivered.
     *
     * @param instance object to which the event is attributed
     * @param failure failure that the destination renders separately from the message
     * @param message builds the message, called at most once and only if the event is delivered
     */
    default void debugLazy(final Object instance, final Throwable failure, final Supplier<?> message) {
        emit(instance, DiagLevel.DEBUG, message, DiagMessageArguments.requireFailure(failure));
    }

    /**
     * Submits a debug message with a failure, attributed to an object that supplies its own diagnostic identifier,
     * built only if it is delivered.
     *
     * @param instance object to which the event is attributed, supplying its own diagnostic identifier
     * @param failure failure that the destination renders separately from the message
     * @param message builds the message, called at most once and only if the event is delivered
     */
    default void debugLazy(final LoggingObject instance, final Throwable failure, final Supplier<?> message) {
        emit(instance, DiagLevel.DEBUG, message, DiagMessageArguments.requireFailure(failure));
    }
}
