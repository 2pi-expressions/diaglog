// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.Objects;

/**
 * Supplies an explicit value-omitted diagnostic representation.
 *
 * <p>This convenience contract is suitable for secrets and other values whose state must never enter diagnostic
 * output. The representation records only that the value was deliberately omitted and the implementing Java type.
 * The reserved {@code <<omitted:...>>} frame distinguishes omission from ordinary application text.
 * DiagLog capture emits the marker even if the class also offers a custom writer or snapshot. Review other
 * exposure paths, such as passing manually formatted strings or sending the object to a different logging API.</p>
 */
public interface OmittedLoggable extends Loggable {
    /**
     * Writes an omission marker and this object's fully qualified Java type without reading object state.
     *
     * @param writer structure-aware writer owned by DiagLog
     */
    @Override
    default void writeLogValue(final DiagValueWriter writer) {
        Objects.requireNonNull(writer, "writer").write(DiagLogText.omission(getClass().getName()));
    }
}
