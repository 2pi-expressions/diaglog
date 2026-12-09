// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

/**
 * Reports malformed input, unsupported ordering, or an exceeded inspection resource bound.
 */
public final class DiagInspectionException extends RuntimeException {
    /**
     * Serialization contract for exception transport.
     */
    private static final long serialVersionUID = 1L;

    /**
     * Creates a failure with actionable diagnostic detail.
     *
     * @param message failure detail
     */
    public DiagInspectionException(final String message) {
        super(message);
    }

    /**
     * Creates a failure that retains its lower-level cause.
     *
     * @param message failure detail
     * @param cause lower-level cause
     */
    public DiagInspectionException(final String message, final Throwable cause) {
        super(message, cause);
    }
}
