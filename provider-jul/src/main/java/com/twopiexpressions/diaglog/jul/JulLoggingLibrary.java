// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.jul;

import com.twopiexpressions.diaglog.DiagLoggingLibrary;
import java.util.List;

/**
 * Declares JUL's frames, so that a call site captured for a JUL event names the application code that logged.
 *
 * <p>The module lists this class as a service; applications do not use it directly.</p>
 */
public final class JulLoggingLibrary implements DiagLoggingLibrary {
    /**
     * Creates the declaration for the service loader.
     */
    public JulLoggingLibrary() {
        // The declaration holds no state.
    }

    /**
     * Returns JUL's package.
     *
     * @return the beginning of JUL's class names
     */
    @Override
    public List<String> packages() {
        return List.of("java.util.logging.");
    }
}
