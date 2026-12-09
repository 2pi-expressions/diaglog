// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.inspection.LayoutColumn.Field;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Reusable typed description of a delimited text recording.
 */
public final class DiagInputLayout {
    /**
     * Key for individual column boundaries.
     */
    private static final String SEPARATORS = "separators";

    /**
     * Document keys recognized by the loader.
     */
    private static final Set<String> OPTIONS = Set.of("columns", "separator", SEPARATORS, "trim", "continuation");

    /**
     * Physical line layouts in the order required by one event.
     */
    private final List<LayoutLine> lines;

    /**
     * Types indexed by semantic field.
     */
    private final Map<Field, LayoutColumn.Type> types;

    /**
     * Whether to trim whitespace at the edges of unquoted values.
     */
    private final boolean trim;

    /**
     * Whether indented lines in the source continue the preceding event.
     */
    private final boolean indentedContinuations;

    /**
     * Resolves and validates a parsed layout document.
     *
     * @param document parsed JSON object
     */
    private DiagInputLayout(final Map<?, ?> document) {
        for (final Object key : document.keySet()) {
            if (!OPTIONS.contains(key)) {
                throw new IllegalArgumentException("unknown layout key " + key);
            }
        }
        final List<LayoutColumn> columns = (
            texts(document.get("columns"), "columns").stream()
            .map(LayoutColumn::parse).toList()
        );
        types = indexTypes(columns);
        lines = List.of(new LayoutLine(
            columns, readSeparators(document, columns.size() - 1).stream().map(LayoutSeparator::literal).toList()
        ));
        trim = readTrim(document);
        indentedContinuations = readContinuation(document);
    }

    /**
     * Applies the inline layout's defaults and validates fields across all required lines.
     *
     * @param lines physical line layouts
     */
    private DiagInputLayout(final List<LayoutLine> lines) {
        this.lines = lines;
        types = indexTypes(lines.stream().flatMap(line -> line.columns().stream()).toList());
        trim = true;
        indentedContinuations = false;
    }

    /**
     * Checks that the declared columns can describe one observation.
     *
     * @param columns declared order
     *
     * @return field types indexed by their meanings
     */
    private static Map<Field, LayoutColumn.Type> indexTypes(final List<LayoutColumn> columns) {
        final EnumMap<Field, LayoutColumn.Type> orderedTypes = new EnumMap<>(Field.class);
        for (final LayoutColumn column : columns) {
            if (orderedTypes.put(column.field(), column.type()) != null) {
                throw new IllegalArgumentException("duplicate layout column " + column.field());
            }
        }
        if (
            !orderedTypes.keySet().containsAll(Set.of(Field.LEVEL, Field.MESSAGE))
            || !(orderedTypes.containsKey(Field.DELIVERY) || orderedTypes.containsKey(Field.OCCURRENCE))
        ) {
            throw new IllegalArgumentException("layout needs level, message, and delivery or occurrence time");
        }
        return Map.copyOf(orderedTypes);
    }

    /**
     * Reads the layout's optional continuation policy.
     *
     * @param document parsed layout
     *
     * @return whether indented lines continue the preceding message
     */
    private static boolean readContinuation(final Map<?, ?> document) {
        final Object policy = document.containsKey("continuation") ? document.get("continuation") : "none";
        return switch (policy instanceof String choice ? choice : "") {
            case "none" -> false;
            case "indented" -> true;
            default -> throw new IllegalArgumentException("continuation must be none or indented");
        };
    }

    /**
     * Loads a UTF-8 JSON layout document.
     *
     * @param file reusable column layout
     *
     * @return validated layout
     *
     * @throws IOException when the layout cannot be read or is invalid
     */
    public static DiagInputLayout load(final Path file) throws IOException {
        try {
            return new DiagInputLayout(DiagEventCodec.readTextJson(Files.readString(file), Map.class));
        } catch (final IOException | IllegalArgumentException failure) {
            throw new IOException("invalid input layout " + file + ". " + failure.getMessage(), failure);
        }
    }

    /**
     * Resolves a quoted inline specification or an existing JSON layout file.
     *
     * @param argument typed layout, file name, or null to use a built-in input
     * @param separator default for inline field boundaries, or null for whitespace
     *
     * @return validated layout, or null for built-in input
     *
     * @throws IOException when a layout file cannot be loaded
     */
    public static @Nullable DiagInputLayout parseArgument(
        @Nullable final String argument, @Nullable final String separator
    ) throws IOException {
        if (argument == null) {
            if (separator != null) {
                throw new IllegalArgumentException("--input-separator requires an inline --input-layout");
            }
            return null;
        }
        final @Nullable Path file = InlineInputLayout.existingFile(argument);
        if (file != null) {
            if (separator != null) {
                throw new IllegalArgumentException("layout files declare their own separators");
            }
            return load(file);
        }
        return new DiagInputLayout(
            InlineInputLayout.parse(argument, LayoutSeparator.named(separator == null ? "whitespace" : separator))
        );
    }

    /**
     * Gets the declared representation of a semantic field.
     *
     * @param field semantic field
     *
     * @return representation or null for an omitted field
     */
    @PackageAccess(reason = "The reader uses each declared timestamp and context representation.")
    LayoutColumn.@Nullable Type type(final Field field) {
        return types.get(field);
    }

    /**
     * Recognizes an indented continuation according to the selected layout.
     *
     * @param line candidate physical line
     *
     * @return whether this line continues the preceding event
     */
    @PackageAccess(reason = "The reader attaches continuation lines to the original event.")
    boolean continues(final String line) {
        return indentedContinuations && !line.isEmpty() && Character.isWhitespace(line.charAt(0));
    }

    /**
     * Reads all physical lines of one event using its declared EOL boundaries.
     *
     * @param cursor physical source cursor
     * @param first first physical line
     *
     * @return fields mapped to their original values
     *
     * @throws IOException when a column is invalid
     */
    @PackageAccess(reason = "The normalizer interprets fields of a validated layout.")
    Map<Field, String> tokens(final DiagInputLines cursor, final String first) throws IOException {
        final EnumMap<Field, String> result = new EnumMap<>(Field.class);
        String line = first;
        for (int index = 0; index < lines.size(); index++) {
            if (index != 0) {
                final @Nullable String continued = cursor.readLine();
                if (continued == null) {
                    throw new IOException("expected a line after EOL in the input layout");
                }
                line = continued;
            }
            try {
                LayoutTokens.read(line, lines.get(index), trim, result);
            } catch (final IOException failure) {
                throw new IOException("input line " + cursor.number() + ". " + failure.getMessage(), failure);
            }
        }
        return result;
    }

    /**
     * Resolves one repeated separator or a literal separator at every column boundary.
     *
     * @param document parsed layout
     * @param count number of separators required
     *
     * @return validated literal separators
     */
    private static List<String> readSeparators(final Map<?, ?> document, final int count) {
        final List<String> result;
        if (document.containsKey("separator")) {
            if (!(document.get("separator") instanceof String repeated) || document.containsKey(SEPARATORS)) {
                throw new IllegalArgumentException("use separator text or a separators array");
            }
            result = Collections.nCopies(count, repeated);
        } else {
            result = texts(document.get(SEPARATORS), SEPARATORS);
        }
        if (
            result.size() != count
            || result.stream().anyMatch(
                value -> value.isEmpty() || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0
            )
        ) {
            throw new IllegalArgumentException("layout needs one nonempty single-line separator per column boundary");
        }
        return List.copyOf(result);
    }

    /**
     * Reads the layout's optional trimming policy.
     *
     * @param document parsed layout
     *
     * @return whether to trim unquoted values
     */
    private static boolean readTrim(final Map<?, ?> document) {
        if (!document.containsKey("trim")) {
            return true;
        }
        if (document.get("trim") instanceof Boolean enabled) {
            return enabled;
        }
        throw new IllegalArgumentException("trim must be a boolean");
    }

    /**
     * Reads a required array of strings.
     *
     * @param value parsed layout member
     * @param member member name for diagnostics
     *
     * @return textual entries in declared order
     */
    private static List<String> texts(@Nullable final Object value, final String member) {
        if (!(value instanceof List<?> entries)) {
            throw new IllegalArgumentException(member + " must be an array of strings");
        }
        final List<String> result = new ArrayList<>(entries.size());
        for (final Object entry : entries) {
            if (!(entry instanceof String text)) {
                throw new IllegalArgumentException(member + " must contain only strings");
            }
            result.add(text);
        }
        return result;
    }
}
