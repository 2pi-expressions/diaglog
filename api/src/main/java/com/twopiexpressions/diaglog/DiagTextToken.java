// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.Objects;

/**
 * Immutable text field with reusable JSON-quoted and automatically bare representations.
 */
public final class DiagTextToken {
    /**
     * ASCII grammar for a text token that needs no quoting.
     */
    private static final boolean[] BARE = bareCharacters();

    /**
     * Logical text shared by all destinations.
     */
    private final String logicalText;

    /**
     * Complete JSON string token.
     */
    private final String quoted;

    /**
     * Bare token when the value has no syntactic meaning, otherwise the quoted token.
     */
    private final String automatic;

    /**
     * Prepares both representations at the lifetime of the logical value.
     *
     * @param value logical text to render
     */
    public DiagTextToken(final String value) {
        logicalText = Objects.requireNonNull(value, "value");
        quoted = quote(value);
        automatic = canBeBare(value) ? value : quoted;
    }

    /**
     * Returns the original value.
     *
     * @return logical text
     */
    public String value() {
        return logicalText;
    }

    /**
     * Selects a prepared representation without scanning or allocating.
     *
     * @param bareWhenSafe whether to allow an unambiguous bare token
     *
     * @return text token ready to append
     */
    public String render(final boolean bareWhenSafe) {
        return bareWhenSafe ? automatic : quoted;
    }

    /**
     * Renders a value that changes from record to record.
     *
     * @param value logical text
     * @param bareWhenSafe whether to allow an unambiguous bare token
     *
     * @return text token ready to append
     */
    public static String renderValue(final String value, final boolean bareWhenSafe) {
        return bareWhenSafe && canBeBare(value) ? value : quote(value);
    }

    /**
     * Encodes logical text as a single-line JSON string.
     *
     * @param value logical text
     *
     * @return quoted JSON token
     */
    public static String quote(final String value) {
        final StringBuilder result = new StringBuilder(value.length() + 2).append('"');
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            switch (character) {
                case '"' -> result.append("\\\"");
                case '\\' -> result.append("\\\\");
                case '\n' -> result.append("\\n");
                case '\r' -> result.append("\\r");
                case '\t' -> result.append("\\t");
                default -> {
                    if (needsEscape(character)) {
                        appendUnicodeEscape(result, character);
                    } else {
                        result.append(character);
                    }
                }
            }
        }
        return result.append('"').toString();
    }

    /**
     * Escapes raw controls that JSON allows inside strings but that affect a terminal or line reader.
     * Call this on compact JSON that has already escaped JSON's mandatory control characters.
     *
     * @param json encoded JSON value
     *
     * @return equivalent JSON safe to display on one line
     */
    public static String escapeJsonControls(final String json) {
        int first = 0;
        while (first < json.length() && !needsEscape(json.charAt(first))) {
            first++;
        }
        if (first == json.length()) {
            return json;
        }

        final StringBuilder escaped = new StringBuilder(json.length() + 8).append(json, 0, first);
        for (int index = first; index < json.length(); index++) {
            final char character = json.charAt(index);
            if (needsEscape(character)) {
                appendUnicodeEscape(escaped, character);
            } else {
                escaped.append(character);
            }
        }
        return escaped.toString();
    }

    /**
     * Identifies characters that affect line and terminal rendering, including unpaired UTF-16 surrogates.
     *
     * @param character current character
     *
     * @return whether to use a JSON Unicode escape
     */
    private static boolean needsEscape(final char character) {
        return (
            Character.isISOControl(character) || DiagLogText.controlsLayout(character)
            || Character.isSurrogate(character)
        );
    }

    /**
     * Appends an escape without a temporary hex string.
     *
     * @param result destination
     * @param character character being encoded
     */
    private static void appendUnicodeEscape(final StringBuilder result, final char character) {
        result.append("\\u");
        for (int shift = 12; shift >= 0; shift -= 4) {
            result.append(Character.forDigit((character >>> shift) & 15, 16));
        }
    }

    /**
     * Recognizes letters, digits and punctuation used by ordinary logger names and source locations.
     *
     * @param value logical token
     *
     * @return whether the value is nonempty, unambiguous and free of delimiters
     */
    public static boolean canBeBare(final String value) {
        if (value.isEmpty() || "-".equals(value)) {
            return false;
        }
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character >= BARE.length || !BARE[character]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Prepares constant-time membership tests for the compact text alphabet.
     *
     * @return lookup table for ASCII characters
     */
    private static boolean[] bareCharacters() {
        final boolean[] accepted = new boolean[128];
        final String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_.$/:()<>@+-";
        for (int index = 0; index < alphabet.length(); index++) {
            accepted[alphabet.charAt(index)] = true;
        }
        return accepted;
    }
}
