// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.inspection.LayoutColumn.Field;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.IOException;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Recognizes literal delimiters and complete JSON tokens in declared text.
 */
@PackageAccess(reason = "Typed layouts share the quoted-token boundaries of compact DiagLog.")
final class LayoutTokens {
    /**
     * Recognizes the space inside a common Java provider date-time.
     */
    private static final Pattern JAVA_DATE = Pattern.compile("[+-]?\\d{4,10}-\\d{2}-\\d{2} (?=\\d{2}:)");

    /**
     * Keeps token extraction stateless.
     */
    private LayoutTokens() {
    }

    /**
     * Splits a physical event line with quote-aware boundaries for typed columns.
     *
     * @param line original physical line
     * @param layout typed fields and separators for this physical line
     * @param trim whether to trim unquoted padding
     * @param values destination shared by the physical lines of an event
     *
     * @throws IOException when a column or separator is missing or malformed
     */
    @PackageAccess(reason = "A validated layout selects typed columns and literal separators.")
    static void read(
        final String line, final LayoutLine layout, final boolean trim, final Map<Field, String> values
    ) throws IOException {
        final LayoutSeparator.Match terminal = new LayoutSeparator.Match(line.length(), line.length());
        int offset = 0;
        for (int index = 0; index < layout.columns().size(); index++) {
            final LayoutColumn column = layout.columns().get(index);
            final LayoutSeparator.Match boundary = (
                index == layout.separators().size()
                ? terminal
                : boundary(line, offset, layout.separators().get(index), column)
            );
            final String raw = line.substring(offset, boundary.start());
            final String token = trim ? LayoutSeparator.stripHorizontal(raw) : raw;
            values.put(
                column.field(),
                column.type() == LayoutColumn.Type.QUOTED ? DiagEventCodec.readTextJson(token, String.class) : token
            );
            offset = boundary.end();
        }
    }

    /**
     * Identifies a field boundary, skipping structured values and spaces inside Java timestamps.
     *
     * @param line original event line
     * @param offset start of this column
     * @param separator selected delimiter
     * @param column expected field representation
     *
     * @return matched delimiter span
     *
     * @throws IOException when the original line does not contain the expected boundary
     */
    private static LayoutSeparator.Match boundary(
        final String line, final int offset, final LayoutSeparator separator, final LayoutColumn column
    ) throws IOException {
        final int start = LayoutSeparator.skipHorizontal(line, offset);
        final int framed = structuredEnd(line, start, column.type());
        final int raw = separator.kind() == LayoutSeparator.Kind.LITERAL ? offset : start;
        final int search = column.type() == LayoutColumn.Type.JAVA ? afterJavaDate(line, start, raw) : raw;
        final LayoutSeparator.@Nullable Match match = (
            framed == start ? separator.find(line, search, /* framed= */ false)
            : separator.find(line, framed, /* framed= */ true)
        );
        if (match == null) {
            throw new IOException("expected separator after layout column " + column.field());
        }
        return match;
    }

    /**
     * Starts a raw boundary search beyond an embedded date separator when present.
     *
     * @param line original event line
     * @param start column start after padding
     * @param raw unframed boundary search start
     *
     * @return first offset at which a delimiter may begin
     */
    private static int afterJavaDate(final String line, final int start, final int raw) {
        final Matcher date = JAVA_DATE.matcher(line).region(start, line.length());
        return date.lookingAt() ? date.end() : raw;
    }

    /**
     * Locates the end of a JSON string or object when it frames this column.
     *
     * @param line original event
     * @param start start of column after padding
     * @param type declared value representation
     *
     * @return end of structured value or the original start for a raw delimiter search
     *
     * @throws IOException when a structured value is incomplete
     */
    private static int structuredEnd(
        final String line, final int start, final LayoutColumn.Type type
    ) throws IOException {
        return switch (type) {
            case QUOTED -> TextColumns.stringEnd(line, start);
            case JSON, DELTA -> (
                start < line.length() && line.charAt(start) == '{' ? TextColumns.objectEnd(line, start) : start
            );
            default -> start;
        };
    }
}
