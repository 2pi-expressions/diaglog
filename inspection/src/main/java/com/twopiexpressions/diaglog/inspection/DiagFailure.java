// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Immutable, transport-safe description of a logged failure.
 *
 * <p>The description is produced only by a sink or renderer. Application logging calls continue to pass the
 * original {@link Throwable} without eagerly formatting it.</p>
 */
@SuppressWarnings("PMD.DataClass") // This immutable value is the structured failure interchange contract.
public final class DiagFailure {
    /**
     * Maximum cause/suppression nesting at the structured sink boundary.
     */
    private static final int MAXIMUM_DEPTH = 16;

    /**
     * Maximum distinct throwable objects expanded for one event.
     */
    private static final int MAXIMUM_FAILURES = 64;

    /**
     * Maximum suppressed references followed per throwable, including links to already visited failures.
     */
    private static final int MAXIMUM_SUPPRESSED_LINKS = 64;

    /**
     * Maximum rendered frames per expanded throwable.
     */
    private static final int MAXIMUM_FRAMES = 128;

    /**
     * Marker when a throwable reference cannot be expanded within the depth or graph limit.
     */
    private static final DiagFailure OMITTED = (
        new DiagFailure("diaglog.OmittedFailure", "failure traversal limit reached", List.of(), null, List.of())
    );

    /**
     * Marker when a throwable is already represented elsewhere in the graph.
     */
    private static final DiagFailure REPEATED = (
        new DiagFailure("diaglog.RepeatedFailure", "already visited this throwable", List.of(), null, List.of())
    );

    /**
     * Failure implementation name.
     */
    private final String type;

    /**
     * Optional failure detail.
     */
    private final @Nullable String message;

    /**
     * Immutable stack trace lines.
     */
    private final List<String> stack;

    /**
     * Optional causal failure.
     */
    private final @Nullable DiagFailure cause;

    /**
     * Immutable suppressed failures.
     */
    private final List<DiagFailure> suppressed;

    /**
     * Creates one immutable failure description.
     *
     * @param type failure implementation name
     * @param message optional failure detail
     * @param stack rendered stack frames without a leading exception line
     * @param cause optional causal failure
     * @param suppressed suppressed failures in source order
     */
    public DiagFailure(
        @JsonProperty(required = true) final String type,
        @JsonProperty(required = true) @Nullable final String message,
        @JsonProperty(required = true) final List<String> stack,
        @JsonProperty(required = true) @Nullable final DiagFailure cause,
        @JsonProperty(required = true) final List<DiagFailure> suppressed
    ) {
        this.type = requireText(type, "type");
        this.message = message;
        this.stack = List.copyOf(stack);
        this.cause = cause;
        this.suppressed = List.copyOf(suppressed);
    }

    /**
     * Captures a throwable without retaining mutable throwable identity. It keeps the first representation of
     * each throwable, then uses explicit markers for repeated links and for bounded depth, count, or frame omissions.
     *
     * @param throwable failure to describe
     *
     * @return immutable, bounded description
     */
    public static DiagFailure capture(final Throwable throwable) {
        return capture(
            Objects.requireNonNull(throwable, "throwable"),
            0,
            Collections.newSetFromMap(
                new IdentityHashMap<>()
            )
        );
    }

    /**
     * Describes one graph node, prioritizing the causal chain over suppressed failures when capacity runs out.
     *
     * @param throwable current failure
     * @param depth distance from the original failure
     * @param visited graph identities expanded so far
     *
     * @return captured failure or an omission marker
     */
    private static DiagFailure capture(final Throwable throwable, final int depth, final Set<Throwable> visited) {
        if (depth >= MAXIMUM_DEPTH || visited.size() >= MAXIMUM_FAILURES) return OMITTED;
        if (!visited.add(throwable)) return REPEATED;
        final Throwable sourceCause = throwable.getCause();
        final DiagFailure cause = sourceCause == null ? null : capture(sourceCause, depth + 1, visited);
        return new DiagFailure(
            throwable.getClass().getName(),
            throwable.getMessage(),
            describeFrames(throwable.getStackTrace()),
            cause,
            captureSuppressed(throwable.getSuppressed(), depth + 1, visited)
        );
    }

    /**
     * Renders the earliest stack frames and identifies truncation in the existing stack representation.
     *
     * @param frames cloned stack from the throwable
     *
     * @return captured stack descriptions
     */
    private static List<String> describeFrames(final StackTraceElement... frames) {
        final int frameCount = Math.min(frames.length, MAXIMUM_FRAMES);
        final List<String> stack = new ArrayList<>(frameCount + 1);
        for (int index = 0; index < frameCount; index++) {
            stack.add(frames[index].toString());
        }
        if (frames.length > frameCount) {
            stack.add("... " + (frames.length - frameCount) + " frames omitted");
        }
        return stack;
    }

    /**
     * Follows suppressed references in their observed order within the per-failure and shared graph limits.
     *
     * @param failures suppressed references
     * @param depth distance of these references from the original failure
     * @param visited graph identities already expanded
     *
     * @return captured suppressed descriptions, with an omission marker if necessary
     */
    // Only this sentinel means truncation.
    private static List<DiagFailure> captureSuppressed(
        final Throwable[] failures, final int depth, final Set<Throwable> visited
    ) {
        final List<DiagFailure> suppressed = new ArrayList<>();
        for (final Throwable failure : failures) {
            if (suppressed.size() == MAXIMUM_SUPPRESSED_LINKS) {
                suppressed.add(OMITTED);
                break;
            }
            final DiagFailure captured = capture(failure, depth, visited);
            suppressed.add(captured);
            if (captured == OMITTED) break;
        }
        return suppressed;
    }

    /**
     * Returns the failure implementation name.
     *
     * @return failure implementation name
     */
    public String getType() {
        return type;
    }

    /**
     * Returns the optional failure detail.
     *
     * @return optional failure detail
     */
    public @Nullable String getMessage() {
        return message;
    }

    /**
     * Returns the stack frames.
     *
     * @return immutable stack frames in original order
     */
    public List<String> getStack() {
        return stack;
    }

    /**
     * Returns the optional causal failure.
     *
     * @return optional causal failure
     */
    public @Nullable DiagFailure getCause() {
        return cause;
    }

    /**
     * Returns suppressed failures.
     *
     * @return immutable suppressed failures in original order
     */
    public List<DiagFailure> getSuppressed() {
        return suppressed;
    }

    /**
     * Validates required descriptive text.
     *
     * @param value candidate text
     * @param subject argument name
     *
     * @return validated text
     */
    private static String requireText(final String value, final String subject) {
        final String required = Objects.requireNonNull(value, subject);
        if (required.isBlank()) {
            throw new IllegalArgumentException(subject + " must not be blank");
        }
        return required;
    }
}
