// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Renders typed diagnostic values for logging libraries whose events and context hold only text.
 */
@PackageAccess(
    reason = "DiagValue delegates its provider projection to this package collaborator; private nesting would mix "
    + "value and rendering responsibilities, while public or protected access would expose an internal encoding."
)
final class DiagValueRenderer {
    /**
     * First UTF-16 code unit that does not require JSON control-character escaping.
     */
    private static final char CONTROL_CHARACTER_LIMIT = 0x20;

    /**
     * Lowercase digits used by the canonical four-digit escape.
     */
    private static final char[] HEX_DIGITS = "0123456789abcdef".toCharArray();

    /**
     * Prevents construction of the renderer namespace.
     */
    private DiagValueRenderer() {
    }

    /**
     * Renders one diagnostic value as a compact text projection.
     *
     * @param value value to render
     *
     * @return compact JSON for structures and non-text scalars
     */
    @PackageAccess(
        reason = "DiagValue owns the public projection API but delegates rendering here; public or protected access "
        + "would expose an internal provider-boundary encoding."
    )
    static String render(final DiagValue value) {
        final StringBuilder target = new StringBuilder();
        appendValue(target, value);
        return target.toString();
    }

    /**
     * Appends one value as compact JSON.
     *
     * @param target rendering destination
     * @param value value to append
     */
    private static void appendValue(final StringBuilder target, final DiagValue value) {
        switch (value.getKind()) {
            case NULL -> target.append("null");
            case TEXT -> appendString(target, (String) Objects.requireNonNull(value.toNativeValue()));
            case BOOLEAN, NUMBER -> target.append(Objects.requireNonNull(value.toNativeValue()));
            case ARRAY -> appendArray(target, arrayContent(value));
            case OBJECT -> appendObject(target, objectContent(value));
        }
    }

    /**
     * Casts array content after the value kind has established its shape.
     *
     * @param value array-shaped value
     *
     * @return immutable array content
     */
    @SuppressWarnings("unchecked")
    private static List<DiagValue> arrayContent(final DiagValue value) {
        return (List<DiagValue>) Objects.requireNonNull(value.toNativeValue());
    }

    /**
     * Casts object content after the value kind has established its shape.
     *
     * @param value object-shaped value
     *
     * @return immutable object content
     */
    @SuppressWarnings("unchecked")
    private static Map<String, DiagValue> objectContent(final DiagValue value) {
        return (Map<String, DiagValue>) Objects.requireNonNull(value.toNativeValue());
    }

    /**
     * Appends an array in encounter order.
     *
     * @param target rendering destination
     * @param values array content
     */
    private static void appendArray(final StringBuilder target, final List<DiagValue> values) {
        target.append('[');
        for (int index = 0; index < values.size(); index++) {
            if (index != 0) target.append(',');
            appendValue(target, values.get(index));
        }
        target.append(']');
    }

    /**
     * Appends an object in insertion order.
     *
     * @param target rendering destination
     * @param values object content
     */
    private static void appendObject(final StringBuilder target, final Map<String, DiagValue> values) {
        target.append('{');
        boolean separator = false;
        for (final Map.Entry<String, DiagValue> entry : values.entrySet()) {
            if (separator) target.append(',');
            separator = true;
            appendString(target, entry.getKey());
            appendValue(target.append(':'), entry.getValue());
        }
        target.append('}');
    }

    /**
     * Appends one JSON string with control and delimiter escaping.
     *
     * @param target rendering destination
     * @param value source text
     */
    private static void appendString(final StringBuilder target, final String value) {
        target.append('"');
        for (int index = 0; index < value.length(); index++) {
            appendCharacter(target, value.charAt(index));
        }
        target.append('"');
    }

    /**
     * Appends one ordinary or escaped string character.
     *
     * @param target rendering destination
     * @param character character to append
     */
    private static void appendCharacter(final StringBuilder target, final char character) {
        switch (character) {
            case '"' -> target.append("\\\"");
            case '\\' -> target.append("\\\\");
            case '\b' -> target.append("\\b");
            case '\f' -> target.append("\\f");
            case '\n' -> target.append("\\n");
            case '\r' -> target.append("\\r");
            case '\t' -> target.append("\\t");
            default -> appendOrdinaryOrControl(target, character);
        }
    }

    /**
     * Appends an ordinary character or one four-digit control-character escape.
     *
     * @param target rendering destination
     * @param character character to append
     */
    private static void appendOrdinaryOrControl(final StringBuilder target, final char character) {
        if (character >= CONTROL_CHARACTER_LIMIT) {
            target.append(character);
            return;
        }
        appendFourDigitHex(target.append("\\u"), character);
    }

    /**
     * Appends one UTF-16 code unit as exactly four lowercase hexadecimal digits.
     *
     * @param target rendering destination
     * @param character code unit to append
     */
    private static void appendFourDigitHex(final StringBuilder target, final char character) {
        target.append(HEX_DIGITS[(character >>> 12) & 0xf])
        .append(HEX_DIGITS[(character >>> 8) & 0xf])
        .append(HEX_DIGITS[(character >>> 4) & 0xf])
        .append(HEX_DIGITS[character & 0xf]);
    }
}
