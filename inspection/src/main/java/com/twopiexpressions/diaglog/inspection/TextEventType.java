// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Decodes message severities and structural tokens into the two coordinates used by inspection.
 *
 * @param kind normalized record kind
 * @param level message severity or the runtime's delivery level for structural records
 */
@PackageAccess(reason = "The compact reader supports both separate and combined classification columns.")
record TextEventType(DiagRecordKind kind, DiagLevel level) {
    /**
     * Original kind token for an ordinary message.
     */
    private static final String LEGACY_ENTRY = "ENTRY";

    /**
     * Runtime delivery levels used for filtering structural records in normalized inspection results.
     */
    private static final Map<String, TextEventType> STRUCTURE = Map.of(
        "OPEN",     new TextEventType(DiagRecordKind.SCOPE_OPENED, DiagLevel.TRACE),
        "CLOSE",    new TextEventType(DiagRecordKind.SCOPE_CLOSED, DiagLevel.TRACE),
        "FAIL",     new TextEventType(DiagRecordKind.SCOPE_FAILED, DiagLevel.ERROR),
        "CONTEXT",  new TextEventType(DiagRecordKind.CONTEXT_CHANGED, DiagLevel.TRACE),
        "GAP",      new TextEventType(DiagRecordKind.BUFFER_GAP, DiagLevel.WARN),
        "AUTO",     new TextEventType(DiagRecordKind.AUTOMATIC_ACTIVATION, DiagLevel.TRACE),
        "ACTIVATE", new TextEventType(DiagRecordKind.EXPLICIT_ACTIVATION, DiagLevel.TRACE)
    );

    /**
     * Reads the severity and kind of a v1 record without changing either recorded coordinate.
     *
     * @param severity recorded severity
     * @param token recorded kind token
     *
     * @return normalized classification
     */
    @PackageAccess(reason = "The original text profile supplied both coordinates.")
    static TextEventType readSeparate(final String severity, final String token) {
        final DiagLevel level = DiagLevel.valueOf(severity);
        if (LEGACY_ENTRY.equals(token)) {
            return new TextEventType(DiagRecordKind.MESSAGE, level);
        }
        final @Nullable TextEventType structure = STRUCTURE.get(token);
        if (structure == null) {
            throw new IllegalArgumentException("unknown compact DiagLog kind " + token);
        }
        return new TextEventType(structure.kind(), level);
    }

    /**
     * Interprets a v2 token as a structural kind with optional explicit severity or as the severity of a message.
     *
     * @param token recorded classification
     *
     * @return normalized classification
     */
    @PackageAccess(reason = "The current text profile combines the severity and kind columns.")
    static TextEventType readCombined(final String token) {
        final int separator = token.indexOf('/');
        if (separator >= 0) {
            return readSeparate(token.substring(separator + 1), token.substring(0, separator));
        }
        final @Nullable TextEventType structure = STRUCTURE.get(token);
        return structure == null ? new TextEventType(DiagRecordKind.MESSAGE, DiagLevel.valueOf(token)) : structure;
    }
}
