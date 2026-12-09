// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package example.diaglog;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagScope;
import com.twopiexpressions.diaglog.DiagScopeProfiler;
import com.twopiexpressions.diaglog.inspection.DiagTextLayout;
import com.twopiexpressions.diaglog.inspection.TextDiagSink;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;

/**
 * Imports two order files and an index with ordinary diagnostic scopes.
 */
// The scope handles delimit diagnostic context through automatic close.
@SuppressWarnings({ "try", "PMD.UnusedLocalVariable" })
public final class ScopeProfilingExample {
    /**
     * Keeps the example entry point stateless.
     */
    private ScopeProfilingExample() {
    }

    /**
     * Runs the same job with timestamp-only recording and with live profiling.
     *
     * @param paths destinations for the ordinary and measured recordings
     *
     * @throws IOException when a recording cannot be written
     * @throws InterruptedException if the example's simulated I/O is interrupted
     */
    @SuppressWarnings({ "SystemOut", "PMD.SystemPrintln" }) // The example prints the live report for the reader.
    public static void main(final String[] paths) throws IOException, InterruptedException {
        recordRun(Path.of(paths[0]), "import-example", null);

        // @start region="live-profiler"
        final DiagScopeProfiler profiler = DiagScopeProfiler.create(
            16, /* threadCpu= */ true, /* openingSite= */ true
        );
        recordRun(Path.of(paths[1]), "measured-import-example", profiler);
        final List<DiagScopeProfiler.Statistics> report = profiler.snapshot();
        // @end

        final String row = "%-13s  %-12s  %5s  %8s  %8s  %8s  %8s%n";
        final StringBuilder output = new StringBuilder(
            String.format(Locale.ROOT, row, "Scope", "Site", "Calls", "Wall ms", "Self ms", "CPU ms", "Self CPU")
        );
        for (final DiagScopeProfiler.Statistics scope : report) {
            final @Nullable StackTraceElement site = scope.openingSite();
            output.append(String.format(
                Locale.ROOT,
                row,
                scope.name(),
                site == null ? "" : site.getMethodName(),
                scope.calls(),
                millis(scope.wallNanos(), scope.calls()),
                millis(scope.selfWallNanos(), scope.calls()),
                millis(scope.cpuNanos(), scope.cpuSamples()),
                millis(scope.selfCpuNanos(), scope.selfCpuSamples())
            ));
        }
        System.out.print(output);
    }

    /**
     * Formats a duration for the small example report.
     *
     * @param nanos total available duration
     * @param count invocations that contributed
     *
     * @return milliseconds, or a dash without measurements
     */
    private static String millis(final long nanos, final long count) {
        return count == 0 ? "-" : String.format(Locale.ROOT, "%.2f", nanos / 1_000_000.0);
    }

    /**
     * Chooses the recording and optional measurements at application startup.
     *
     * @param file destination on disk
     * @param runId identity for this recording
     * @param profiler optional live accumulator
     *
     * @throws IOException when opening or writing the destination fails
     * @throws InterruptedException if the example's simulated I/O is interrupted
     */
    private static void recordRun(final Path file, final String runId, @Nullable final DiagScopeProfiler profiler)
    throws IOException, InterruptedException {
        // @start region="recording"
        final DiagLoggingConfiguration.Builder configuration = DiagLoggingConfiguration.builder().recordScopeBoundaries(
            true
        );
        if (profiler != null) {
            configuration.profiler(profiler);
        }
        try (
            TextDiagSink sink = new TextDiagSink(
                Files.newBufferedWriter(file), runId, DiagTextLayout.defaults(), /* closeWriter= */ true
            )
        ) {
            final DiagLogger log = DiagLogManager.create(configuration.build(), sink).logger(
                ScopeProfilingExample.class
            );
            importOrders(log);
        }
        // @end
    }

    /**
     * Runs an import job with ordinary contextual logging.
     *
     * @param log application logger
     *
     * @throws InterruptedException if the example's simulated I/O is interrupted
     */
    // @start region="import-orders"
    private static void importOrders(final DiagLogger log) throws InterruptedException {
        try (DiagScope job = log.with("job", "import-42").openScope("import orders")) {
            readOrders(log.with("file", "north.csv"));
            readOrders(log.with("file", "south.csv"));
            readIndex(log.with("file", "products.idx"));
            log.info("order import complete");
        }
    }

    private static void readOrders(final DiagLogger log) throws InterruptedException {
        try (DiagScope file = log.openScope("read")) {
            TimeUnit.MILLISECONDS.sleep(12);
            try (DiagScope decoding = log.openScope("decode")) {
                TimeUnit.MILLISECONDS.sleep(8);
                log.info("orders decoded");
            }
        }
    }

    private static void readIndex(final DiagLogger log) throws InterruptedException {
        try (DiagScope index = log.openScope("read")) {
            TimeUnit.MILLISECONDS.sleep(5);
            log.info("product index loaded");
        }
    }
    // @end
}
