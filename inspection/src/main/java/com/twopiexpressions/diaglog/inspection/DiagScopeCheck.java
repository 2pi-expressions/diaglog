// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Checks native references without constructing effective context for a metadata-only query.
 */
@PackageAccess(reason = "DiagQuery owns this cursor and exposes only the streaming query operation.")
@SuppressWarnings("PMD.UseConcurrentHashMap") // One query cursor processes restored events on one thread.
final class DiagScopeCheck {
    /**
     * Estimated byte budget for retained openings, including coordinate strings.
     */
    private final long budget;

    /**
     * Live openings and their outermost scopes. A failed scope can still receive events until actual close.
     */
    private final Map<Coordinate, Long> openings = new HashMap<>();

    /**
     * Estimated bytes currently charged to live openings.
     */
    private long retainedBytes;

    /**
     * Starts a cursor without any established openings.
     *
     * @param budget estimated byte budget for retained openings
     */
    @PackageAccess(reason = "DiagQuery creates a fresh cursor using the command's resource settings.")
    DiagScopeCheck(final long budget) {
        this.budget = budget;
    }

    /**
     * Verifies the required opening, then advances the recorded structural state.
     *
     * @param event next event in restored order
     *
     * @throws DiagInspectionException when the opening is missing or the scope budget is exceeded
     */
    @PackageAccess(reason = "DiagQuery checks all ordered events before applying its selection criteria.")
    void accept(final DiagEvent event) {
        if (!event.getBasis().hasScopeData() || event.getKind() == DiagRecordKind.AUTOMATIC_ACTIVATION) {
            // A structural retention limit may activate on the root closing record itself.
            return;
        }
        final String runtime = event.getRuntimeId();
        final long required = DiagContextReplay.requiredOpening(event);
        final @Nullable Long root = required == 0 ? null : openings.get(new Coordinate(runtime, required));
        if (required != 0 && root == null) {
            throw new DiagInspectionException(
                "event " + event.getSource() + ':' + event.getSourceLine()
                + " refers to unopened or closed runtime/scope " + runtime + '/' + required
            );
        }

        final long opened = DiagContextReplay.opened(event);
        if (opened > 0) {
            retain(event, new Coordinate(runtime, opened), root == null ? opened : root);
        } else {
            release(event);
        }
    }

    /**
     * Retires explicit closing coordinates while allowing further events under a reported scope failure.
     *
     * @param event validated event that does not open a coordinate
     */
    private void release(final DiagEvent event) {
        if (event.getKind() != DiagRecordKind.SCOPE_CLOSED) {
            return;
        }
        final String runtime = event.getRuntimeId();
        final long scope = event.getScopeSequence();
        final @Nullable Long root = openings.remove(new Coordinate(runtime, scope));
        if (root != null) {
            retainedBytes -= sizeOf(runtime);
            if (root == scope) {
                closeTree(runtime, scope);
            }
        }
    }

    /**
     * Keeps enough evidence for any later reference to the opening.
     *
     * @param event opening record with source provenance
     * @param coordinate runtime-qualified opening
     * @param root outermost scope of this opening
     */
    private void retain(final DiagEvent event, final Coordinate coordinate, final long root) {
        final long minimum = retainedBytes + sizeOf(coordinate.runtime());
        if (!openings.containsKey(coordinate)) {
            if (minimum > budget) {
                throw new DiagInspectionException(
                    "open-context tracking at " + event.getSource() + ':' + event.getSourceLine()
                    + " needs at least " + minimum + " estimated bytes; increase --memory-budget"
                );
            }
            retainedBytes = minimum;
        }
        openings.put(coordinate, root);
    }

    /**
     * Releases residual evidence, including failed scopes whose subsequent normal close has no separate record.
     *
     * @param runtime runtime that ended the outermost scope
     * @param root outermost scope opening coordinate
     */
    private void closeTree(final String runtime, final long root) {
        openings.entrySet().removeIf(entry -> {
            if (entry.getValue() != root || !entry.getKey().runtime().equals(runtime)) {
                return false;
            }
            retainedBytes -= sizeOf(runtime);
            return true;
        });
    }

    /**
     * Charges each entry for map storage, its coordinate and its possibly unshared runtime identifier.
     *
     * @param runtime runtime identifier retained by the coordinate
     *
     * @return estimated bytes per opening
     */
    private static long sizeOf(final String runtime) {
        return 128L + 2L * runtime.length();
    }

    /**
     * Runtime-qualified opening coordinate.
     *
     * @param runtime original runtime identifier
     * @param sequence opening sequence within the runtime
     */
    private record Coordinate(String runtime, long sequence) {
    }
}
