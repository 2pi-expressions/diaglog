// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.viewer;

import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagInspectionException;
import com.twopiexpressions.diaglog.inspection.DiagSelection;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.nio.file.Path;
import java.time.format.DateTimeParseException;
import java.util.List;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/**
 * Displays ordered diagnostic events, their scopes, and the shared inspection tools.
 */
@PackageAccess(reason = "The launcher owns the JavaFX window lifecycle.")
final class ViewerWindow {
    /**
     * Original events in restored occurrence order.
     */
    private final List<DiagEvent> events;

    /**
     * Original recording paths protected during block export.
     */
    private final List<Path> files;

    /**
     * Current result used by profiles and export.
     */
    private DiagSelection selection;

    /**
     * Details use context replay over the original input.
     */
    private final ViewerEventDetails details;

    /**
     * Source of the current table rows.
     */
    private final ObservableList<DiagEvent> queryRows;

    /**
     * Display filter over the active query only.
     */
    private final FilteredList<DiagEvent> visibleRows;

    /**
     * The dialog and controls retain the operator's criteria between queries.
     */
    private final ViewerQueryPanel queryPanel = new ViewerQueryPanel();

    /**
     * Whether the detail pane and exports include inherited context.
     */
    private final CheckBox fullContext = new CheckBox("Effective context");

    /**
     * Tree for the current query result.
     */
    private final TreeView<String> tree;

    /**
     * Optional display-only regular expression.
     */
    private final TextField filter = new TextField();

    /**
     * Visible query, filter, and export status.
     */
    private final Label status = new Label();

    /**
     * Top-level desktop window.
     */
    private final Stage frame = new Stage();

    /**
     * The query result table in occurrence order.
     */
    private final TableView<DiagEvent> table;

    /**
     * Creates an inspection window on the JavaFX thread.
     *
     * @param events ordered events
     * @param files original recording paths
     */
    @PackageAccess(reason = "The desktop launcher opens a window for its normalized input.")
    ViewerWindow(final List<DiagEvent> events, final List<Path> files) {
        this.events = List.copyOf(events);
        this.files = List.copyOf(files);
        selection = new DiagSelection(this.events);
        tree = new TreeView<>(ViewerScopeTree.build(this.events));
        details = new ViewerEventDetails(this.events);
        queryRows = FXCollections.observableArrayList(this.events);
        visibleRows = new FilteredList<>(queryRows);
        table = EventTable.create(visibleRows);
        configure();
    }

    /**
     * Displays the prepared window.
     */
    @PackageAccess(reason = "The launcher displays the prepared window on the JavaFX thread.")
    void show() {
        frame.show();
    }

    /**
     * Assembles and binds desktop controls.
     */
    private void configure() {
        frame.setTitle("DiagLog inspection");
        frame.setMinWidth(960);
        frame.setMinHeight(640);
        fullContext.setSelected(true);
        refreshFilter();

        final Label caption = new Label("Quick filter (regular expression)");
        caption.setLabelFor(filter);
        HBox.setHgrow(filter, Priority.ALWAYS);
        final HBox search = new HBox(8, caption, filter, status);

        final Button query = new Button("Query…");
        final Button export = new Button("Export…");
        final Button profile = new Button("Scope profile…");
        export.setOnAction(event -> ViewerExport.show(
            frame, events, files, selection, fullContext.isSelected(), status
        ));
        profile.setOnAction(event -> ViewerScopeProfile.show(frame, selection.events()));
        final HBox actions = new HBox(8, query, export, profile, fullContext);
        final VBox controls = new VBox(8, actions, search);
        controls.setPadding(new Insets(10));

        filter.textProperty().addListener((source, previous, current) -> refreshFilter());
        table.getSelectionModel().selectedItemProperty().addListener(
            (source, previous, current) -> details.render(current, fullContext.isSelected())
        );
        fullContext.setOnAction(event -> details.render(
            table.getSelectionModel().getSelectedItem(), fullContext.isSelected()
        ));

        final SplitPane upper = new SplitPane(tree, table);
        upper.setDividerPositions(0.22);
        final SplitPane main = new SplitPane(upper, details.component());
        main.setOrientation(Orientation.VERTICAL);
        main.setDividerPositions(0.68);
        final BorderPane content = new BorderPane(main);
        content.setTop(controls);
        frame.setScene(new Scene(content, 1180, 720));
        final Dialog<ButtonType> editor = queryDialog();
        query.setOnAction(event -> applyQuery(editor));
    }

    /**
     * Creates the reusable query editor dialog.
     *
     * @return dialog with query controls and confirmation buttons
     */
    private Dialog<ButtonType> queryDialog() {
        final Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(frame);
        dialog.setTitle("Query events or blocks");
        dialog.setResizable(true);
        dialog.getDialogPane().setContent(queryPanel.component());
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        return dialog;
    }

    /**
     * Applies the query to the table, tree, profile, and export selection together.
     *
     * @param editor reusable query criteria dialog
     */
    private void applyQuery(final Dialog<ButtonType> editor) {
        if (editor.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }
        try {
            final DiagSelection selected = queryPanel.select(events);
            table.getSelectionModel().clearSelection();
            selection = selected;
            queryRows.setAll(selected.events());
            tree.setRoot(ViewerScopeTree.build(selected.events()));
            refreshFilter();
        } catch (final IllegalArgumentException | DateTimeParseException | DiagInspectionException failure) {
            final Alert alert = new Alert(Alert.AlertType.ERROR, failure.getMessage());
            alert.initOwner(frame);
            alert.setTitle("Query error");
            alert.setHeaderText(null);
            alert.showAndWait();
        }
    }

    /**
     * Updates the table-only filter and status.
     */
    private void refreshFilter() {
        ViewerQuickFilter.update(visibleRows, filter.getText(), status);
    }
}
