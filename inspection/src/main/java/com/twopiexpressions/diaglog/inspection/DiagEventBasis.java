// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

/**
 * Identifies the evidence available for an inspected event's coordinates.
 */
public enum DiagEventBasis {
    /**
     * Native recording with runtime, thread, occurrence, and structural coordinates.
     */
    NATIVE,

    /**
     * JUL text with explicit DiagLog occurrence time and sequence. The runtime is only known within the file.
     */
    JUL_OCCURRENCE,

    /**
     * JUL text carrying provider delivery time and file position without original occurrence coordinates.
     */
    JUL_DELIVERY,

    /**
     * Compact text with original sequence, run identity, scope links and typed context.
     */
    COMPACT_TEXT,

    /**
     * Plain provider text carrying delivery time, thread name and file position.
     */
    PROVIDER_DELIVERY,

    /**
     * Explicit typed layout carrying timestamps and any record-local fields.
     */
    LAYOUT_TEXT;

    /**
     * Reports whether the input can provide typed diagnostic context.
     *
     * @return whether record-local or inherited context is available to queries
     */
    public boolean hasContextData() {
        return this == LAYOUT_TEXT || hasScopeData();
    }

    /**
     * Reports whether events carry typed context and sufficient scope links for structural inspection.
     *
     * @return whether scope and context queries are supported
     */
    public boolean hasScopeData() {
        return this == NATIVE || this == COMPACT_TEXT;
    }
}
