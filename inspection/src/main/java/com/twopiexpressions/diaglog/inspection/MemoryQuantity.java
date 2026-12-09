// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import java.util.Locale;

/**
 * Parses positive byte quantities used to bound in-memory inspection work.
 */
public final class MemoryQuantity {
    /**
     * Prevents utility-class construction.
     */
    private MemoryQuantity() {
        throw new AssertionError("no instances");
    }

    /**
     * Parses bytes with optional {@code KiB}, {@code MiB}, or {@code GiB} suffixes.
     *
     * @param value quantity text
     *
     * @return positive byte count
     */
    public static long parseBytes(final String value) {
        final String normalized = value.trim().toUpperCase(Locale.ROOT);
        final long multiplier;
        final String digits;
        if (normalized.endsWith("GIB")) {
            multiplier = 1024L * 1024L * 1024L;
            digits = normalized.substring(0, normalized.length() - 3);
        } else if (normalized.endsWith("MIB")) {
            multiplier = 1024L * 1024L;
            digits = normalized.substring(0, normalized.length() - 3);
        } else if (normalized.endsWith("KIB")) {
            multiplier = 1024L;
            digits = normalized.substring(0, normalized.length() - 3);
        } else {
            multiplier = 1;
            digits = normalized;
        }
        final long result = Math.multiplyExact(Long.parseLong(digits), multiplier);
        if (result <= 0) {
            throw new IllegalArgumentException("memory quantity must be positive");
        }
        return result;
    }
}
