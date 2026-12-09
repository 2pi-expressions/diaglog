// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.viewer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.inspection.DiagRenderer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeView;
import javafx.stage.Stage;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Drives the actual JavaFX viewer through the public launcher and its controls.
 */
final class ViewerDesktopTest {
    /**
     * Creates the JUnit fixture.
     */
    ViewerDesktopTest() {
    }

    @Test
    void filtersProfilesAndExportsTheDesktopSelection(final @TempDir Path output)
    throws IOException, InterruptedException, ExecutionException, TimeoutException {
        final Path recording = Files.copy(
            Path.of(System.getProperty("diaglog.desktop.recording")), output.resolve("recording.jsonl")
        );
        final ByteArrayOutputStream errors = new ByteArrayOutputStream();
        try (PrintStream stream = new PrintStream(errors, /* autoFlush= */ true, StandardCharsets.UTF_8)) {
            assertEquals(
                DiagLogViewer.SUCCESS,
                DiagLogViewer.run(List.of(recording.toString()), stream, stream),
                () -> errors.toString(StandardCharsets.UTF_8)
            );
        }
        final FutureTask<@Nullable Void> interaction = new FutureTask<>(() -> {
            final Stage frame = ViewerDesktopControls.window("DiagLog inspection");
            try {
                exerciseWindow(frame, output);
                protectsOpenRecording(frame.getScene().getRoot(), recording);
            } finally {
                frame.close();
            }
            return null;
        });
        Platform.runLater(interaction);
        interaction.get(20, TimeUnit.SECONDS);
    }

    private static void exerciseWindow(final Stage frame, final Path output) throws IOException {
        final Node root = frame.getScene().getRoot();
        final TableView<?> events = ViewerDesktopControls.component(root, TableView.class);
        final TreeView<?> scopes = ViewerDesktopControls.component(root, TreeView.class);
        final TextArea details = ViewerDesktopControls.component(root, TextArea.class);
        final TextField filter = ViewerDesktopControls.component(root, TextField.class);
        final int originalRows = events.getItems().size();

        assertTrue(originalRows > 1, "the desktop must show the recording");
        assertEquals(2, scopes.getRoot().getChildren().size(), "the tree keeps the two runtimes separate");
        assertEquals(
            "Message",
            events.getColumns().get(events.getColumns().size() - 1).getText(),
            "the final visible column shows the event message"
        );
        filter.setText("gateway timeout");
        assertEquals(1, events.getItems().size(), "the quick filter restricts the visible table");
        events.getSelectionModel().select(0);
        assertTrue(details.getText().contains("gateway timeout"), "details must describe the filtered row");
        assertTrue(details.getText().contains("tenant = north"), "details include inherited tenant context");
        assertTrue(details.getText().contains("stage = payment"), "details include inherited inner context");
        events.getSelectionModel().clearSelection();
        assertTrue(details.getText().isEmpty(), "clearing selection clears the details");
        filter.setText("[");
        assertEquals(1, events.getItems().size(), "an invalid expression keeps the prior filter");
        assertTrue(
            ViewerDesktopControls.components(root).filter(Label.class::isInstance).map(Label.class::cast)
            .anyMatch(label -> label.getText().startsWith("Invalid expression")),

            "the operator can see why the expression failed"
        );
        filter.clear();
        assertEquals(originalRows, events.getItems().size(), "clearing the filter restores the query rows");

        ViewerDesktopControls.openDialog(
            root,
            "Query…",
            "Query events or blocks",
            ButtonType.OK,
            dialog -> {
                ((TextField) ViewerDesktopControls.labelled(dialog, "Block minimum level")).setText("error");
                ((TextField) ViewerDesktopControls.labelled(dialog, "Message (regular expression)")).setText(
                    "^gateway timeout$"
                );
            }
        );
        assertTrue(events.getItems().size() > 1, "the block query retains other events in the matching operation");
        assertTrue(events.getItems().size() < originalRows, "the block query excludes the other runtime");
        assertEquals(1, scopes.getRoot().getChildren().size(), "the tree follows the selected block");

        final StringBuilder report = new StringBuilder();
        ViewerDesktopControls.openDialog(
            root,
            "Scope profile…",
            "Scope profile",
            ButtonType.CLOSE,
            dialog -> {
                report.append(ViewerDesktopControls.component(dialog, TextArea.class).getText());
            }
        );
        assertTrue(
            report.toString().lines().findFirst().orElseThrow().contains("Wall"), "the timing header is visible"
        );
        assertTrue(
            report.toString().lines().map(line -> line.strip().replaceAll(" +", " "))
            .anyMatch("1 0 ms 0 ms checkout"::equals),

            "the profile counts only the checkout selected by the query"
        );

        final Path combined = output.resolve("checkout.md");
        export(root, combined, 0);
        final String contents = Files.readString(combined);
        assertTrue(contents.contains("gateway timeout"), "the combined file includes the selected error");
        assertTrue(contents.contains("tenant"), "export includes effective context");

        export(root, output.resolve("split.md"), 1);
        try (Stream<Path> entries = Files.list(output)) {
            final List<Path> split = entries.filter(
                path -> Objects.requireNonNull(path.getFileName()).toString().startsWith("split")
            ).toList();
            assertEquals(1, split.size(), "one selected outer block produces one file");
            assertEquals(contents, Files.readString(split.get(0)), "split and combined exports agree for one block");
        }
    }

    private static void protectsOpenRecording(final Node root, final Path recording) throws IOException {
        final String original = Files.readString(recording);
        try (ViewerDesktopControls.FollowupDialog error = new ViewerDesktopControls.FollowupDialog("Export error")) {
            export(root, recording, 0, error::expect);
        }
        assertEquals(original, Files.readString(recording), "the source recording remains intact");
    }

    private static void export(final Node root, final Path output, final int mode) {
        export(root, output, mode, () -> { /* No follow-up dialog. */ });
    }

    private static void export(final Node root, final Path output, final int mode, final Runnable followup) {
        ViewerDesktopControls.openDialog(
            root,
            "Export…",
            "Export query results",
            ButtonType.OK,
            dialog -> {
                final ComboBox<?> format = (ComboBox<?>) ViewerDesktopControls.labelled(dialog, "Format");
                format.getSelectionModel().select(format.getItems().indexOf(DiagRenderer.Format.MARKDOWN));
                final ComboBox<?> destination = (ComboBox<?>) ViewerDesktopControls.labelled(
                    dialog, "Destination type"
                );
                destination.getSelectionModel().select(mode);
                ViewerDesktopControls.component(dialog, TextField.class).setText(output.toString());
                followup.run();
            }
        );
    }
}
