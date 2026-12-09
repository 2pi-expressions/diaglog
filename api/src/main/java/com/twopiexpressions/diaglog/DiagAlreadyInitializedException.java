// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.Serial;

/**
 * Indicates an attempt to replace the process runtime after application startup sealed its configuration.
 */
public final class DiagAlreadyInitializedException extends IllegalStateException {
    /**
     * Serialization identity of the exception's inherited state.
     */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a refusal without disclosing the implementation or owner.
     */
    @PackageAccess(reason = "The initialization facade and registration boundary both report a sealed runtime.")
    DiagAlreadyInitializedException() {
        super("DiagLog was already initialized permanently");
    }
}
