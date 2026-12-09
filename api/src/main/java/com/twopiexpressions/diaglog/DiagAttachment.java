// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

/**
 * Thread binding created from a live {@link DiagContextSnapshot}.
 */
@FunctionalInterface
public interface DiagAttachment extends AutoCloseable {
    /**
     * Detaches from the current thread and restores the destination's per-thread context that preceded attachment.
     * A successful detach makes subsequent calls harmless. An attempt made with open scopes
     * leaves the attachment active so those scopes can be closed before retrying.
     *
     * @throws IllegalStateException
     *     if this thread does not own the attachment or this binding still has scopes it opened
     */
    @Override
    void close();
}
