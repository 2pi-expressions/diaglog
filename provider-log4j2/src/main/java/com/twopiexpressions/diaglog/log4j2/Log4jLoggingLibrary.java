// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.log4j2;

import com.twopiexpressions.diaglog.DiagLoggingLibrary;
import java.util.List;

/**
 * Declares the frames of Log4j 2, including its SLF4J binding, so that a call site captured for a Log4j event names
 * the application code that logged.
 *
 * <p>The module lists this class as a service; applications do not use it directly.</p>
 */
public final class Log4jLoggingLibrary implements DiagLoggingLibrary {
    /**
     * Creates the declaration for the service loader.
     */
    public Log4jLoggingLibrary() {
        // The declaration holds no state.
    }

    /**
     * Returns the packages of Log4j 2's API, implementation and SLF4J binding.
     *
     * @return the beginnings of their class names
     */
    @Override
    public List<String> packages() {
        return List.of("org.apache.logging.log4j.", "org.apache.logging.slf4j.");
    }
}
