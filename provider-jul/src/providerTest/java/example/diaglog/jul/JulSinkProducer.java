// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package example.diaglog.jul;

import com.twopiexpressions.diaglog.DiagLogger;

/**
 * Supplies a producer outside the DiagLog packages that call-site capture skips.
 */
public final class JulSinkProducer {
    /**
     * Keeps the fixture static.
     */
    private JulSinkProducer() {
    }

    /**
     * Emits one event from a known application frame.
     *
     * @param logger configured diagnostic logger
     */
    public static void write(final DiagLogger logger) {
        logger.info("known JUL producer");
    }
}
