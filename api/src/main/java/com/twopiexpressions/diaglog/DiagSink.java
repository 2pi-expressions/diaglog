// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

/**
 * Delivery boundary for records selected by request buffering policy.
 *
 * <p>Production code normally uses a destination from one of DiagLog's provider modules, which writes through a
 * logging library the application already uses. This interface also permits purpose-built appenders and deterministic
 * unit evidence without exposing request-buffer internals. A destination whose library keeps per-thread context can
 * also implement {@link DiagAmbientContext}.</p>
 */
@FunctionalInterface
public interface DiagSink {
    /**
     * Delivers one record. Implementations may evaluate {@link DiagRecord#message()} but must preserve the
     * supplied sequence, context and throwable.
     *
     * @param record selected diagnostic record
     */
    void write(DiagRecord record);

    /**
     * Hands one record to a logging library, so that a DiagLog capture wrapper installed in that library recognizes
     * the library's event as this record instead of capturing it again as a new one. A destination that writes
     * through another logging library makes that call inside {@code emission}, on the same thread.
     *
     * @param record the record being written
     * @param emission the call into the logging library
     */
    static void forward(final DiagRecord record, final Runnable emission) {
        RuntimeRegistration.provider().forward(record, emission);
    }
}
