// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.Objects;

/**
 * Includes an object's concise Java class name with its controlled diagnostic representation.
 *
 * <p>The simple name reduces log volume but can be ambiguous when different packages contain classes with the
 * same name. Anonymous classes, whose simple name is empty, fall back to the fully qualified binary name.</p>
 */
@FunctionalInterface
public interface ConciseTypedLoggable extends TypedLoggable {
    /**
     * Writes this object's concise class and controlled content.
     *
     * @param writer structure-aware writer owned by DiagLog
     */
    @Override
    default void writeLogValue(final DiagValueWriter writer) {
        Objects.requireNonNull(writer, "writer").writeConciseTyped(getClass(), this::writeLogContent);
    }
}
