// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.time.Duration;
import java.util.Locale;

/**
 * Formats the scope report with aligned numeric columns and short scope labels.
 */
@PackageAccess(reason = "DiagScopeProfile supplies the same timing totals to the terminal and TSV renderers.")
final class ScopeProfileTable {
    /**
     * Width allotted to the scope label at the end of each row.
     */
    private static final int LABEL_WIDTH = 18;

    /**
     * Smallest nonzero duration displayed as a whole number of milliseconds.
     */
    private static final double MINIMUM_DISPLAY_MILLIS = 1.0;

    /**
     * Table text shared by the terminal and viewer.
     */
    // The builder lives for one report and is discarded after rendering.
    @SuppressWarnings("PMD.AvoidStringBufferField")
    private final StringBuilder output = new StringBuilder();

    /**
     * Whether any invocation contributed a CPU duration.
     */
    private final boolean includeCpu;

    /**
     * Whether a displayed duration describes only some of the observed calls.
     */
    private boolean partialTotals;

    /**
     * Writes the appropriate header.
     *
     * @param includeCpu whether the recording carries any CPU durations
     */
    @PackageAccess(reason = "The profile selects the columns after aggregating all available timings.")
    ScopeProfileTable(final boolean includeCpu) {
        this.includeCpu = includeCpu;
        row("Scope", "Calls", "Wall", "Self", "CPU", "Self CPU");
    }

    /**
     * Formats one column as a practical elapsed time unit.
     *
     * @param elapsed accumulated duration for the available calls
     * @param timedCalls calls that contributed to the total
     * @param observedCalls all calls observed in the group
     *
     * @return duration, or a dash if no call contributed
     */
    @PackageAccess(reason = "The profile formats each duration with its own availability count.")
    String time(final Duration elapsed, final long timedCalls, final long observedCalls) {
        if (timedCalls == 0) {
            return "-";
        }
        final String formatted = elapsedTime(elapsed);
        if (timedCalls < observedCalls) {
            partialTotals = true;
            return formatted + '*';
        }
        return formatted;
    }

    /**
     * Writes one row. The final label field can use a narrower or wider glyph without moving the numbers.
     *
     * @param name printable abbreviated scope
     * @param calls number of observed invocations
     * @param wall inclusive wall time
     * @param self exclusive wall time
     * @param cpu inclusive opening-thread CPU time
     * @param selfCpu exclusive opening-thread CPU time
     */
    @PackageAccess(reason = "Each scope aggregate supplies its display fields to the shared table.")
    void row(
        final String name,
        final String calls,
        final String wall,
        final String self,
        final String cpu,
        final String selfCpu
    ) {
        output.append(String.format(Locale.ROOT, "%10s %11s %11s", calls, wall, self));
        if (includeCpu) {
            output.append(String.format(Locale.ROOT, " %11s %11s", cpu, selfCpu));
        }
        output.append("  ").append(label(name)).append('\n');
    }

    /**
     * Returns the completed table.
     *
     * @return aligned report with a legend when totals are partial
     */
    @Override
    public String toString() {
        return (
            partialTotals
            ? output.toString() + "* Partial total. TSV gives the number of timed calls.\n"
            : output.toString()
        );
    }

    /**
     * Displays shorter durations in whole milliseconds and longer durations in seconds.
     *
     * @param elapsed nonnegative aggregate elapsed time
     *
     * @return duration in milliseconds or seconds
     */
    private static String elapsedTime(final Duration elapsed) {
        final double millis = elapsed.getSeconds() * 1_000.0 + elapsed.getNano() / 1_000_000.0;
        if (millis == 0) {
            return "0 ms";
        }
        if (millis < MINIMUM_DISPLAY_MILLIS) {
            return "<1 ms";
        }
        return (
            millis < 1_000
            ? Math.round(millis) + " ms"
            : String.format(Locale.ROOT, "%.3g s", millis / 1_000)
        );
    }

    /**
     * Keeps terminal control characters out of a label and leaves room for an ellipsis.
     *
     * @param name escaped display label
     *
     * @return short printable label
     */
    private static String label(final String name) {
        final StringBuilder clipped = new StringBuilder();
        int width = 0;
        int offset = 0;
        while (offset < name.length()) {
            final int point = name.codePointAt(offset);
            offset += Character.charCount(point);
            final int displayWidth = point < 128 ? 1 : 2;
            if (width + displayWidth > LABEL_WIDTH || (width + displayWidth == LABEL_WIDTH && offset < name.length())) {
                clipped.append('…');
                break;
            }
            clipped.appendCodePoint(Character.isISOControl(point) ? '?' : point);
            width += displayWidth;
        }
        return clipped.toString();
    }
}
