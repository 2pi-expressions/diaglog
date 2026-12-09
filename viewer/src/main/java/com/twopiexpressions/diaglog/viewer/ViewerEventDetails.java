// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.viewer;

import com.twopiexpressions.diaglog.DiagValue;
import com.twopiexpressions.diaglog.inspection.DiagContextReplay;
import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagRenderer;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javafx.scene.control.TextArea;
import javafx.scene.text.Font;
import org.jspecify.annotations.Nullable;

/**
 * Shows one selected event and its original inherited context.
 */
@PackageAccess(reason = "The desktop window owns the selected-event details.")
final class ViewerEventDetails {
    /**
     * Context reconstructed from the full recording before querying or filtering.
     */
    private final IdentityHashMap<DiagEvent, Map<String, DiagValue>> effectiveContexts;

    /**
     * Read-only event details.
     */
    private final TextArea detail = new TextArea();

    /**
     * Prepares the details and replays context in occurrence order.
     *
     * @param events all restored events in occurrence order
     */
    @PackageAccess(reason = "The window gives the details the original recording before filtering.")
    ViewerEventDetails(final List<DiagEvent> events) {
        effectiveContexts = replayContexts(events);
        detail.setEditable(false);
        detail.setWrapText(false);
        detail.setFont(Font.font("Monospaced", 12));
    }

    /**
     * Returns the view placed beside the event table.
     *
     * @return detail pane
     */
    @PackageAccess(reason = "ViewerWindow inserts the text pane into its split view without accessing context replay.")
    TextArea component() {
        return detail;
    }

    /**
     * Formats the selected event and the context it inherited in the original recording.
     *
     * @param event selected event, or null when selection is cleared
     * @param includeContext whether inherited context should be rendered
     */
    @PackageAccess(reason = "The window supplies the selected row and context display setting.")
    void render(final @Nullable DiagEvent event, final boolean includeContext) {
        if (event == null) {
            detail.clear();
            return;
        }
        final StringBuilder rendered = new StringBuilder(
            DiagRenderer.render(List.of(event), DiagRenderer.Format.MARKDOWN, /* fullContext= */ false)
        );
        final Map<String, DiagValue> context = (
            includeContext ? Objects.requireNonNull(effectiveContexts.get(event)) : Map.of()
        );
        if (!context.isEmpty()) {
            rendered.append("\nEffective context\n-----------------\n");
            context.forEach(
                (key, value) -> rendered.append(key).append(" = ").append(value.toLogString()).append('\n')
            );
        }
        detail.setText(rendered.toString());
        detail.positionCaret(0);
    }

    /**
     * Replays original effective context once for constant-time row inspection.
     *
     * @param events ordered events
     *
     * @return effective context keyed by original event identity
     */
    private static IdentityHashMap<DiagEvent, Map<String, DiagValue>> replayContexts(final List<DiagEvent> events) {
        final DiagContextReplay replay = new DiagContextReplay();
        final IdentityHashMap<DiagEvent, Map<String, DiagValue>> result = new IdentityHashMap<>();
        events.forEach(event -> result.put(event, replay.apply(event)));
        return result;
    }
}
