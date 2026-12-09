// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package example.diaglog;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.jul.DiagJulConsoleFormatter;
import com.twopiexpressions.diaglog.jul.JulDiagLog;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.StreamHandler;

/**
 * Uses a real JUL handler and DiagLog's inspectable two-line formatter.
 */
public final class JulConsoleExample {
    /**
     * Keeps the example entry point stateless.
     */
    private JulConsoleExample() {
    }

    /**
     * Configures the handler and writes ordinary provider text.
     *
     * @param arguments first argument is the log directory
     *
     * @throws IOException when the handler cannot open the recording
     */
    public static void main(final String[] arguments) throws IOException {
        final Logger category = Logger.getLogger(JulConsoleExample.class.getName());
        category.setUseParentHandlers(false);
        category.setLevel(Level.ALL);
        final Path file = Path.of(arguments[0]).resolve("jul.log");
        final StreamHandler handler = new StreamHandler(Files.newOutputStream(file), new DiagJulConsoleFormatter());
        try {
            handler.setEncoding(StandardCharsets.UTF_8.name());
            handler.setLevel(Level.ALL);
            category.addHandler(handler);
            report();
        } finally {
            category.removeHandler(handler);
            handler.close();
        }
    }

    /**
     * Sends two DiagLog events through the configured JUL category.
     */
    private static void report() {
        final Clock clock = Clock.fixed(Instant.parse("2026-12-05T18:00:00Z"), ZoneOffset.UTC);
        final DiagLoggingConfiguration policy = DiagLoggingConfiguration.builder().captureCallSite(true).build();
        final DiagLogger log = DiagLogManager.create(policy, JulDiagLog.sink(), clock).logger(JulConsoleExample.class);
        log.info("provider connection started");
        log.warn("provider connection will retry");
    }
}
