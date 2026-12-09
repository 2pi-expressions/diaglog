// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

/**
 * Severity assigned to one diagnostic record.
 *
 * <p>The order of constants is the severity order. A logging library with fewer levels receives the nearest of its
 * own, and the record keeps its DiagLog level in {@link DiagFields#LEVEL}. Use {@link DiagLevelCriteria} to select
 * which actual levels are included.</p>
 */
public enum DiagLevel {
    /**
     * The most detailed execution events, below routine trace detail.
     */
    FINEST,

    /**
     * Routine trace detail.
     */
    TRACE,

    /**
     * Developer diagnostic detail.
     */
    DEBUG,

    /**
     * Configuration decisions and settings below ordinary operational information.
     */
    CONFIG,

    /**
     * Expected operational information.
     */
    INFO,

    /**
     * A recoverable or suspicious condition.
     */
    WARN,

    /**
     * A failed operation requiring retained history.
     */
    ERROR,

    /**
     * A process- or service-threatening failure. A logging library without a fatal level receives it as an error.
     */
    FATAL,
}
