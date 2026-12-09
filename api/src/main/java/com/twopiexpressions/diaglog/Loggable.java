// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.Objects;

/**
 * Controls an immutable object's secret-aware representation in diagnostic context.
 *
 * <p>This contract is independent of {@link Object#toString()} and Java serialization. Implementations should
 * override {@link #writeLogValue(DiagValueWriter)} when fields need structure or redaction. The default is a text
 * scalar supplied by {@link #toLoggableString()} so adopting the interface does not require a structured writer on
 * the first change. Objects that need a detached, smaller or mutation-independent representation should implement
 * {@link LoggableSnapshotSource} instead. State-free values can use {@link OmittedLoggable},
 * {@link ConciseOmittedLoggable}, {@link IdentityLoggable} or {@link ConciseIdentityLoggable}.</p>
 */
public interface Loggable {
    /**
     * Writes this object's diagnostic representation.
     *
     * <p>The method is called synchronously while context is assembled. It must write exactly one value and must
     * not retain the writer.</p>
     *
     * @param writer structure-aware writer owned by DiagLog
     */
    default void writeLogValue(final DiagValueWriter writer) {
        Objects.requireNonNull(writer, "writer").write(toLoggableString());
    }

    /**
     * Returns the fallback text representation used by the default writer implementation.
     *
     * <p>Override this method when ordinary {@code toString()} contains unsuitable detail. Structured or secret-
     * aware objects should instead override {@link #writeLogValue(DiagValueWriter)}.</p>
     *
     * @return non-null diagnostic text
     */
    default String toLoggableString() {
        return toString();
    }
}
