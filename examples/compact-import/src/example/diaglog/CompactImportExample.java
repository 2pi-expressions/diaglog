// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package example.diaglog;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagScope;
import com.twopiexpressions.diaglog.inspection.DiagTextLayout;
import com.twopiexpressions.diaglog.inspection.TextDiagSink;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Records an import with fixed elapsed times in two compact layouts.
 */
@SuppressWarnings({ "try", "PMD.UnusedLocalVariable" }) // Scope handles delimit contextual lifetimes.
public final class CompactImportExample {
    /**
     * Keeps the example entry point stateless.
     */
    private CompactImportExample() {
    }

    /**
     * Runs the same import with and without call-site capture.
     *
     * @param arguments first argument is the log directory
     *
     * @throws IOException when a recording cannot be written
     */
    public static void main(final String[] arguments) throws IOException {
        final Path directory = Path.of(arguments[0]);
        final DiagTextLayout standard = DiagTextLayout.defaults();
        record(directory.resolve("message-first.log"), "import-space", standard, /* callSite= */ false);
        final DiagTextLayout quoted = (
            standard.withPayloadOrder(DiagTextLayout.PayloadOrder.CONTEXT_FIRST)
            .withSeparator(DiagTextLayout.Separator.PIPE)
            .withQuoting(DiagTextLayout.Quoting.ALWAYS)
        );
        record(directory.resolve("context-first.log"), "import-pipe", quoted, /* callSite= */ true);
    }

    /**
     * Captures one reproducible run with ordinary scope boundaries.
     *
     * @param file output file
     * @param runId distinct identity of this recording
     * @param layout selected compact layout
     * @param callSite whether to include captured application call sites
     *
     * @throws IOException when a recording cannot be written
     */
    private static void record(final Path file, final String runId, final DiagTextLayout layout, final boolean callSite)
    throws IOException {
        final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-05T18:00:00Z"));
        final InstantSource timeline = now::get;
        final DiagLoggingConfiguration policy = (
            DiagLoggingConfiguration.builder().captureCallSite(callSite).build()
        );
        try (
            TextDiagSink sink = new TextDiagSink(
                Files.newBufferedWriter(file), runId, layout, /* closeWriter= */ true
            )
        ) {
            final DiagLogger log = (
                DiagLogManager.create(policy, sink, timeline.withZone(ZoneOffset.UTC)).logger(
                    CompactImportExample.class
                )
            );
            importOrders(log, now);
        }
    }

    /**
     * Simulates two reads under one import.
     *
     * @param log application logger
     * @param now reproducible example timeline
     */
    private static void importOrders(final DiagLogger log, final AtomicReference<Instant> now) {
        try (DiagScope job = log.with("job", "import-42").openInfoScope("import orders")) {
            now.updateAndGet(time -> time.plusMillis(2));
            read(log.with("file", "north.csv"), now);
            read(log.with("file", "south.csv"), now);
            log.loggedDebug("check index", () -> now.updateAndGet(time -> time.plusMillis(5)));
            now.updateAndGet(time -> time.plusMillis(3));
            log.info("import complete");
        }
    }

    /**
     * Simulates reading and decoding a file.
     *
     * @param log contextual logger for the file
     * @param now reproducible example timeline
     */
    private static void read(final DiagLogger log, final AtomicReference<Instant> now) {
        // @start region="profile-selected-scopes"
        log.loggedDebug(
            "read",
            () -> {
                now.updateAndGet(time -> time.plusMillis(6));
                final int padding = log.logged(DiagLevel.TRACE, "decode").applyIntAsInt(
                    4,
                    milliseconds -> {
                        now.updateAndGet(time -> time.plusMillis(milliseconds));
                        log.info("rows | decoded");
                        return milliseconds / 2;
                    }
                );
                now.updateAndGet(time -> time.plusMillis(padding));
            }
        );
        // @end
    }
}
