// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

/**
 * Opens the scope around a callback when that callback is invoked.
 */
@FunctionalInterface
public interface DiagLoggedBody {
    /**
     * Opens one scope on the calling thread.
     *
     * @return scope to close after the invocation
     */
    DiagScope open();
}
