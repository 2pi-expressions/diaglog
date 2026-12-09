// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagTextToken;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.IOException;

/**
 * Scans compact columns and decodes positional tokens.
 */
@PackageAccess(reason = "Only the compact recording reader uses this cursor.")
final class TextColumns {
    /**
     * Physical line.
     */
    private final String line;

    /**
     * Delimiter to recognize outside JSON values.
     */
    private final String separator;

    /**
     * Start of the next column, or one past the line when exhausted.
     */
    private int offset;

    /**
     * Starts at the first column.
     *
     * @param line input line
     * @param separator inter-column delimiter
     */
    @PackageAccess(reason = "The recording reader supplies the separator declared in its segment.")
    TextColumns(final String line, final String separator) {
        this.line = line;
        this.separator = separator;
    }

    /**
     * Indicates whether another column is expected, including a malformed empty final column.
     *
     * @return whether the cursor has not consumed the last column
     */
    @PackageAccess(reason = "The reader checks optional payload columns and the record boundary.")
    boolean hasNext() {
        return offset <= line.length();
    }

    /**
     * Reads the next complete column.
     *
     * @return encoded token
     *
     * @throws IOException when a required column or delimiter is missing
     */
    @PackageAccess(reason = "The reader consumes each complete positional field.")
    String next() throws IOException {
        if (offset >= line.length()) {
            throw new IOException("missing compact text column");
        }
        final char first = line.charAt(offset);
        final int end = switch (first) {
            case '"' -> stringEnd(line, offset);
            case '{' -> objectEnd(line, offset);
            default -> bareEnd();
        };
        if (end < line.length() && !line.startsWith(separator, end)) {
            throw new IOException("invalid compact text column delimiter");
        }
        final String token = line.substring(offset, end);
        offset = end == line.length() ? end + 1 : end + separator.length();
        return token;
    }

    /**
     * Finds the end of a bare column.
     *
     * @return delimiter position or end of line
     *
     * @throws IOException when an empty bare column occurs
     */
    private int bareEnd() throws IOException {
        final int delimiter = line.indexOf(separator, offset);
        if (delimiter == offset) {
            throw new IOException("missing compact text column");
        }
        return delimiter == -1 ? line.length() : delimiter;
    }

    /**
     * Locates the boundary of a JSON string. The JSON decoder validates its contents.
     *
     * @param line physical input line
     * @param start position of the opening quote
     *
     * @return position after the closing quote
     *
     * @throws IOException when the string is incomplete
     */
    @PackageAccess(reason = "Typed input layouts recognize the same JSON string framing.")
    static int stringEnd(final String line, final int start) throws IOException {
        if (start >= line.length() || line.charAt(start) != '"') {
            throw new IOException("expected a JSON-quoted column");
        }
        int index = start + 1;
        while (index < line.length()) {
            final char character = line.charAt(index);
            index++;
            switch (character) {
                case '"' -> {
                    return index;
                }
                case '\\' -> index++;
                default -> {
                    // Ordinary string character.
                }
            }
        }
        throw new IOException("unterminated JSON string in compact text");
    }

    /**
     * Locates the boundary of a JSON object while skipping quoted content.
     *
     * @param line physical input line
     * @param start position of the opening brace
     *
     * @return position after the closing brace
     *
     * @throws IOException when the object is incomplete
     */
    @PackageAccess(reason = "Typed input layouts recognize JSON objects even when values contain separators.")
    static int objectEnd(final String line, final int start) throws IOException {
        int depth = 1;
        int index = start + 1;
        while (index < line.length()) {
            final char character = line.charAt(index);
            index++;
            switch (character) {
                case '"' -> index = stringEnd(line, index - 1);
                case '{' -> depth++;
                case '}' -> {
                    depth--;
                    if (depth == 0) {
                        return index;
                    }
                }
                default -> {
                    // The JSON decoder validates content between object and string boundaries.
                }
            }
        }
        throw new IOException("unterminated JSON object in compact text");
    }

    /**
     * Consumes one required text column.
     *
     * @param bare whether this layout permits a bare value
     *
     * @return decoded text
     *
     * @throws IOException when the column is invalid
     */
    @PackageAccess(reason = "The recording reader decodes required logger and identity columns.")
    String text(final boolean bare) throws IOException {
        return decodeText(next(), bare);
    }

    /**
     * Reads one of two permitted literal header values.
     *
     * @param enabled spelling for true
     * @param disabled spelling for false
     *
     * @return selected option
     *
     * @throws IOException when the token is unknown
     */
    @PackageAccess(reason = "Header options use two known literals per setting.")
    boolean choice(final String enabled, final String disabled) throws IOException {
        final String value = next();
        if (value.equals(enabled)) {
            return true;
        }
        if (value.equals(disabled)) {
            return false;
        }
        throw new IOException("expected " + enabled + " or " + disabled);
    }

    /**
     * Decodes a text token without treating a reserved absence marker as a literal value.
     *
     * @param value encoded token
     * @param bare whether this layout permits a bare token
     *
     * @return logical text
     *
     * @throws IOException when the token is invalid
     */
    @PackageAccess(reason = "Optional positional values are first checked for the absence marker.")
    static String decodeText(final String value, final boolean bare) throws IOException {
        if (value.startsWith("\"")) {
            return DiagEventCodec.readTextJson(value, String.class);
        }
        if (bare && DiagTextToken.canBeBare(value)) {
            return value;
        }
        throw new IOException("expected a text column");
    }

    /**
     * Decodes a positive sequence or the absent marker.
     *
     * @return coordinate, or zero for absence
     *
     * @throws IOException when the value is neither a sequence nor absence
     */
    @PackageAccess(reason = "The reader consumes original and scope sequence columns.")
    long coordinate() throws IOException {
        final String value = next();
        if (DiagTextLayout.ABSENT.equals(value)) {
            return 0;
        }
        if (value.startsWith("#")) {
            final long sequence = Long.parseLong(value, 1, value.length(), 10);
            if (sequence > 0) {
                return sequence;
            }
        }
        throw new IOException("expected a positive sequence coordinate");
    }

}
