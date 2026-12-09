// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Immutable structured context captured with diagnostic records, and turned into text only for a logging library whose
 * context holds only text.
 *
 * <p>Values are captured when an entry is added. An entry added with {@link #ofLazy} or {@link #withLazy} is instead
 * computed when a destination first reads it.</p>
 */
public final class DiagContext {
    /**
     * Reused argument label for context keys.
     */
    private static final String KEY_ARGUMENT = "key";

    /**
     * Shared empty context because it contains no mutable state.
     */
    private static final DiagContext EMPTY = new DiagContext(Map.of());

    /**
     * Context values in deterministic insertion order.
     */
    private final Map<String, DiagValue> values;

    /**
     * Captures a validated, insertion-ordered snapshot.
     *
     * @param values already captured context values
     */
    private DiagContext(final Map<String, DiagValue> values) {
        final LinkedHashMap<String, DiagValue> copy = new LinkedHashMap<>();
        values.forEach(
            (key, value) -> copy.put(requireKey(key), Objects.requireNonNull(value, "value"))
        );
        this.values = Collections.unmodifiableMap(copy);
    }

    /**
     * Returns the shared empty context.
     *
     * @return empty diagnostic context
     */
    public static DiagContext empty() {
        return EMPTY;
    }

    /**
     * Creates a one-entry context.
     *
     * @param key entry key
     * @param value entry value, captured immediately and permitted to be null
     *
     * @return immutable context containing the entry
     */
    public static DiagContext of(final String key, final Object value) {
        return new DiagContext(Map.of(requireKey(key), DiagCallbackValues.capture(value)));
    }

    /**
     * Creates a one-entry context whose value is computed only when a destination first reads it.
     *
     * <p>The supplier runs at most once: when a delivered record carrying this context is written, or when a
     * destination copies the context into its logging library's own per-thread context. That may be later than this
     * call and on another thread, so the supplier should read only data that does not change. Its result, including
     * null, is captured as {@link #of(String, Object)} would capture it; a failing supplier leaves a marker in place
     * of the value.</p>
     *
     * @param key entry key
     * @param value supplier of the entry's value
     *
     * @return immutable context containing the deferred entry
     */
    public static DiagContext ofLazy(final String key, final Supplier<?> value) {
        return new DiagContext(Map.of(requireKey(key), new DeferredDiagValue(value)));
    }

    /**
     * Captures all entries of a context map, recursively snapshotting structured values.
     *
     * @param values entries to copy; values are captured immediately and may be null
     *
     * @return immutable context snapshot
     */
    public static DiagContext copyOf(final Map<String, ?> values) {
        Objects.requireNonNull(values, "values");
        if (values.isEmpty()) return EMPTY;
        final LinkedHashMap<String, DiagValue> captured = new LinkedHashMap<>();
        values.forEach((key, value) -> captured.put(requireKey(key), DiagCallbackValues.capture(value)));
        return new DiagContext(captured);
    }

    /**
     * Returns a new context containing this context followed by one replacement or addition.
     *
     * @param key entry key
     * @param value entry value, captured immediately and permitted to be null
     *
     * @return extended immutable context
     */
    public DiagContext with(final String key, final Object value) {
        final LinkedHashMap<String, DiagValue> extended = new LinkedHashMap<>(values);
        extended.put(requireKey(key), DiagCallbackValues.capture(value));
        return new DiagContext(extended);
    }

    /**
     * Returns a new context containing this context followed by one replacement or addition whose value is computed
     * only when a destination first reads it, as described for {@link #ofLazy(String, Supplier)}.
     *
     * @param key entry key
     * @param value supplier of the entry's value
     *
     * @return extended immutable context
     */
    public DiagContext withLazy(final String key, final Supplier<?> value) {
        final LinkedHashMap<String, DiagValue> extended = new LinkedHashMap<>(values);
        extended.put(requireKey(key), new DeferredDiagValue(value));
        return new DiagContext(extended);
    }

    /**
     * Returns a new context in which entries from {@code additions} replace entries with the same keys.
     *
     * @param additions values to add or replace
     *
     * @return merged immutable context
     */
    public DiagContext withAll(final DiagContext additions) {
        Objects.requireNonNull(additions, "additions");
        if (additions.values.isEmpty()) return this;
        final LinkedHashMap<String, DiagValue> merged = new LinkedHashMap<>(values);
        merged.putAll(additions.values);
        return new DiagContext(merged);
    }

    /**
     * Returns the immutable insertion-ordered map view.
     *
     * @return immutable context values
     */
    public Map<String, DiagValue> values() {
        return values;
    }

    /**
     * Validates identity keys before they can meet provider metadata or a text layout.
     *
     * @param key context key
     *
     * @return validated key
     */
    private static String requireKey(final String key) {
        final String required = requireText(key, KEY_ARGUMENT);
        if (required.startsWith("diaglog.") || !DiagLogText.escape(required).equals(required)) {
            throw new IllegalArgumentException("context key contains reserved or unsafe text");
        }
        return required;
    }

    /**
     * Validates a context key or another required diagnostic identifier before delayed delivery.
     *
     * @param value candidate text
     * @param subject argument description
     *
     * @return validated text
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    static String requireText(final String value, final String subject) {
        final String required = Objects.requireNonNull(value, subject);
        if (required.isBlank()) throw new IllegalArgumentException(subject + " must not be blank");
        return required;
    }
}
