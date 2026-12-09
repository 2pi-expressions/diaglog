// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package example.diaglog;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagScope;
import com.twopiexpressions.diaglog.inspection.JsonLinesDiagSink;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * Records three checkout outcomes with enough context to investigate either activation.
 */
@SuppressWarnings({ "try", "PMD.UnusedLocalVariable" }) // Scope handles delimit contextual lifetimes.
public final class CheckoutExample {
    /**
     * Scope name shared by all three orders.
     */
    private static final String CHECKOUT_SCOPE = "checkout";

    /**
     * Keeps the example entry point stateless.
     */
    private CheckoutExample() {
    }

    /**
     * Writes the native recording from the example application's JVM.
     *
     * @param arguments first argument is the log directory
     *
     * @throws IOException when the recording cannot be written
     */
    public static void main(final String[] arguments) throws IOException {
        final Path output = Path.of(arguments[0]).resolve("checkout.jsonl");
        final Clock clock = Clock.fixed(Instant.parse("2026-12-05T18:00:00Z"), ZoneOffset.UTC);
        try (
            JsonLinesDiagSink sink = new JsonLinesDiagSink(
                Files.newBufferedWriter(output), "checkout-demo", /* closeWriter= */ true
            )
        ) {
            final DiagLogger log = (
                DiagLogManager.create(DiagLoggingConfiguration.defaults(), sink, clock).logger(CheckoutExample.class)
            );
            checkout(log);
        }
    }

    /**
     * Runs automatic activation, explicit activation, and a normal operation.
     *
     * @param log application logger
     */
    // @start region="checkout"
    private static void checkout(final DiagLogger log) {
        try (DiagScope checkout = log.with("order", "A-104").openScope(CHECKOUT_SCOPE)) {
            log.debug("cart loaded");
            try (DiagScope payment = log.with("tenant", "north").openScope("payment")) {
                log.debug("calling gateway");
                log.error("gateway timed out");
            }
        }
        try (DiagScope checkout = log.with("order", "A-105").openScope(CHECKOUT_SCOPE)) {
            log.debug("review selected for audit");
            checkout.activate();
            log.info("review documented");
        }
        try (DiagScope checkout = log.with("order", "A-106").openScope(CHECKOUT_SCOPE)) {
            log.info("checkout completed");
        }
    }
    // @end
}
