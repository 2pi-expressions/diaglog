// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

/**
 * Action taken when retained history exhausts a configured bound.
 */
public enum BufferOverflowPolicy {
    /**
     * Drop the oldest non-structural records and later emit one explicit sequence-gap record.
     */
    DROP_OLDEST,

    /**
     * Flush retained history and switch the request to immediate delivery.
     */
    ACTIVATE,

    /**
     * Discard the triggering operation's buffered ordinary history and emit explicit gap evidence.
     */
    CLEAR_BUFFER,
}
