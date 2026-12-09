// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.Objects;

/**
 * Supplies a concise type-and-process-identity representation using the simple Java class name.
 *
 * <p>This convenience is shorter than {@link IdentityLoggable} but can be ambiguous when different packages contain
 * classes with the same simple name. Use it when that tradeoff is acceptable for the application's diagnostics.
 * No object state is read.</p>
 */
public interface ConciseIdentityLoggable extends IdentityLoggable {
    /**
     * Writes this object's simple Java class name and unsigned hexadecimal process-local identity hash.
     *
     * @param writer structure-aware writer owned by DiagLog
     */
    @Override
    default void writeLogValue(final DiagValueWriter writer) {
        final String identityHash = Integer.toUnsignedString(System.identityHashCode(this), 16);
        Objects.requireNonNull(writer, "writer").write("<<" + getClass().getSimpleName() + ':' + identityHash + ">>");
    }
}
