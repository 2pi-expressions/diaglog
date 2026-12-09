// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable additions, replacements, and removals introduced by one request or nested scope.
 *
 * <p>Ordinary records normally refer to the scope that owns a change instead of repeating the complete context. A
 * context-bearing logger may attach an entry-local addition to one ordinary record without mutating its scope. A
 * reader can reconstruct effective context by following outer-scope coordinates, applying each owning change, and
 * then applying any entry-local change.</p>
 */
public final class DiagContextChange {
    /**
     * Shared change that modifies nothing.
     */
    private static final DiagContextChange EMPTY = new DiagContextChange(Map.of(), Set.of());

    /**
     * Values added or replaced by the block.
     */
    private final Map<String, DiagValue> additions;

    /**
     * Keys removed by the block.
     */
    private final Set<String> removals;

    /**
     * Captures validated disjoint changes.
     *
     * @param additions values added or replaced
     * @param removals keys removed
     */
    private DiagContextChange(final Map<String, ?> additions, final Set<String> removals) {
        final DiagContext validated = DiagContext.copyOf(additions);
        final LinkedHashSet<String> removed = new LinkedHashSet<>();
        for (final String removal : removals) {
            final String key = DiagContext.requireText(removal, "removal");
            if (validated.values().containsKey(key)) {
                throw new IllegalArgumentException(
                    "context key cannot be added and removed by the same change: " + key
                );
            }
            removed.add(key);
        }
        this.additions = validated.values();
        this.removals = Collections.unmodifiableSet(removed);
    }

    /**
     * Returns a reusable change that leaves effective context unchanged.
     *
     * @return shared change that modifies nothing
     */
    public static DiagContextChange empty() {
        return EMPTY;
    }

    /**
     * Creates a change containing additions and replacements only.
     *
     * @param additions values introduced by a block
     *
     * @return immutable context change
     */
    public static DiagContextChange adding(final DiagContext additions) {
        Objects.requireNonNull(additions, "additions");
        return additions.values().isEmpty() ? EMPTY : new DiagContextChange(additions.values(), Set.of());
    }

    /**
     * Creates a change from additions/replacements and removals.
     *
     * @param additions values introduced by a block
     * @param removals keys hidden in the block
     *
     * @return immutable context change
     */
    public static DiagContextChange of(final DiagContext additions, final Set<String> removals) {
        Objects.requireNonNull(additions, "additions");
        Objects.requireNonNull(removals, "removals");
        if (additions.values().isEmpty() && removals.isEmpty()) {
            return EMPTY;
        }
        return new DiagContextChange(additions.values(), removals);
    }

    /**
     * Exposes the values that this block adds or uses to shadow outer values.
     *
     * @return immutable insertion-ordered additions and replacements
     */
    @SuppressFBWarnings(
        value = "EI_EXPOSE_REP",
        justification = "The retained map is an unmodifiable immutable value owned by this object."
    )
    public Map<String, DiagValue> additions() {
        return additions;
    }

    /**
     * Exposes the keys that this block hides until its outer state is restored.
     *
     * @return immutable insertion-ordered removed keys
     */
    public Set<String> removals() {
        return removals;
    }

    /**
     * Tests whether applying this change would preserve every effective context entry.
     *
     * @return whether this change modifies no context key
     */
    public boolean isEmpty() {
        return additions.isEmpty() && removals.isEmpty();
    }

    /**
     * Applies the change to a complete outer context.
     *
     * @param outer complete outer context
     *
     * @return complete effective inner context
     */
    public DiagContext applyTo(final DiagContext outer) {
        if (isEmpty()) return outer;
        if (outer.values().isEmpty() && additions.isEmpty()) return outer;
        final LinkedHashMap<String, DiagValue> effective = new LinkedHashMap<>(outer.values());
        removals.forEach(effective::remove);
        effective.putAll(additions);
        return DiagContext.copyOf(effective);
    }
}
