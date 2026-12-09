// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

/**
 * Semantic kind of one emitted diagnostic record.
 */
public enum DiagRecordKind {
    /**
     * Ordinary caller-authored log message.
     */
    MESSAGE,

    /**
     * Beginning of a diagnostic scope.
     */
    SCOPE_OPENED,

    /**
     * Explicit additions, replacements, or removals within the current block.
     */
    CONTEXT_CHANGED,

    /**
     * Normal end of a diagnostic scope.
     */
    SCOPE_CLOSED,

    /**
     * Exceptional end explicitly reported for a diagnostic scope.
     */
    SCOPE_FAILED,

    /**
     * Evidence that bounded retention discarded a sequence interval.
     */
    BUFFER_GAP,

    /**
     * The runtime activated the outermost block because of its configured threshold or retention policy.
     */
    AUTOMATIC_ACTIVATION,

    /**
     * Application code explicitly activated this block.
     */
    EXPLICIT_ACTIVATION,
}
