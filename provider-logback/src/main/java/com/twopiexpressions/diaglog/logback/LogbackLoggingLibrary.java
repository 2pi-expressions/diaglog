// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.logback;

import com.twopiexpressions.diaglog.DiagLoggingLibrary;
import java.util.List;

/**
 * Declares the frames of Logback and of SLF4J, its native API, so that a call site captured for a Logback event names
 * the application code that logged.
 *
 * <p>The module lists this class as a service; applications do not use it directly.</p>
 */
public final class LogbackLoggingLibrary implements DiagLoggingLibrary {
    /**
     * Creates the declaration for the service loader.
     */
    public LogbackLoggingLibrary() {
        // The declaration holds no state.
    }

    /**
     * Returns the packages of Logback and SLF4J.
     *
     * @return the beginnings of their class names
     */
    @Override
    public List<String> packages() {
        return List.of("ch.qos.logback.", "org.slf4j.");
    }
}
