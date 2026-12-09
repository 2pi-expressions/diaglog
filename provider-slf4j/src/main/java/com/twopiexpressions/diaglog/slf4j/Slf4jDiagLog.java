// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.slf4j;

import com.twopiexpressions.diaglog.DiagSink;

/**
 * Creates DiagLog destinations that write through the SLF4J 2.x API.
 */
public final class Slf4jDiagLog {
    /**
     * Prevents instances of the destination factory namespace.
     */
    private Slf4jDiagLog() {
    }

    /**
     * Creates a destination whose records carry DiagLog's fields, and whose request and scope records also carry
     * the context changes they make.
     *
     * @return destination with compact per-record context
     *
     * @throws IllegalStateException if {@code -Dslf4j.provider} does not name the SLF4J binding
     */
    public static DiagSink sink() {
        return Slf4jDiagSink.create(/* fullContext= */ false);
    }

    /**
     * Creates a destination that also repeats the complete effective context in the MDC of every record, for layouts
     * that cannot reconstruct it from the request and scope records.
     *
     * @return destination with full per-record context
     *
     * @throws IllegalStateException if {@code -Dslf4j.provider} does not name the SLF4J binding
     */
    public static DiagSink sinkWithFullContext() {
        return Slf4jDiagSink.create(/* fullContext= */ true);
    }
}
