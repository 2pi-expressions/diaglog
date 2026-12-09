// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Typed diagnostic changes and optional provider fields carried in the structured column.
 *
 * @param set additions, including explicit null
 * @param remove removed keys
 * @param provider provider fields
 */
@PackageAccess(reason = "Compact and declared layouts share typed context decoding.")
record TextContext(Map<String, ?> set, List<String> remove, Map<String, ?> provider) {
    /**
     * Decodes a context object using the native decimal and scalar policy.
     *
     * @param value context column or absent marker
     *
     * @return typed changes
     *
     * @throws IOException when the object has invalid fields
     */
    @PackageAccess(reason = "A delta records context additions and removals separately.")
    static TextContext read(final String value) throws IOException {
        if (DiagTextLayout.ABSENT.equals(value)) {
            return new TextContext(Map.of(), List.of(), Map.of());
        }
        final Map<?, ?> fields = DiagEventCodec.readTextJson(value, Map.class);
        Map<String, ?> additions = Map.of();
        List<String> removals = List.of();
        Map<String, ?> provider = Map.of();
        for (final Map.Entry<?, ?> field : fields.entrySet()) {
            switch ((String) field.getKey()) {
                case "set" -> additions = additions(field.getValue());
                case "remove" -> removals = removals(field.getValue());
                case "provider" -> provider = additions(field.getValue());
                default -> throw new IOException("unknown compact context field");
            }
        }
        return new TextContext(additions, removals, provider);
    }

    /**
     * Reads a JSON object of record-local context values.
     *
     * @param value encoded context object or the absent marker
     *
     * @return record-local values
     *
     * @throws IOException when the column is not a JSON object
     */
    @PackageAccess(reason = "Declared layouts can import an object of record-local fields.")
    static TextContext snapshot(final String value) throws IOException {
        if (DiagTextLayout.ABSENT.equals(value)) {
            return new TextContext(Map.of(), List.of(), Map.of());
        }
        return new TextContext(additions(DiagEventCodec.readTextJson(value, Map.class)), List.of(), Map.of());
    }

    /**
     * Reads additions from a JSON object, whose keys are strings and whose values can include null.
     *
     * @param value parsed JSON member value
     *
     * @return insertion-ordered diagnostic values
     *
     * @throws IOException when the member is not an object
     */
    @SuppressWarnings("PMD.UseConcurrentHashMap") // The local map retains ordering and explicit JSON nulls.
    private static Map<String, @Nullable Object> additions(@Nullable final Object value) throws IOException {
        if (!(value instanceof Map<?, ?> entries)) {
            throw new IOException("expected a context additions object");
        }
        final Map<String, @Nullable Object> additions = new LinkedHashMap<>();
        for (final Map.Entry<?, ?> entry : entries.entrySet()) {
            additions.put((String) entry.getKey(), entry.getValue());
        }
        return additions;
    }

    /**
     * Reads removed keys from a JSON array of strings.
     *
     * @param value parsed JSON member value
     *
     * @return removed context keys
     *
     * @throws IOException when the member is not an array of strings
     */
    private static List<String> removals(@Nullable final Object value) throws IOException {
        if (!(value instanceof List<?> keys)) {
            throw new IOException("expected a context removals array");
        }
        final List<String> names = new ArrayList<>(keys.size());
        for (final Object key : keys) {
            if (!(key instanceof String name)) {
                throw new IOException("expected a removed context key");
            }
            names.add(name);
        }
        return names;
    }
}
