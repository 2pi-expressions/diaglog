// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A boundary between two typed fields on the same physical line.
 *
 * @param kind literal or whitespace matching
 * @param markers literal delimiters in expected order
 */
@PackageAccess(reason = "Inline layouts and layout files share the typed column scanner.")
record LayoutSeparator(Kind kind, List<String> markers) {
    /**
     * Creates an exact literal boundary.
     *
     * @param text separator from a file or name
     *
     * @return a literal boundary
     */
    @PackageAccess(reason = "Layout files retain their exact literal delimiters.")
    static LayoutSeparator literal(final String text) {
        return new LayoutSeparator(Kind.LITERAL, List.of(text));
    }

    /**
     * Resolves a name for boundaries between adjacent column declarations.
     *
     * @param name selected separator
     *
     * @return separator with the requested matching rules
     */
    @PackageAccess(reason = "Inline layouts can choose a default at unspecified boundaries.")
    static LayoutSeparator named(final String name) {
        return switch (name) {
            case "space" -> new LayoutSeparator(Kind.SPACE, List.of());
            case "whitespace" -> new LayoutSeparator(Kind.WHITESPACE, List.of());
            case "tab" -> literal("\t");
            case "pipe", "bar" -> literal("|");
            default -> throw new IllegalArgumentException("unknown input separator " + name);
        };
    }

    /**
     * Finds a boundary after a raw field or a complete structured token.
     *
     * @param line original physical line
     * @param from first possible delimiter position
     * @param framed whether only padding can appear before the delimiter
     *
     * @return matched boundary, or null if it is missing
     */
    @PackageAccess(reason = "Structured values prevent separators within JSON from dividing columns.")
    @Nullable Match find(final String line, final int from, final boolean framed) {
        if (!framed && kind == Kind.LITERAL && markers.size() == 1) {
            final String marker = markers.get(0);
            final int offset = line.indexOf(marker, from);
            return offset < 0 ? null : new Match(offset, offset + marker.length());
        }
        for (int offset = from; offset < line.length(); offset++) {
            final int end = match(line, offset);
            if (end > offset) {
                return new Match(offset, end);
            }
            if (framed && !horizontal(line.charAt(offset))) {
                return null;
            }
        }
        return null;
    }

    /**
     * Matches a complete separator at one source offset.
     *
     * @param line original physical line
     * @param offset candidate delimiter position
     *
     * @return exclusive delimiter end or the original offset on mismatch
     */
    private int match(final String line, final int offset) {
        return switch (kind) {
            case LITERAL -> matchMarkers(line, offset);
            case SPACE, WHITESPACE -> {
                int end = offset;
                while (end < line.length() && acceptsSpace(line.charAt(end))) {
                    end++;
                }
                yield end;
            }
        };
    }

    /**
     * Matches literal marker tokens with optional padding between tokens.
     *
     * @param line original physical line
     * @param offset first candidate position
     *
     * @return exclusive delimiter end or the original offset on mismatch
     */
    private int matchMarkers(final String line, final int offset) {
        int end = offset;
        for (final String marker : markers) {
            if (end != offset) {
                end = skipHorizontal(line, end);
            }
            if (!line.startsWith(marker, end)) {
                return offset;
            }
            end += marker.length();
        }
        return end;
    }

    /**
     * Identifies padding of the selected whitespace kind.
     *
     * @param character input character
     *
     * @return whether the character contributes to this separator
     */
    private boolean acceptsSpace(final char character) {
        return kind == Kind.SPACE ? character == ' ' : horizontal(character);
    }

    /**
     * Advances over horizontal whitespace only.
     *
     * @param line original physical line
     * @param offset first candidate character
     *
     * @return offset after the padding
     */
    @PackageAccess(reason = "The typed scanner skips padding before structured or temporal values.")
    static int skipHorizontal(final String line, final int offset) {
        int next = offset;
        while (next < line.length() && horizontal(line.charAt(next))) {
            next++;
        }
        return next;
    }

    /**
     * Removes whitespace that pads a field within one physical line.
     *
     * @param text original field text
     *
     * @return trimmed field text
     */
    @PackageAccess(reason = "Trimming and whitespace delimiters use the same character rules.")
    static String stripHorizontal(final String text) {
        final int start = skipHorizontal(text, 0);
        int end = text.length();
        while (end > start && horizontal(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    /**
     * Recognizes whitespace that can appear within one physical record line.
     *
     * @param character input character
     *
     * @return whether the character is whitespace other than a line separator
     */
    private static boolean horizontal(final char character) {
        return switch (character) {
            case '\r', '\n', '\u0085', '\u2028', '\u2029' -> false;
            default -> Character.isWhitespace(character) || Character.isSpaceChar(character);
        };
    }

    /**
     * Matching rules for a boundary.
     */
    @PackageAccess(reason = "The inline parser declares literal punctuation boundaries.")
    enum Kind {
        /**
         * Exact expected marker tokens.
         */
        LITERAL,

        /**
         * One or more ASCII spaces.
         */
        SPACE,

        /**
         * One or more horizontal whitespace characters.
         */
        WHITESPACE,
    }

    /**
     * Matched source positions.
     *
     * @param start boundary start
     * @param end exclusive boundary end
     */
    @PackageAccess(reason = "Token extraction preserves the text before a matched delimiter.")
    record Match(int start, int end) {
    }
}
