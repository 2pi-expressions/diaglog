// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.viewer;

import com.twopiexpressions.diaglog.inspection.DiagEvent;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import javafx.collections.transformation.FilteredList;
import javafx.scene.control.Label;

/**
 * Filters the displayed event rows without changing the result used for export.
 */
@PackageAccess(reason = "The viewer window applies the quick filter and displays its status.")
final class ViewerQuickFilter {
    /**
     * Prevents construction of this filter helper.
     */
    private ViewerQuickFilter() {
    }

    /**
     * Applies the current expression and keeps the prior filter when the expression is invalid.
     *
     * @param rows current query rows and their active display filter
     * @param text text typed in the quick-filter field
     * @param status result count or syntax error
     */
    @PackageAccess(reason = "The window calls this after changes to the query or quick filter.")
    static void update(final FilteredList<DiagEvent> rows, final String text, final Label status) {
        try {
            if (text.isBlank()) {
                rows.setPredicate(null);
            } else {
                final Pattern pattern = Pattern.compile(text, Pattern.CASE_INSENSITIVE);
                rows.setPredicate(event -> EventTable.matches(event, pattern));
            }
            status.setText(rows.size() + " / " + rows.getSource().size() + " events");
        } catch (final PatternSyntaxException failure) {
            status.setText("Invalid expression: " + failure.getDescription());
        }
    }
}
