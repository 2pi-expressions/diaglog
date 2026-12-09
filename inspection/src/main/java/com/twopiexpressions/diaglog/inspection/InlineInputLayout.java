// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Reads a compact declaration of typed fields, punctuation and physical line boundaries.
 */
@PackageAccess(reason = "DiagInputLayout validates the fields shared by inline and JSON declarations.")
final class InlineInputLayout {
    /**
     * Recognizes a field with optional type, or literal punctuation. Whitespace separates declaration tokens.
     */
    private static final Pattern TOKEN = Pattern.compile(
        "\\G\\s*(?:([a-zA-Z][a-zA-Z0-9-]*(?::[a-zA-Z]+)?)|([|:;=,\\[\\](){}<>+./_-]+))",
        Pattern.UNICODE_CHARACTER_CLASS
    );

    /**
     * The full word EOL separates physical line declarations.
     */
    private static final Pattern END_OF_LINE = Pattern.compile("(?<![a-zA-Z0-9:-])EOL(?![a-zA-Z0-9:-])");

    /**
     * Keeps the parser stateless.
     */
    private InlineInputLayout() {
    }

    /**
     * Parses each line of an event independently.
     *
     * @param declaration typed input layout
     * @param separator default for neighboring fields
     *
     * @return layout lines in physical order
     */
    @PackageAccess(reason = "Inline arguments can describe records with one or more required lines.")
    static List<LayoutLine> parse(final String declaration, final LayoutSeparator separator) {
        return Arrays.stream(END_OF_LINE.split(declaration, -1)).map(line -> parseLine(line, separator)).toList();
    }

    /**
     * Recognizes an existing layout-file argument before attempting inline syntax.
     *
     * @param argument layout argument
     *
     * @return existing file or null for an inline declaration
     */
    @PackageAccess(reason = "The command keeps accepting existing JSON layout-file arguments.")
    static @Nullable Path existingFile(final String argument) {
        try {
            final Path candidate = Path.of(argument);
            return Files.isRegularFile(candidate) ? candidate : null;
        } catch (final InvalidPathException invalid) {
            return null;
        }
    }

    /**
     * Reads one line declaration with either implicit or literal boundaries between fields.
     *
     * @param declaration layout segment between EOL tokens
     * @param separator default boundary
     *
     * @return typed columns and bounds for one line
     */
    private static LayoutLine parseLine(final String declaration, final LayoutSeparator separator) {
        final List<LayoutColumn> fields = new ArrayList<>();
        final List<LayoutSeparator> boundaries = new ArrayList<>();
        final List<String> markers = new ArrayList<>();
        final Matcher tokens = TOKEN.matcher(LayoutSeparator.stripHorizontal(declaration.strip()));
        int end = 0;
        while (tokens.find()) {
            end = tokens.end();
            final String field = tokens.group(1);
            if (field == null) {
                markers.add(tokens.group(2));
            } else {
                addField(fields, boundaries, markers, separator, LayoutColumn.parse(field));
            }
        }
        if (end != tokens.regionEnd() || fields.isEmpty() || !markers.isEmpty()) {
            throw new IllegalArgumentException("expected fields separated by whitespace or literal punctuation");
        }
        return new LayoutLine(List.copyOf(fields), List.copyOf(boundaries));
    }

    /**
     * Commits one field and the default or literal boundary before it.
     *
     * @param fields previously parsed fields
     * @param boundaries previously parsed boundaries
     * @param markers literal tokens before this field
     * @param separator default boundary
     * @param next next typed field
     */
    private static void addField(
        final List<LayoutColumn> fields,
        final List<LayoutSeparator> boundaries,
        final List<String> markers,
        final LayoutSeparator separator,
        final LayoutColumn next
    ) {
        if (fields.isEmpty()) {
            if (!markers.isEmpty()) {
                throw new IllegalArgumentException("each layout line must start with a field");
            }
        } else {
            boundaries.add(
                markers.isEmpty() ? separator : new LayoutSeparator(LayoutSeparator.Kind.LITERAL, List.copyOf(markers))
            );
        }
        fields.add(next);
        markers.clear();
    }
}
