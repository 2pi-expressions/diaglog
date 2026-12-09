// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.Serial;

/**
 * Indicates refusal to open a scope after reaching a configured thread or manager scope bound.
 */
public final class DiagScopeLimitException extends IllegalStateException {
    /**
     * Serialization identity of the exception's inherited state.
     */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Reports the reached bound without including application data.
     *
     * @param message description of the scope limit
     */
    @PackageAccess(reason = "The packaged runtime alone decides when an attempted scope exceeds configured bounds.")
    DiagScopeLimitException(final String message) {
        super(message);
    }
}
