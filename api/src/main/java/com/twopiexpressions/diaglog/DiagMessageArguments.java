// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Captures deferred template arguments without leaving loggable objects tied to later source state.
 */
@PackageAccess(
    reason = "DiagLogger delegates template argument capture to this package collaborator; private nesting would "
    + "mix API overloads and capture policy, while public or protected access would expose an internal mechanism."
)
final class DiagMessageArguments {
    /**
     * Prevents construction of the capture namespace.
     */
    private DiagMessageArguments() {
    }

    /**
     * Copies an argument array, detaching structured values and values with an explicit logging contract.
     *
     * @param arguments caller-owned template arguments
     *
     * @return private array safe to retain for deferred formatting
     */
    @PackageAccess(
        reason = "DiagLogger owns the public formatting API but delegates its capture rule here; public or protected "
        + "access would expose an internal deferred-message mechanism."
    )
    static Object[] snapshot(final Object... arguments) {
        final Object[] copied = Arrays.copyOf(
            Objects.requireNonNull(arguments, "arguments"), arguments.length
        );
        for (int index = 0; index < copied.length; index++) {
            final Object argument = copied[index];
            if (requiresCapture(argument)) {
                copied[index] = DiagCallbackValues.capture(argument);
            }
        }
        return copied;
    }

    /**
     * Selects explicit logging contracts and structured arguments whose contents may carry one.
     *
     * @param argument deferred argument value
     *
     * @return whether to use the logging value capture before retention
     */
    private static boolean requiresCapture(@Nullable final Object argument) {
        return argument != null && (
            argument instanceof LoggableSnapshotSource
            || argument instanceof Loggable
            || argument instanceof Map<?, ?>
            || argument instanceof Iterable<?>
            || argument.getClass().isArray()
        );
    }

    /**
     * Prepends one string argument to an existing caller-owned vararg array.
     *
     * @param firstArgument first string argument
     * @param additionalArguments remaining arguments
     *
     * @return new argument array preserving the original order
     */
    @PackageAccess(
        reason = "Logging convenience interfaces share overload disambiguation through this helper; public or "
        + "protected access would expose internal vararg plumbing."
    )
    static Object[] prepend(@Nullable final String firstArgument, final Object @Nullable ... additionalArguments) {
        // Null arguments are values: a lone null array, as Java passes a single null, means one null value.
        final Object[] remaining = additionalArguments == null ? new Object[] { null } : additionalArguments;
        final Object[] arguments = new Object[remaining.length + 1];
        arguments[0] = firstArgument;
        System.arraycopy(remaining, 0, arguments, 1, remaining.length);
        return arguments;
    }

    /**
     * Captures an already formed immutable string in a supplier without further construction.
     *
     * @param message message to retain
     *
     * @return fixed message supplier
     */
    @PackageAccess(
        reason = "Logger lifecycle and convenience interfaces share this zero-formatting path; public or protected "
        + "access would expose internal submission plumbing."
    )
    static Supplier<String> fixed(final String message) {
        final String required = Objects.requireNonNull(message, "message");
        return () -> required;
    }

    /**
     * Captures a caller-owned argument array now and formats only when delivered.
     *
     * @param template non-null template whose {@code {}} placeholders take the arguments in order
     * @param arguments values to substitute for {@code {}} placeholders
     *
     * @return deferred formatter over a captured argument-array snapshot
     */
    @PackageAccess(
        reason = "Logger lifecycle and convenience interfaces share one template contract; public or protected "
        + "access would expose internal submission plumbing."
    )
    static Supplier<String> formatted(final String template, final Object @Nullable ... arguments) {
        final String requiredTemplate = Objects.requireNonNull(template, "template");
        // A lone null argument reaches a variable-arity method as a null array; it means one null value.
        final Object[] supplied = arguments == null ? new Object[] { null } : arguments;
        // Arguments beyond the placeholders are never written, so they are neither captured nor converted.
        final Object[] captured = snapshot(
            Arrays.copyOf(supplied, Math.min(supplied.length, placeholders(requiredTemplate)))
        );
        return () -> render(requiredTemplate, captured);
    }

    /**
     * Counts the placeholders that {@link #fill} replaces, by its rules for escaped braces.
     *
     * @param template requested layout
     *
     * @return the number of arguments the template can take
     */
    private static int placeholders(final String template) {
        int count = 0;
        int position = template.indexOf("{}");
        while (position >= 0) {
            final boolean escaped = position > 0 && template.charAt(position - 1) == '\\';
            final boolean escapeEscaped = escaped && position > 1 && template.charAt(position - 2) == '\\';
            if (!escaped || escapeEscaped) {
                count++;
                position = template.indexOf("{}", position + 2);
            } else {
                position = template.indexOf("{}", position + 1);
            }
        }
        return count;
    }

    /**
     * Converts the captured arguments to text, calling application-owned string conversion, and fills the template.
     *
     * @param template requested layout
     * @param captured private retained argument array
     *
     * @return the message
     */
    private static String render(final String template, final Object... captured) {
        final String[] texts = new String[captured.length];
        for (int index = 0; index < captured.length; index++) {
            final Object argument = captured[index];
            texts[index] = argument == null ? "null" : text(argument);
        }
        return fill(template, texts);
    }

    /**
     * Converts one supplied message, scope name or template argument to text, calling application-owned string
     * conversion.
     *
     * <p>Text is used as written. An object with a diagnostic representation, such as a {@link Loggable} or a
     * collection, is captured and written through that representation; any other object through its
     * {@code toString()}. A failing conversion leaves a marker in place of the text.</p>
     *
     * @param value supplied object
     *
     * @return its text
     */
    @PackageAccess(
        reason = "Deferred messages and scope names, resolved by the runtime, follow the template argument rule."
    )
    // Custom renderers may propagate checked failures.
    @SuppressWarnings({ "PMD.AvoidCatchingGenericException", "CatchingUnchecked" })
    static String text(final Object value) {
        if (value instanceof String written) return written;
        final Object rendered = requiresCapture(value) ? DiagCallbackValues.capture(value) : value;
        try {
            return rendered.toString();
        } catch (final Exception failure) {
            return DiagCallbackValues.failureMarker(failure);
        }
    }

    /**
     * Replaces each {@code {}} placeholder of a template with the next argument.
     *
     * <p>A backslash before a placeholder keeps it as literal text: {@code \{}} writes {@code {}} and takes no
     * argument. A doubled backslash keeps one backslash and fills the placeholder, so {@code \\{}} writes a backslash
     * and the argument. Once the arguments run out, the rest of the template stays exactly as written, escaping
     * backslashes included, and arguments beyond the placeholders are ignored without being converted. These rules
     * are the ones that the common Java logging facades use, so messages read the same wherever they are written.</p>
     *
     * @param template requested layout
     * @param arguments argument texts, in placeholder order
     *
     * @return the filled template
     */
    @PackageAccess(reason = "The template rules are tested directly in this package; nothing else fills templates.")
    static String fill(final String template, final String... arguments) {
        final StringBuilder message = new StringBuilder(template.length() + 16 * arguments.length);
        int position = 0;
        int argument = 0;
        while (argument < arguments.length) {
            final int placeholder = template.indexOf("{}", position);
            if (placeholder < 0) {
                break;
            }
            final boolean escaped = placeholder > 0 && template.charAt(placeholder - 1) == '\\';
            final boolean escapeEscaped = escaped && placeholder > 1 && template.charAt(placeholder - 2) == '\\';
            if (escaped && !escapeEscaped) {
                // The backslash is dropped and the brace written literally; the next search starts at the closing
                // brace.
                message.append(template, position, placeholder - 1).append('{');
                position = placeholder + 1;
                continue;
            }
            // A doubled backslash leaves one backslash before the argument.
            message.append(template, position, escaped ? placeholder - 1 : placeholder).append(arguments[argument]);
            argument++;
            position = placeholder + 2;
        }
        return message.append(template, position, template.length()).toString();
    }

    /**
     * Requires a throwable supplied to an explicit failure convenience method.
     *
     * @param failure submitted failure
     *
     * @return same non-null failure
     */
    @PackageAccess(
        reason = "Failure convenience interfaces share one validation contract; public or protected access would "
        + "expose internal submission plumbing."
    )
    static Throwable requireFailure(final Throwable failure) {
        return Objects.requireNonNull(failure, "failure");
    }
}
