// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.Objects;

/**
 * Includes an object's fully qualified Java class name with its controlled diagnostic representation.
 *
 * <p>The default {@link #writeLogValue(DiagValueWriter)} implementation writes the same
 * {@code "$class"}/{@code "$value"} envelope as {@link DiagValueWriter#writeTyped(Class, Loggable)}. Implementations
 * supply only the value content, so every adopter follows one type-tag convention. Use
 * {@link ConciseTypedLoggable} when the smaller but potentially ambiguous simple class name is sufficient.</p>
 */
@FunctionalInterface
public interface TypedLoggable extends Loggable {
    /**
     * Writes this object's content without repeating its Java class.
     *
     * <p>The method must synchronously write exactly one value and must not retain the writer.</p>
     *
     * @param writer structure-aware writer owned by DiagLog
     */
    void writeLogContent(DiagValueWriter writer);

    /**
     * Writes this object's fully qualified class and controlled content.
     *
     * @param writer structure-aware writer owned by DiagLog
     */
    @Override
    default void writeLogValue(final DiagValueWriter writer) {
        Objects.requireNonNull(writer, "writer").writeTyped(getClass(), this::writeLogContent);
    }
}
