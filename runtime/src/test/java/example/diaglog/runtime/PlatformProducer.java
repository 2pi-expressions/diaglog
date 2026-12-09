// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package example.diaglog.runtime;

import com.twopiexpressions.diaglog.DiagLogger;

/**
 * Supplies a producer outside the internal packages that stack capture skips.
 */
public final class PlatformProducer {
    /**
     * Keeps the fixture static.
     */
    private PlatformProducer() {
    }

    /**
     * Emits a default-destination event from a known application frame.
     *
     * @param logger configured diagnostic logger
     */
    public static void write(final DiagLogger logger) {
        logger.info("known platform producer");
    }
}
