// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.jcl;

import com.twopiexpressions.diaglog.DiagLoggingLibrary;
import java.util.List;

/**
 * Declares the frames of Commons Logging and of SLF4J, where this module routes it, so that a call site captured for
 * a Commons Logging event names the application code that logged.
 *
 * <p>The module lists this class as a service; applications do not use it directly.</p>
 */
public final class JclLoggingLibrary implements DiagLoggingLibrary {
    /**
     * Creates the declaration for the service loader.
     */
    public JclLoggingLibrary() {
        // The declaration holds no state.
    }

    /**
     * Returns the packages of Commons Logging and SLF4J.
     *
     * @return the beginnings of their class names
     */
    @Override
    public List<String> packages() {
        return List.of("org.apache.commons.logging.", "org.slf4j.");
    }
}
