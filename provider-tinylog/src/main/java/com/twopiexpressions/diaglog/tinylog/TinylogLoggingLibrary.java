// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.tinylog;

import com.twopiexpressions.diaglog.DiagLoggingLibrary;
import java.util.List;

/**
 * Declares TinyLog's frames, so that a call site captured for a TinyLog event names the application code that logged.
 *
 * <p>The module lists this class as a service; applications do not use it directly.</p>
 */
public final class TinylogLoggingLibrary implements DiagLoggingLibrary {
    /**
     * Creates the declaration for the service loader.
     */
    public TinylogLoggingLibrary() {
        // The declaration holds no state.
    }

    /**
     * Returns TinyLog's package.
     *
     * @return the beginning of TinyLog's class names
     */
    @Override
    public List<String> packages() {
        return List.of("org.tinylog.");
    }
}
