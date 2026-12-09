// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.slf4j;

import com.twopiexpressions.diaglog.DiagLoggingLibrary;
import java.util.List;

/**
 * Declares SLF4J's frames, so that a call site captured for an event written through SLF4J names the application
 * code that logged.
 *
 * <p>The module lists this class as a service; applications do not use it directly.</p>
 */
public final class Slf4jLoggingLibrary implements DiagLoggingLibrary {
    /**
     * Creates the declaration for the service loader.
     */
    public Slf4jLoggingLibrary() {
        // The declaration holds no state.
    }

    /**
     * Returns SLF4J's package, which also holds its bindings to JUL, the simple logger and the no-operation logger.
     *
     * @return the beginning of SLF4J's class names
     */
    @Override
    public List<String> packages() {
        return List.of("org.slf4j.");
    }
}
