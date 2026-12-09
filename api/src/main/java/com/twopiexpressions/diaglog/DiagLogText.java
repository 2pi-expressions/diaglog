// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Objects;

/**
 * Keeps control-character escaping at text layout boundaries.
 */
@PackageAccess(
    reason = "Core context validation and provider delivery share the same controls without exporting the helper."
)
final class DiagLogText {
    /**
     * Prevents instantiation of the package's encoding helper.
     */
    private DiagLogText() {
    }

    /**
     * Builds the omission marker from trusted Java type information.
     *
     * @param typeName qualified or simple type name to expose
     *
     * @return state-free marker
     */
    @PackageAccess(reason = "Capture and the two omission interfaces share one spelling for the state-free marker.")
    static String omission(final String typeName) {
        return "<<omitted:" + typeName + ">>";
    }

    /**
     * Escapes line-breaking and control code points without changing ordinary diagnostic text.
     *
     * @param value message or context value selected for delivery
     *
     * @return value that cannot introduce a physical log line or terminal control sequence
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    static String escape(final String value) {
        Objects.requireNonNull(value, "value");
        final int first = firstControl(value);
        if (first == value.length()) return value;
        final StringBuilder escaped = new StringBuilder(value.length() + 8).append(value, 0, first);
        int offset = first;
        while (offset < value.length()) {
            final int codePoint = value.codePointAt(offset);
            if (requiresEscape(codePoint)) {
                appendEscape(escaped, codePoint);
            } else {
                escaped.appendCodePoint(codePoint);
            }
            offset += Character.charCount(codePoint);
        }
        return escaped.toString();
    }

    /**
     * Finds the first character that changes physical or visual record boundaries.
     *
     * @param text logical message or context text
     *
     * @return first position needing escaping, or the length for plain text
     */
    private static int firstControl(final String text) {
        int offset = 0;
        while (offset < text.length()) {
            final int codePoint = text.codePointAt(offset);
            if (requiresEscape(codePoint)) return offset;
            offset += Character.charCount(codePoint);
        }
        return offset;
    }

    /**
     * Tests whether a code point could create a second physical line or a terminal control sequence.
     *
     * @param codePoint Unicode code point under inspection
     *
     * @return whether the code point requires escaping
     */
    private static boolean requiresEscape(final int codePoint) {
        return codePoint == '\\' || Character.isISOControl(codePoint) || controlsLayout(codePoint);
    }

    /**
     * Identifies Unicode line separators and explicit direction controls.
     *
     * @param codePoint code point under inspection
     *
     * @return whether physical or visual layout can be affected
     */
    @PackageAccess(reason = "Provider text and JSON text tokens share the same Unicode layout controls.")
    static boolean controlsLayout(final int codePoint) {
        return (
            (codePoint >= 0x2028 && codePoint <= 0x202e)
            || (codePoint >= 0x2066 && codePoint <= 0x2069)
            || codePoint == 0x061c || codePoint == 0x200e || codePoint == 0x200f
        );
    }

    /**
     * Appends one code point's single-line representation without allocating an intermediate string.
     *
     * @param escaped destination containing the escaped value
     * @param codePoint code point known to require escaping
     */
    private static void appendEscape(final StringBuilder escaped, final int codePoint) {
        switch (codePoint) {
            case '\\' -> escaped.append("\\\\");
            case '\n' -> escaped.append("\\n");
            case '\r' -> escaped.append("\\r");
            case '\t' -> escaped.append("\\t");
            default -> escaped.append("\\u{").append(Integer.toHexString(codePoint)).append('}');
        }
    }
}
