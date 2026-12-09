// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.Serial;

/**
 * Indicates a process-manager request from a caller without the original ownership token.
 */
public final class DiagManagerAccessException extends IllegalStateException {
    /**
     * Serialization identity of the exception's inherited state.
     */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a refusal without exposing either presented or stored ownership tokens.
     */
    @PackageAccess(reason = "The process control boundary constructs this exception for callers to catch.")
    DiagManagerAccessException() {
        super("DiagLog process manager requires the original owner object");
    }
}
