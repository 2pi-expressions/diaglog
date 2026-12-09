// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.DiagValue;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Reconstructs effective diagnostic context from structural context deltas.
 */
@SuppressWarnings("PMD.UseConcurrentHashMap") // One replay cursor is intentionally single-thread confined.
public final class DiagContextReplay {
    /**
     * Effective context owned by each runtime-qualified scope opening.
     */
    private final Map<Coordinate, Map<String, DiagValue>> contexts = new HashMap<>();

    /**
     * Creates an empty replay cursor.
     */
    public DiagContextReplay() {
        // State is populated only by apply in restored event order.
    }

    /**
     * Applies one ordered event and returns its complete effective context.
     *
     * @param event next event in restored order
     *
     * @return immutable effective context in inherited and then added key order
     */
    public Map<String, DiagValue> apply(final DiagEvent event) {
        Objects.requireNonNull(event, "event");
        if (event.getBasis() == DiagEventBasis.LAYOUT_TEXT) {
            return event.getContextAdditions();
        }
        if (!event.getBasis().hasScopeData()) {
            return Map.of();
        }
        final Map<String, DiagValue> base = context(event.getRuntimeId(), requiredOpening(event));
        final LinkedHashMap<String, DiagValue> effective = new LinkedHashMap<>(base);
        event.getContextRemovals().forEach(effective::remove);
        effective.putAll(event.getContextAdditions());
        final Map<String, DiagValue> result = Collections.unmodifiableMap(effective);
        final long opening = (
            event.getKind() == DiagRecordKind.CONTEXT_CHANGED
            ? event.getScopeSequence() : opened(event)
        );
        if (opening != 0) {
            contexts.put(new Coordinate(event.getRuntimeId(), opening), result);
        }
        return result;
    }

    /**
     * Selects the opening an event needs to have encountered before it can be interpreted.
     *
     * @param event event to classify
     *
     * @return required scope coordinate, or zero
     */
    @PackageAccess(reason = "Metadata-only validation uses the same opening as full context replay.")
    static long requiredOpening(final DiagEvent event) {
        return (
            event.getKind() == DiagRecordKind.SCOPE_OPENED
            ? event.getOuterScopeSequence()
            : event.getScopeSequence()
        );
    }

    /**
     * Identifies the context established by a structural opening.
     *
     * @param event event to classify
     *
     * @return opened coordinate, or zero for an event that opens no context
     */
    @PackageAccess(reason = "Metadata-only validation and full context replay recognize the same openings.")
    static long opened(final DiagEvent event) {
        return event.getKind() == DiagRecordKind.SCOPE_OPENED ? event.getScopeSequence() : 0;
    }

    /**
     * Finds a previously opened structural context.
     *
     * @param runtimeId runtime identity
     * @param sequence structural sequence, or zero
     *
     * @return immutable outer context
     */
    private Map<String, DiagValue> context(final String runtimeId, final long sequence) {
        if (sequence == 0) {
            return Map.of();
        }
        final Map<String, DiagValue> context = contexts.get(new Coordinate(runtimeId, sequence));
        if (context == null) {
            throw new DiagInspectionException(
                "event refers to unopened runtime/scope " + runtimeId + '/' + sequence
            );
        }
        return context;
    }

    /**
     * Runtime-qualified structural coordinate.
     *
     * @param runtimeId runtime identity
     * @param sequence scope opening sequence
     */
    private record Coordinate(String runtimeId, long sequence) {
    }
}
