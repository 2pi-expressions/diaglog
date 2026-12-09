// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.LongPredicate;

/**
 * Tracks attachments and blocks new ones while a block closes. The history monitor guards all access.
 */
@PackageAccess(reason = "Only the shared block history owns attachment counts and closure guards.")
@SuppressWarnings("PMD.UseConcurrentHashMap") // Counts and closure guards belong to the same history monitor.
final class BlockBindings {
    /**
     * Active attachments by captured block.
     */
    private final Map<Long, Integer> attached = new HashMap<>();

    /**
     * Blocks whose closing call is in progress.
     */
    private final Set<Long> closing = new HashSet<>();

    /**
     * Number of attached threads, including any awaiting detachment after abandonment.
     */
    private int count;

    /**
     * Creates an empty attachment registry.
     */
    @PackageAccess(reason = "Each block history has its own registry.")
    BlockBindings() {
    }

    /**
     * Registers one new attachment unless an enclosing block is closing.
     *
     * @param scope captured block
     * @param enclosesCapture whether a coordinate encloses the captured block
     */
    @PackageAccess(reason = "The block history validates the captured block before adding a binding.")
    void attach(final long scope, final LongPredicate enclosesCapture) {
        for (final long ending : closing) {
            if (enclosesCapture.test(ending)) {
                throw new IllegalStateException("diagnostic scope is closing");
            }
        }
        count++;
        if (scope != 0) {
            attached.merge(scope, 1, Integer::sum);
        }
    }

    /**
     * Retires an attachment.
     *
     * @param scope captured block
     * @param abandoned whether the block indexes have already been cleared
     */
    @PackageAccess(reason = "The history lets existing workers release an abandoned binding.")
    void detach(final long scope, final boolean abandoned) {
        if (count == 0) {
            throw new IllegalStateException("diagnostic history has no attached binding");
        }
        if (!abandoned && scope != 0) {
            final Integer bindings = attached.get(scope);
            if (bindings == null) {
                throw new IllegalStateException("diagnostic attachment does not retain an active scope");
            }
            if (bindings == 1) {
                attached.remove(scope);
            } else {
                attached.put(scope, bindings - 1);
            }
        }
        count--;
    }

    /**
     * Verifies that the outermost block can close.
     */
    @PackageAccess(reason = "Final selection requires all captured bindings to be released.")
    void requireOnlyOpeningBinding() {
        if (count != 0) {
            throw new IllegalStateException("diagnostic history still has " + count + " attached binding(s)");
        }
    }

    /**
     * Verifies that direct retirement of a block cannot leave behind a live attachment.
     *
     * @param scope retiring block
     */
    @PackageAccess(reason = "The history also retires blocks directly when opening fails.")
    void requireUnattached(final long scope) {
        if (attached.containsKey(scope)) {
            throw new IllegalStateException("diagnostic scope still has attached bindings");
        }
    }

    /**
     * Checks the affected blocks before any closes and prevents new attachments until closing finishes.
     *
     * @param scope block being closed
     * @param isWithinBlock whether a captured coordinate is inside that block
     */
    @PackageAccess(reason = "The history checks all nested attachments before any unwinding.")
    void beginClose(final long scope, final LongPredicate isWithinBlock) {
        for (final long captured : attached.keySet()) {
            if (isWithinBlock.test(captured)) {
                throw new IllegalStateException("diagnostic scope still has attached bindings");
            }
        }
        closing.add(scope);
    }

    /**
     * Releases a closure guard.
     *
     * @param scope block whose closing call returned
     */
    @PackageAccess(reason = "The history releases the guard after the manager returns from closing.")
    void endClose(final long scope) {
        closing.remove(scope);
    }

    /**
     * Drops per-block indexes when the history is abandoned. Existing attachments still release their count.
     */
    @PackageAccess(reason = "The history releases its indexes even if workers are still attached.")
    void invalidateBlocks() {
        attached.clear();
        closing.clear();
    }
}
