// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import java.util.List;

/**
 * Immutable inspection result in original order, with optional top-level block partitions.
 *
 * @param events selected events in restored order across all runtimes and blocks
 * @param blocks complete selected blocks, in opening order, with each block's own events in restored order
 */
public record DiagSelection(List<DiagEvent> events, List<List<DiagEvent>> blocks) {
    /**
     * Snapshots both views of the selection.
     */
    public DiagSelection {
        events = List.copyOf(events);
        blocks = List.copyOf(blocks.stream().map(List::copyOf).toList());
    }

    /**
     * Creates a result for an ordinary event query or a reorder operation.
     *
     * @param events selected events in restored order
     */
    public DiagSelection(final List<DiagEvent> events) {
        this(events, List.of());
    }
}
