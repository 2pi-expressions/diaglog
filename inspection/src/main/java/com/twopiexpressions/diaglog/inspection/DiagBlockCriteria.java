// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagLevelCriteria;
import com.twopiexpressions.diaglog.DiagRecordKind;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Selects outermost blocks from recorded severity and activation evidence, regardless of nesting depth.
 *
 * @param minimumLevel inclusive block severity threshold, or null to omit the severity criterion
 * @param activation recorded activation type to require, or null to omit the activation criterion
 * @param requireBoth whether each configured criterion must match when both are given
 */
@SuppressWarnings("PMD.UseConcurrentHashMap") // Each query index belongs to a single selection invocation.
public record DiagBlockCriteria(
    @Nullable DiagLevelCriteria minimumLevel,
    @Nullable Activation activation,
    boolean requireBoth
) {
    /**
     * Which recorded activation transitions qualify a block.
     */
    public enum Activation {
        /**
         * Automatic threshold or retention-policy activation.
         */
        AUTOMATIC,

        /**
         * Activation requested by application code.
         */
        EXPLICIT,

        /**
         * Either recorded activation type.
         */
        ANY;

        /**
         * Checks the transition using its kind, independent of its message.
         *
         * @param kind recorded event kind
         *
         * @return whether the kind establishes a requested activation
         */
        private boolean matches(final DiagRecordKind kind) {
            return switch (kind) {
                case AUTOMATIC_ACTIVATION -> this != EXPLICIT;
                case EXPLICIT_ACTIVATION -> this != AUTOMATIC;
                default -> false;
            };
        }
    }

    /**
     * Requires at least one criterion and rejects a meaningless combination switch.
     */
    public DiagBlockCriteria {
        if (minimumLevel == null && activation == null) {
            throw new IllegalArgumentException("block selection requires a level or activation criterion");
        }
        if (requireBoth && (minimumLevel == null || activation == null)) {
            throw new IllegalArgumentException("matching both requires a block level and activation criterion");
        }
    }

    /**
     * Expands ordinary row matches to complete qualifying blocks, excluding events outside a recorded block.
     *
     * @param ordered original ordered events, including openings hidden by other filters
     * @param rowMatches exact event instances satisfying the ordinary row filters
     *
     * @return one chronological selection and its partitions
     */
    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops") // Each distinct opening needs its own block list.
    public DiagSelection select(final List<DiagEvent> ordered, final List<DiagEvent> rowMatches) {
        if (!ordered.isEmpty() && ordered.stream().noneMatch(event -> event.getBasis().hasScopeData())) {
            throw new DiagInspectionException("top-level block selection requires DiagLog scope data");
        }
        final Set<DiagEvent> matchingRows = Collections.newSetFromMap(new IdentityHashMap<>());
        matchingRows.addAll(rowMatches);
        final Map<Opening, List<DiagEvent>> blocks = new LinkedHashMap<>();
        final Map<Opening, Opening> outermost = new HashMap<>();
        final IdentityHashMap<DiagEvent, Opening> membership = new IdentityHashMap<>();
        for (final DiagEvent event : ordered) {
            final @Nullable Opening owner = findOwner(event, outermost);
            if (owner != null) {
                blocks.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(event);
                membership.put(event, owner);
            }
        }

        final Set<Opening> selected = new HashSet<>();
        final List<List<DiagEvent>> partitions = new ArrayList<>();
        blocks.forEach((owner, events) -> {
            if (events.stream().anyMatch(matchingRows::contains) && qualifies(events)) {
                selected.add(owner);
                partitions.add(events);
            }
        });
        return new DiagSelection(
            ordered.stream().filter(event -> selected.contains(membership.get(event))).toList(), partitions
        );
    }

    /**
     * Resolves native and compact recordings through the same recorded opening topology.
     *
     * @param event next event in restored order
     * @param outermost outermost opening for every opening observed so far
     *
     * @return owning top-level opening, or null for an unscoped event
     */
    private static @Nullable Opening findOwner(final DiagEvent event, final Map<Opening, Opening> outermost) {
        if (!event.getBasis().hasScopeData()) {
            return null;
        }
        final String runtime = event.getRuntimeId();
        final long containing = DiagContextReplay.requiredOpening(event);
        final long opened = DiagContextReplay.opened(event);
        final @Nullable Opening parent = containing == 0 ? null : outermost.get(new Opening(runtime, containing));
        if (containing != 0 && parent == null) {
            throw new DiagInspectionException(
                "event refers to unopened runtime/scope " + runtime + '/' + containing
            );
        }
        if (opened != 0) {
            final Opening opening = new Opening(runtime, opened);
            final Opening owner = parent == null ? opening : parent;
            outermost.put(opening, owner);
            return owner;
        }
        return parent;
    }

    /**
     * Combines thresholds at block level, allowing different records to establish each criterion.
     *
     * @param events available records for the block
     *
     * @return whether the block satisfies the configured severity or activation criteria
     */
    private boolean qualifies(final List<DiagEvent> events) {
        final @Nullable DiagLevelCriteria level = minimumLevel;
        final @Nullable Activation transition = activation;
        final boolean severity = level != null && events.stream().anyMatch(event -> level.includes(event.getLevel()));
        final boolean activated = (
            transition != null
            && events.stream().anyMatch(event -> transition.matches(event.getKind()))
        );
        return requireBoth ? severity && activated : severity || activated;
    }

    /**
     * Opening identity within its original runtime.
     *
     * @param runtime runtime identity
     * @param sequence opening sequence
     */
    private record Opening(String runtime, long sequence) {
    }
}
