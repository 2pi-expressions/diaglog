// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.viewer;

import com.twopiexpressions.diaglog.DiagLevelCriteria;
import com.twopiexpressions.diaglog.inspection.DiagBlockCriteria;
import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagQuery;
import com.twopiexpressions.diaglog.inspection.DiagSelection;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import javafx.geometry.Insets;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import org.jspecify.annotations.Nullable;

/**
 * Edits the shared inspection query without parsing command-line arguments in the desktop UI.
 */
@PackageAccess(reason = "The window owns this JavaFX query editor.")
final class ViewerQueryPanel {
    /**
     * Container displayed in the query dialog.
     */
    private final GridPane panel = new GridPane();

    /**
     * Inclusive time bound.
     */
    private final TextField from = new TextField();

    /**
     * Exclusive time bound.
     */
    private final TextField until = new TextField();

    /**
     * Event severity threshold.
     */
    private final TextField level = new TextField();

    /**
     * Event category regular expression.
     */
    private final TextField category = new TextField();

    /**
     * Event message regular expression.
     */
    private final TextField message = new TextField();

    /**
     * One effective-context equality per line.
     */
    private final TextArea context = new TextArea();

    /**
     * Exact enclosing scope name.
     */
    private final TextField within = new TextField();

    /**
     * Earlier marker message.
     */
    private final TextField after = new TextField();

    /**
     * Later marker message.
     */
    private final TextField before = new TextField();

    /**
     * Block severity threshold.
     */
    private final TextField blockLevel = new TextField();

    /**
     * Block activation criterion.
     */
    private final TextField activation = new TextField();

    /**
     * Conjunction of block criteria.
     */
    private final CheckBox both = new CheckBox("Require both block criteria");

    /**
     * Creates the reusable editor for one recording.
     */
    @PackageAccess(reason = "Each viewer window owns its query controls.")
    ViewerQueryPanel() {
        panel.setHgap(12);
        panel.setVgap(8);
        panel.setPadding(new Insets(12));
        context.setPrefRowCount(3);
        addField("From (inclusive ISO instant)", from);
        addField("Until (exclusive ISO instant)", until);
        addField("Minimum event level", level);
        addField("Category (regular expression)", category);
        addField("Message (regular expression)", message);
        addField("Effective context (one key=value per line)", context);
        addField("Within scope", within);
        addField("After message", after);
        addField("Before message", before);
        addField("Block minimum level", blockLevel);
        addField("Block activation (automatic, explicit, any)", activation);
        addField("Block matching", both);
    }

    /**
     * Returns the assembled editor for its confirmation dialog.
     *
     * @return dialog content
     */
    @PackageAccess(
        reason = "ViewerWindow supplies this editor to the modal confirmation dialog without exposing the controls."
    )
    GridPane component() {
        return panel;
    }

    /**
     * Applies the shared query and optionally expands its matches to complete blocks.
     *
     * @param events restored events
     *
     * @return selected events and optional block partitions
     */
    @PackageAccess(reason = "The window displays and exports the same shared query result.")
    DiagSelection select(final List<DiagEvent> events) {
        final DiagQuery query = new DiagQuery(
            parseTime(from),
            parseTime(until),
            parseLevel(level),
            parsePattern(category),
            parsePattern(message),
            contextCriteria()
        );
        final List<DiagEvent> rows = query.select(events, value(within), value(after), value(before));
        final @Nullable DiagLevelCriteria minimum = parseLevel(blockLevel);
        final @Nullable String activationName = value(activation);
        if (minimum == null && activationName == null && !both.isSelected()) {
            return new DiagSelection(rows);
        }
        final DiagBlockCriteria.@Nullable Activation type = (
            activationName == null ? null
            : DiagBlockCriteria.Activation.valueOf(activationName.strip().toUpperCase(Locale.ROOT))
        );
        return new DiagBlockCriteria(minimum, type, both.isSelected()).select(events, rows);
    }

    /**
     * Adds an associated label and field in reading order.
     *
     * @param label visible and accessible field name
     * @param field editor control
     */
    private void addField(final String label, final Control field) {
        final Label caption = new Label(label);
        caption.setLabelFor(field);
        GridPane.setHgrow(field, Priority.ALWAYS);
        panel.addRow(panel.getRowCount(), caption, field);
    }

    /**
     * Reads optional text, preserving whitespace in literal messages and expressions.
     *
     * @param field input field
     *
     * @return optional input
     */
    private static @Nullable String value(final TextField field) {
        final String input = field.getText();
        return input.isEmpty() ? null : input;
    }

    /**
     * Reads a time bound with an explicit UTC offset.
     *
     * @param field timestamp input
     *
     * @return optional bound
     */
    private static @Nullable Instant parseTime(final TextField field) {
        final @Nullable String input = value(field);
        return input == null ? null : Instant.parse(input.strip());
    }

    /**
     * Compiles a regular expression using the same defaults as the CLI.
     *
     * @param field pattern input
     *
     * @return optional pattern
     */
    private static @Nullable Pattern parsePattern(final TextField field) {
        final @Nullable String input = value(field);
        return input == null ? null : Pattern.compile(input);
    }

    /**
     * Parses a case-insensitive severity criterion.
     *
     * @param field level input
     *
     * @return optional level criterion
     */
    private static @Nullable DiagLevelCriteria parseLevel(final TextField field) {
        final @Nullable String input = value(field);
        if (input == null) {
            return null;
        }
        try {
            return DiagLevelCriteria.valueOf(input.strip().toUpperCase(Locale.ROOT));
        } catch (final IllegalArgumentException invalidLevel) {
            throw new IllegalArgumentException(
                "Unknown level: " + input + ". Choose " + Arrays.toString(DiagLevelCriteria.values()) + ".",
                invalidLevel
            );
        }
    }

    /**
     * Parses individual equalities with the same key and value rules as the CLI.
     *
     * @return required context
     */
    private Map<String, String> contextCriteria() {
        return DiagQuery.parseContextCriteria(context.getText().lines().filter(line -> !line.isEmpty()).toList());
    }
}
