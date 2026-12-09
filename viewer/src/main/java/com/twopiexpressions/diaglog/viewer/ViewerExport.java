// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.viewer;

import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagExport;
import com.twopiexpressions.diaglog.inspection.DiagInspectionException;
import com.twopiexpressions.diaglog.inspection.DiagRenderer;
import com.twopiexpressions.diaglog.inspection.DiagSelection;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;

/**
 * Exports a desktop query using the same file operations as the command line.
 */
@PackageAccess(reason = "The viewer window owns export lifecycle.")
final class ViewerExport {
    /**
     * Utility class.
     */
    private ViewerExport() {
        throw new AssertionError("no instances");
    }

    /**
     * Exports the current query result in any CLI format and naming mode.
     *
     * @param frame parent window
     * @param events original ordered events
     * @param files original input paths
     * @param selection selected events and partitions
     * @param fullContext whether to include effective context
     * @param status output status indicator
     */
    @PackageAccess(reason = "The viewer window opens the shared-result export dialog.")
    static void show(
        final Window frame,
        final List<DiagEvent> events,
        final List<Path> files,
        final DiagSelection selection,
        final boolean fullContext,
        final Label status
    ) {
        final ComboBox<DiagRenderer.Format> format = new ComboBox<>(
            FXCollections.observableArrayList(DiagRenderer.Format.values())
        );
        final List<ExportMode> modes = (
            selection.blocks().isEmpty() ? List.of(ExportMode.SINGLE_FILE) : List.of(ExportMode.values())
        );
        final ComboBox<ExportMode> mode = new ComboBox<>(FXCollections.observableArrayList(modes));
        format.getSelectionModel().selectFirst();
        mode.getSelectionModel().selectFirst();
        final TextField path = new TextField();
        path.setPrefColumnCount(36);
        final GridPane options = new GridPane();
        options.setHgap(12);
        options.setVgap(8);
        options.setPadding(new Insets(12));
        final Label formatLabel = new Label("Format");
        final Label modeLabel = new Label("Destination type");
        final Label pathLabel = new Label("File, directory, or {index} pattern");
        formatLabel.setLabelFor(format);
        modeLabel.setLabelFor(mode);
        pathLabel.setLabelFor(path);
        options.addRow(0, formatLabel, format);
        options.addRow(1, modeLabel, mode);
        final Button browse = new Button("Browse…");
        browse.disableProperty().bind(mode.valueProperty().isEqualTo(ExportMode.FILENAME_PATTERN));
        browse.setOnAction(event -> browse(frame, mode.getValue(), path));
        options.addRow(2, pathLabel, path, browse);
        final Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(frame);
        dialog.setTitle("Export query results");
        dialog.setResizable(true);
        dialog.getDialogPane().setContent(options);
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        if (dialog.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }
        try {
            final Path destination = Path.of(path.getText());
            final DiagRenderer.Format selectedFormat = format.getValue();
            final ExportMode selectedMode = mode.getValue();
            if (selectedMode == ExportMode.SINGLE_FILE) {
                if (confirmDestination(frame, destination, files)) {
                    DiagExport.write(destination, events, selection, selectedFormat, fullContext);
                    status.setText("Wrote " + destination.getFileName());
                }
            } else {
                final Path pattern = selectedMode.pattern(destination, selectedFormat);
                final int count = DiagExport.writeBlocks(
                    pattern, files, selection, selectedFormat, fullContext
                ).size();
                status.setText("Wrote " + count + " block files");
            }
        } catch (final IOException | IllegalArgumentException | DiagInspectionException failure) {
            final Alert alert = new Alert(Alert.AlertType.ERROR, failure.getMessage());
            alert.initOwner(frame);
            alert.setTitle("Export error");
            alert.setHeaderText(null);
            alert.showAndWait();
        }
    }

    /**
     * Chooses a path for the active destination type.
     *
     * @param frame parent window
     * @param mode active naming mode
     * @param path destination field
     */
    private static void browse(final Window frame, final ExportMode mode, final TextField path) {
        final File selected;
        if (mode == ExportMode.OUTPUT_DIRECTORY) {
            selected = new DirectoryChooser().showDialog(frame);
        } else {
            selected = new FileChooser().showSaveDialog(frame);
        }
        if (selected != null) {
            path.setText(selected.getPath());
        }
    }

    /**
     * Protects loaded recordings and asks before replacing another existing file.
     *
     * @param frame parent window
     * @param destination combined output path
     * @param files original input paths
     *
     * @return whether the export may write the destination
     *
     * @throws IOException if the destination would replace a recording or a directory
     */
    private static boolean confirmDestination(final Window frame, final Path destination, final List<Path> files)
    throws IOException {
        if (!Files.exists(destination)) {
            return true;
        }
        for (final Path input : files) {
            if (Files.isSameFile(input, destination)) {
                throw new IOException("The export destination is an open recording: " + destination);
            }
        }
        if (Files.isDirectory(destination)) {
            throw new IOException("Choose a filename inside the directory: " + destination);
        }
        final Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION, "Replace " + destination + "?");
        confirmation.initOwner(frame);
        confirmation.setTitle("Replace file");
        confirmation.setHeaderText(null);
        return confirmation.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    /**
     * Available file naming modes for inspection export.
     */
    private enum ExportMode {
        /**
         * One combined file in restored order.
         */
        SINGLE_FILE("Single file"),

        /**
         * Number before the base filename extension.
         */
        NUMBERED_FILES("Numbered files"),

        /**
         * Default filenames in a chosen directory.
         */
        OUTPUT_DIRECTORY("Output directory"),

        /**
         * Custom filename with an index placeholder.
         */
        FILENAME_PATTERN("Filename pattern");

        /**
         * Caption shown in the destination menu.
         */
        private final String caption;

        /**
         * Associates a destination mode with its caption.
         *
         * @param caption visible destination mode
         */
        ExportMode(final String caption) {
            this.caption = caption;
        }

        /**
         * Returns the text shown in the destination menu.
         *
         * @return destination caption
         */
        @Override
        public String toString() {
            return caption;
        }

        /**
         * Resolves the named per-block destination using the currently selected format.
         *
         * @param destination entered path
         * @param format output format
         *
         * @return split filename pattern
         */
        private Path pattern(final Path destination, final DiagRenderer.Format format) {
            return switch (this) {
                case NUMBERED_FILES -> DiagExport.splitPattern(destination);
                case OUTPUT_DIRECTORY -> DiagExport.directoryPattern(destination, format);
                case FILENAME_PATTERN -> destination;
                case SINGLE_FILE -> throw new AssertionError(this);
            };
        }
    }

}
