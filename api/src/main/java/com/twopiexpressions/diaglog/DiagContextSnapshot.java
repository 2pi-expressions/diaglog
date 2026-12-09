// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

/**
 * Captured live diagnostic block and context used to attach a callback or worker thread deliberately.
 *
 * <p>{@link #attach()} requires the captured block to remain open. An active attachment keeps that block
 * and its enclosing blocks live until the attachment closes.</p>
 */
@FunctionalInterface
public interface DiagContextSnapshot {
    /**
     * Attaches the captured live context to the current thread until the returned handle closes.
     *
     * @return attachment lifecycle
     */
    DiagAttachment attach();
}
