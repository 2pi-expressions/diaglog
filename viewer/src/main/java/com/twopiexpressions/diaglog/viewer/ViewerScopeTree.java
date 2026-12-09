// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.viewer;

import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javafx.scene.control.TreeItem;

/**
 * Builds the structural view of the selected events.
 */
@PackageAccess(reason = "ViewerWindow rebuilds the scope tree after each query without exposing the tree assembler.")
final class ViewerScopeTree {
    /**
     * Utility class.
     */
    private ViewerScopeTree() {
        throw new AssertionError("no instances");
    }

    /**
     * Builds a request/scope structural index without reparsing source text.
     *
     * @param events ordered events
     *
     * @return tree root
     */
    @SuppressWarnings({
        "PMD.AvoidInstantiatingObjectsInLoops",
        "PMD.UseConcurrentHashMap",
    }) // Tree construction is JavaFX-thread confined and requires one node per represented event/block.
    @PackageAccess(reason = "The viewer rebuilds the tree from its current query result.")
    static TreeItem<String> build(final List<DiagEvent> events) {
        final TreeItem<String> root = new TreeItem<>("All events (" + events.size() + ')');
        final Map<String, TreeItem<String>> runtimes = new HashMap<>();
        final Map<String, TreeItem<String>> blocks = new HashMap<>();
        for (final DiagEvent event : events) {
            final TreeItem<String> runtime = runtimes.computeIfAbsent(
                event.getRuntimeId(),
                identity -> {
                    final String label = (
                        event.getBasis().hasScopeData()
                        ? "Runtime " + identity
                        : event.getBasis() + " " + event.getSource()
                    );
                    final TreeItem<String> node = new TreeItem<>(label);
                    root.getChildren().add(node);
                    return node;
                }
            );
            final long block = event.getScopeSequence() == 0 ? event.getRequestSequence() : event.getScopeSequence();
            if (block == 0) {
                runtime.getChildren().add(new TreeItem<>(label(event)));
                continue;
            }
            final String key = event.getRuntimeId() + '/' + block;
            final TreeItem<String> owner = blocks.computeIfAbsent(
                key,
                ignored -> {
                    final TreeItem<String> outerNode = blocks.getOrDefault(
                        event.getRuntimeId() + '/' + event.getOuterScopeSequence(), runtime
                    );
                    final String name = (
                        event.getKind() == DiagRecordKind.SCOPE_OPENED
                        ? event.getMessage() : "Block " + block
                    );
                    final TreeItem<String> node = new TreeItem<>(name);
                    outerNode.getChildren().add(node);
                    return node;
                }
            );
            owner.getChildren().add(new TreeItem<>(label(event)));
        }
        root.setExpanded(true);
        return root;
    }

    /**
     * Builds a compact structural-tree event label.
     *
     * @param event event to label
     *
     * @return compact label
     */
    private static String label(final DiagEvent event) {
        return event.getSequence() + " " + event.getKind() + " " + event.getMessage();
    }

}
