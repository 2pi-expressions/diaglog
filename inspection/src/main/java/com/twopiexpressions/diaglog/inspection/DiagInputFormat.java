// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import java.util.Locale;

/**
 * Built-in recording formats that can be selected by name.
 */
public enum DiagInputFormat {
    /**
     * Recognize each input from its first nonblank line.
     */
    AUTO,

    /**
     * DiagLog compact text.
     */
    COMPACT,

    /**
     * DiagLog native JSON Lines.
     */
    JSONL,

    /**
     * Supported Java Util Logging text.
     */
    JUL,

    /**
     * Supported Logback plain text.
     */
    LOGBACK,

    /**
     * Supported Log4j 2 plain text.
     */
    LOG4J2,

    /**
     * Spring Boot's standard plain text.
     */
    SPRING_BOOT;

    /**
     * Resolves the documented command-line name.
     *
     * @param name format name
     *
     * @return the selected built-in format
     */
    public static DiagInputFormat parse(final String name) {
        try {
            return valueOf(name.toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (final IllegalArgumentException failure) {
            throw new IllegalArgumentException("unknown input format " + name, failure);
        }
    }
}
