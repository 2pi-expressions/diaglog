// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.viewer;

import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.diaglog.inspection.DiagScopeProfile;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.List;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.TextArea;
import javafx.scene.text.Font;
import javafx.stage.Window;

/**
 * Displays the scope profile shared with the CLI.
 */
@PackageAccess(reason = "The viewer window opens this dialog for the active query result.")
final class ViewerScopeProfile {
    /**
     * Prevents construction of this dialog helper.
     */
    private ViewerScopeProfile() {
    }

    /**
     * Opens a copyable profile of the current query result.
     *
     * @param parent viewer window
     * @param events ordered query events
     */
    @PackageAccess(reason = "The profile uses the same selected events as export.")
    static void show(final Window parent, final List<DiagEvent> events) {
        final TextArea report = new TextArea(DiagScopeProfile.table(events));
        report.setEditable(false);
        report.setFont(Font.font("Monospaced", 12));
        report.setPrefRowCount(18);
        report.setPrefColumnCount(78);
        report.positionCaret(0);
        final Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(parent);
        dialog.setTitle("Scope profile · observed calls and timings");
        dialog.setResizable(true);
        dialog.getDialogPane().setContent(report);
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.CLOSE);
        dialog.showAndWait();
    }
}
