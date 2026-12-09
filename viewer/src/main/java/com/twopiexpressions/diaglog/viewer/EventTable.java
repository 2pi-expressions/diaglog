// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.viewer;

import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.ObservableList;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;

/**
 * Presents chronological diagnostic events with the same field projections for display and search.
 */
@PackageAccess(reason = "Only the viewer window and quick filter share the table column definitions.")
final class EventTable {
    /**
     * Stable visible columns and their values for each row.
     */
    private static final List<EventColumn> COLUMNS = List.of(
        new EventColumn("Time", DiagEvent::getTimestamp, 178),
        new EventColumn("Runtime", DiagEvent::getRuntimeId, 104),
        new EventColumn("Sequence", DiagEvent::getSequence, 70),
        new EventColumn("Level", DiagEvent::getLevel, 64),
        new EventColumn("Thread", DiagEvent::getThreadName, 80),
        new EventColumn("Category", DiagEvent::getCategory, 124),
        new EventColumn("Kind", DiagEvent::getKind, 110),
        new EventColumn("Message", DiagEvent::getMessage, 250)
    );

    /**
     * Prevents construction of this table helper.
     */
    private EventTable() {
    }

    /**
     * Builds a read-only table bound to the viewer's current filtered rows.
     *
     * @param events chronological rows in the view
     *
     * @return configured events table
     */
    @PackageAccess(reason = "The viewer supplies its observable filtered rows.")
    static TableView<DiagEvent> create(final ObservableList<DiagEvent> events) {
        final TableView<DiagEvent> table = new TableView<>(events);
        table.setPlaceholder(new javafx.scene.control.Label("No matching events"));
        table.getColumns().setAll(COLUMNS.stream().map(EventTable::column).toList());
        return table;
    }

    /**
     * Tests whether a displayed field contains a match for the quick-filter expression.
     *
     * @param event event row
     * @param pattern expression to find within any field
     *
     * @return whether a visible field matches
     */
    @PackageAccess(reason = "The quick filter searches exactly the fields rendered by the event table.")
    static boolean matches(final DiagEvent event, final Pattern pattern) {
        return COLUMNS.stream().anyMatch(column -> pattern.matcher(column.text(event)).find());
    }

    /**
     * Configures a column that cannot reorder the query results.
     *
     * @param column visible field and preferred width
     *
     * @return JavaFX event column
     */
    private static TableColumn<DiagEvent, String> column(final EventColumn column) {
        final TableColumn<DiagEvent, String> result = new TableColumn<>(column.name());
        result.setCellValueFactory(cell -> new ReadOnlyStringWrapper(column.text(cell.getValue())));
        result.setPrefWidth(column.width());
        result.setSortable(false);
        return result;
    }

    /**
     * One visible column and its event value.
     *
     * @param name heading
     * @param value field projection
     * @param width preferred width in pixels
     */
    private record EventColumn(String name, Function<DiagEvent, Object> value, int width) {
        /**
         * Returns the visible value for an event.
         *
         * @param event event row
         *
         * @return text shown in the column
         */
        private String text(final DiagEvent event) {
            return Objects.toString(value.apply(event), "");
        }
    }
}
