// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

/**
 * Supplies an operational correlation identifier when an object is passed directly to a logging call.
 *
 * <p>The identifier is diagnostic context, not semantic identity, authorization evidence, or a durable external
 * reference. Implementations should override {@link #getLoggingInstanceId()} when they already own a stable,
 * non-secret correlation value. The default is only stable for the object's lifetime in one JVM and may collide
 * with another object's identity hash.</p>
 */
public interface LoggingObject {
    /**
     * Returns this object's diagnostic correlation identifier.
     *
     * <p>The default uses the decimal string representation of {@link System#identityHashCode(Object)}. It does
     * not call an overridden {@code hashCode()} implementation and does not retain the object.</p>
     *
     * @return nonblank diagnostic correlation identifier
     */
    default String getLoggingInstanceId() {
        return Integer.toString(System.identityHashCode(this));
    }
}
