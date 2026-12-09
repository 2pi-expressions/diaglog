// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.Objects;

/**
 * Supplies a type-and-process-identity diagnostic representation without exposing object state.
 *
 * <p>This convenience contract is suitable for otherwise generic instances whose state is irrelevant or unsafe to
 * log but whose appearances should be correlated within one running Java process. The identity hash is neither a
 * domain identifier nor a globally unique value. It is meaningful only together with the Java type and process
 * that produced the log.</p>
 */
public interface IdentityLoggable extends Loggable {
    /**
     * Writes this object's Java type and unsigned hexadecimal process-local identity hash.
     *
     * @param writer structure-aware writer owned by DiagLog
     */
    @Override
    default void writeLogValue(final DiagValueWriter writer) {
        final String identityHash = Integer.toUnsignedString(System.identityHashCode(this), 16);
        Objects.requireNonNull(writer, "writer").write("<<" + getClass().getName() + ':' + identityHash + ">>");
    }
}
