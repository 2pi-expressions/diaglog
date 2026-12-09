// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

/**
 * Names of the fields that DiagLog adds to an event when a destination writes it through another logging library.
 *
 * <p>A destination writes them as structured key-value pairs or as entries of the library's per-thread context, and
 * DiagLog's inspection tools read them back. A layout that keeps them keeps each event's original time, order, level,
 * kind and nesting, however the library itself orders and labels events.</p>
 */
@SuppressWarnings("PMD.DataClass") // A table of names: the constants are the class's whole purpose.
public final class DiagFields {
    /**
     * The event's original time, before buffering delayed its writing.
     */
    public static final String TIMESTAMP = "diaglog.timestamp";

    /**
     * The event's sequence number, which orders the events of one process.
     */
    public static final String SEQUENCE = "diaglog.sequence";

    /**
     * The event's DiagLog level, which a library with fewer levels may not show.
     */
    public static final String LEVEL = "diaglog.level";

    /**
     * The kind of record: a message, or the opening, ending or failure of a request or scope.
     */
    public static final String KIND = "diaglog.kind";

    /**
     * The sequence number of the opening of the event's request.
     */
    public static final String REQUEST = "diaglog.request";

    /**
     * The sequence number of the opening of the event's innermost scope.
     */
    public static final String SCOPE = "diaglog.scope";

    /**
     * The sequence number of the opening of the scope that encloses the event's scope.
     */
    public static final String OUTER_SCOPE = "diaglog.outerScope";

    /**
     * Where in the application the event was submitted, when call sites are captured.
     */
    public static final String CALL_SITE = "diaglog.callSite";

    /**
     * The identity of the DiagLog runtime whose sequence numbers the event carries.
     */
    public static final String RUNTIME = "diaglog.runtime";

    /**
     * The identifier of the thread on which the event was submitted.
     */
    public static final String THREAD = "diaglog.thread";

    /**
     * The context values that the event's request or scope adds or replaces.
     */
    public static final String CONTEXT_ADDITIONS = "context.additions";

    /**
     * The context names that the event's request or scope removes.
     */
    public static final String CONTEXT_REMOVALS = "context.removals";

    /**
     * Not instantiable: constants only.
     */
    private DiagFields() {
    }
}
