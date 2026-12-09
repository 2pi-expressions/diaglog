// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.DiagScope;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * Indexes scope ancestry and same-lifetime marker events before applying row filters.
 */
@PackageAccess(reason = "DiagQuery owns the index and exposes relative selection through its ordinary result API.")
@SuppressWarnings("PMD.UseConcurrentHashMap") // A batch query processes its restored recording on one thread.
final class DiagRelativeSelection {
    /**
     * Null for no scope constraint, otherwise the exact recorded opening message.
     */
    private final @Nullable String opening;

    /**
     * Exact message that precedes a selected event.
     */
    private final @Nullable String after;

    /**
     * Exact message that follows a selected event.
     */
    private final @Nullable String before;

    /**
     * Scope coordinates at or below an opening with the requested name.
     */
    private final Set<Lifetime> nestedLifetimes = new HashSet<>();

    /**
     * Chosen markers ordered by occurrence sequence within their own immediate scope.
     */
    private final Map<Lifetime, NavigableMap<Long, Marker>> markers = new HashMap<>();

    /**
     * Indexes available structural evidence using the restored per-runtime ordering.
     *
     * @param ordered events before severity, context or other row restrictions
     * @param scope exact scope name, or null for no ancestry restriction
     * @param after exact start message, or null for no lower bound
     * @param before exact end message, or null for no upper bound
     *
     * @throws IllegalArgumentException when both markers use the same message
     * @throws DiagInspectionException when a source lacks native scope evidence
     */
    @PackageAccess(reason = "DiagQuery prepares the required scope and marker evidence once before filtering.")
    DiagRelativeSelection(
        final List<DiagEvent> ordered,
        @Nullable final String scope,
        @Nullable final String after,
        @Nullable final String before
    ) {
        if (after != null && after.equals(before)) {
            throw new IllegalArgumentException("--after and --before must identify distinct messages");
        }
        opening = scope == null ? null : DiagScope.OPENING_MESSAGE_PREFIX + scope;
        this.after = after;
        this.before = before;
        ordered.forEach(this::index);
    }

    /**
     * Selects an event against indexed ancestry and the nearest requested boundary markers.
     *
     * @param event event being considered
     *
     * @return whether the event meets every relative constraint
     */
    @PackageAccess(reason = "DiagQuery combines this relation predicate with ordinary event filters.")
    boolean matches(final DiagEvent event) {
        final Lifetime lifetime = Lifetime.fromEvent(event, event.getScopeSequence());
        if (opening != null && !nestedLifetimes.contains(lifetime)) {
            return false;
        }
        if (after == null && before == null) {
            return true;
        }
        final NavigableMap<Long, Marker> scopeMarkers = markers.get(lifetime);
        if (scopeMarkers == null || scopeMarkers.containsKey(event.getSequence())) {
            return false;
        }
        return (
            (after == null || isMarker(scopeMarkers.lowerEntry(event.getSequence()), Marker.START))
            && (before == null || isMarker(scopeMarkers.higherEntry(event.getSequence()), Marker.END))
        );
    }

    /**
     * Checks whether one neighboring marker has the required kind.
     *
     * @param entry nearest earlier or later marker, if present
     * @param expected required marker kind
     *
     * @return whether the marker exists and has the required kind
     */
    private static boolean isMarker(final Map.@Nullable Entry<Long, Marker> entry, final Marker expected) {
        return entry != null && entry.getValue() == expected;
    }

    /**
     * Records the subset of structural and message records needed by the query.
     *
     * @param event next event in restored order
     */
    private void index(final DiagEvent event) {
        if (!event.getBasis().hasScopeData()) {
            throw new DiagInspectionException(
                "scope and sequence criteria require native DiagLog scope data: "
                + event.getSource() + ':' + event.getSourceLine()
            );
        }
        if (
            opening != null && event.getKind() == DiagRecordKind.SCOPE_OPENED
            && (opening.equals(event.getMessage()) || nestedLifetimes.contains(
                Lifetime.fromEvent(event, event.getOuterScopeSequence())
            ))
        ) {
            nestedLifetimes.add(Lifetime.fromEvent(event, event.getScopeSequence()));
        }
        final @Nullable Marker marker = marker(event);
        if (marker != null) {
            markers.computeIfAbsent(Lifetime.fromEvent(event, event.getScopeSequence()), ignored -> new TreeMap<>())
            .put(event.getSequence(), marker);
        }
    }

    /**
     * Classifies only exact ordinary messages as the selected marker kind.
     *
     * @param event candidate marker
     *
     * @return marker kind, or null for an unrelated event
     */
    private @Nullable Marker marker(final DiagEvent event) {
        if (event.getKind() != DiagRecordKind.MESSAGE) {
            return null;
        }
        if (event.getMessage().equals(after)) {
            return Marker.START;
        }
        return event.getMessage().equals(before) ? Marker.END : null;
    }

    /**
     * Side of a named interval.
     */
    private enum Marker {
        /**
         * Exact earlier marker.
         */
        START,

        /**
         * Exact later marker.
         */
        END,
    }

    /**
     * Runtime-qualified request and scope coordinates, including a request root with no inner scope.
     *
     * @param runtime runtime that owns the ordering domain
     * @param request request opening sequence
     * @param scope immediate scope opening sequence, or zero
     */
    private record Lifetime(String runtime, long request, long scope) {

        /**
         * Takes the runtime and request from the event, with either its immediate or outer scope coordinate.
         *
         * @param event event with runtime and request evidence
         * @param scope immediate or outer scope opening sequence
         *
         * @return lifetime key
         */
        private static Lifetime fromEvent(final DiagEvent event, final long scope) {
            return new Lifetime(event.getRuntimeId(), event.getRequestSequence(), scope);
        }
    }
}
