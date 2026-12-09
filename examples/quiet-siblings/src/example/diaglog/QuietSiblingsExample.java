// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package example.diaglog;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.DiagScope;
import com.twopiexpressions.diaglog.inspection.DiagTextLayout;
import com.twopiexpressions.diaglog.inspection.TextDiagSink;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shows bounded, silent successful branches followed by an inspectable failure.
 */
@SuppressWarnings({ "try", "PMD.UnusedLocalVariable" }) // Scope handles delimit contextual lifetimes.
public final class QuietSiblingsExample {
    /**
     * Successful sibling blocks to run on one worker.
     */
    private static final int ITERATIONS = 5_000;

    /**
     * Keeps the example entry point stateless.
     */
    private QuietSiblingsExample() {
    }

    /**
     * Runs a batch with successful nested history discarded as each item closes.
     *
     * @param arguments first argument is the log directory
     *
     * @throws IOException when the recording cannot be written
     */
    public static void main(final String[] arguments) throws IOException {
        final Path file = Path.of(arguments[0]).resolve("siblings.log");
        final AtomicInteger evaluated = new AtomicInteger();
        final AtomicInteger delivered = new AtomicInteger();
        final Clock clock = Clock.fixed(Instant.parse("2026-12-05T18:00:00Z"), ZoneOffset.UTC);
        try (
            TextDiagSink sink = new TextDiagSink(
                Files.newBufferedWriter(file), "batch", DiagTextLayout.defaults(), /* closeWriter= */ true
            )
        ) {
            final DiagLogManager manager = DiagLogManager.create(
                policy(),
                event -> {
                    if (event.kind() == DiagRecordKind.MESSAGE) {
                        delivered.incrementAndGet();
                    }
                    sink.write(event);
                },
                clock
            );
            batch(manager.logger(QuietSiblingsExample.class), evaluated, delivered);
        }
    }

    /**
     * Chooses branch activation and a small retained-record ceiling.
     *
     * @return settings for a worker that can discard successful item detail
     */
    // @start region="policy"
    private static DiagLoggingConfiguration policy() {
        return (
            DiagLoggingConfiguration.builder()
            .activateCurrentBranch(true)
            .discardSuccessfulNestedHistory(true)
            .maxBufferedRecords(8)
            .maxStructuralRecords(16)
            .build()
        );
    }
    // @end

    /**
     * Records process memory just after all successful sibling blocks have closed, then fails one later item.
     *
     * @param log application logger
     * @param evaluated counts materialized successful debug messages
     * @param delivered counts ordinary events seen by the sink
     */
    private static void batch(final DiagLogger log, final AtomicInteger evaluated, final AtomicInteger delivered) {
        try (DiagScope batch = log.openScope("batch")) {
            log.debug("batch detail kept for a later failure");
            successfulItems(log, evaluated);
            if (delivered.get() != 0 || evaluated.get() != 0) {
                throw new AssertionError("successful item detail unexpectedly reached the sink");
            }
            final MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();

            log.with("iterations", ITERATIONS).with("heapUsedBytes", heap.getUsed()).with(
                "heapLimitBytes", heap.getMax()
            )
            .with("deliveredBeforeSample", delivered.get()).with("successfulSuppliersEvaluated", evaluated.get())
            .info("heap sampled after successful items");

            try (DiagScope rejected = log.with("item", "late-order").openScope("rejected item")) {
                log.debug("checking the rejected order");
                log.error("order rejected after validation");
            }
        }
    }

    /**
     * Submits lazy diagnostic detail in nested work without delivering any of it.
     *
     * @param log application logger
     * @param evaluated counts lazy evaluations
     */
    private static void successfulItems(final DiagLogger log, final AtomicInteger evaluated) {
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            try (DiagScope item = log.openScope("successful item"); DiagScope decode = item.openScope("decode")) {
                log.debugLazy(() -> "successful detail " + evaluated.incrementAndGet());
            }
        }
    }
}
