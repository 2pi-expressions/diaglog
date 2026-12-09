// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.Objects;

/**
 * Supplies a concise value-omitted representation containing only the simple Java class name.
 *
 * <p>This convenience is shorter than {@link OmittedLoggable} but can be ambiguous when different packages contain
 * classes with the same simple name. Use it when that tradeoff is acceptable for the application's diagnostics.
 * No object state is read.</p>
 */
public interface ConciseOmittedLoggable extends OmittedLoggable {
    /**
     * Writes an omission marker and this object's simple Java class name without reading object state.
     *
     * @param writer structure-aware writer owned by DiagLog
     */
    @Override
    default void writeLogValue(final DiagValueWriter writer) {
        Objects.requireNonNull(writer, "writer").write(DiagLogText.omission(getClass().getSimpleName()));
    }
}
