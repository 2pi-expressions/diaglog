// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package example.diaglog;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.slf4j.Slf4jDiagLog;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * Shows the provider severity and the original severity carried through MDC.
 */
public final class Log4j2Example {
    /**
     * Keeps the example entry point stateless.
     */
    private Log4j2Example() {
    }

    /**
     * Sends two DiagLog records to Log4j 2 through SLF4J.
     *
     * @param arguments log path supplied to the provider configuration by the build
     */
    public static void main(final String[] arguments) {
        System.setProperty("diaglog.example.logDirectory", arguments[0]);
        final Clock clock = Clock.fixed(Instant.parse("2026-12-05T18:00:00Z"), ZoneOffset.UTC);
        final DiagLogger log = (
            DiagLogManager.create(DiagLoggingConfiguration.defaults(), Slf4jDiagLog.sink(), clock)
            .logger(Log4j2Example.class)
        );
        log.info("worker started");
        log.fatal("storage exhausted");
    }
}
