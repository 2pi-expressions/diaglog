// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Source metadata for reading original files.
 *
 * @param time source zone and optional date for provider timestamps
 * @param compactHeader original versioned header to use for compact files missing it, or null
 * @param compactRun known run for headerless compact files whose layout can be inferred, or null
 * @param inputFormat built-in format, or automatic detection
 * @param inputLayout custom typed layout, or null
 */
public record DiagInputOptions(
    DiagInputTime time,
    @Nullable String compactHeader,
    @Nullable String compactRun,
    DiagInputFormat inputFormat,
    @Nullable DiagInputLayout inputLayout
) {
    /**
     * Requires a source clock. A compact header, when supplied, applies only to files missing their own.
     *
     * @param time source zone and optional source date
     * @param compactHeader original header for a known layout and run, or null
     * @param compactRun known run for inferring a compact layout, or null
     * @param inputFormat built-in format, or automatic detection
     * @param inputLayout custom typed layout, or null
     */
    public DiagInputOptions {
        Objects.requireNonNull(time, "time");
        Objects.requireNonNull(inputFormat, "inputFormat");
        if (compactRun != null && compactRun.isBlank()) {
            throw new IllegalArgumentException("--compact-run requires a nonblank run ID");
        }
        if (compactHeader != null && compactRun != null) {
            throw new IllegalArgumentException("choose either --compact-header or --compact-run");
        }
        if (inputLayout != null && inputFormat != DiagInputFormat.AUTO) {
            throw new IllegalArgumentException("choose either --input-format or --input-layout");
        }
        if (
            (compactHeader != null || compactRun != null)
            && (inputLayout != null || (inputFormat != DiagInputFormat.AUTO && inputFormat != DiagInputFormat.COMPACT))
        ) {
            throw new IllegalArgumentException("compact run and header options require compact input");
        }
    }

    /**
     * Uses built-in readers and an optional compact header.
     *
     * @param time source zone and optional source date
     * @param compactHeader original header for a known layout and run, or null
     */
    public DiagInputOptions(final DiagInputTime time, @Nullable final String compactHeader) {
        this(time, compactHeader, null, DiagInputFormat.AUTO, null);
    }

    /**
     * Reads events in the order used by complete inspection.
     *
     * @param files normalized input files
     * @param maxLateness accepted deferred-delivery interval for non-compact or mixed input
     * @param memoryBudget maximum estimated reorder state in bytes
     *
     * @return ordered events
     *
     * @throws IOException when an input cannot be read or decoded
     */
    public List<DiagEvent> readOrdered(
        final List<Path> files, final Duration maxLateness, final long memoryBudget
    ) throws IOException {
        final List<DiagEvent> events = new ArrayList<>();
        final DiagReorderer reorderer = (
            inputFormat == DiagInputFormat.COMPACT
            || (inputFormat == DiagInputFormat.AUTO && inputLayout == null && TextLogReader.recognizesAll(files))
            ? DiagReorderer.complete(memoryBudget, events::add)
            : new DiagReorderer(maxLateness, memoryBudget, events::add)
        );
        read(files, reorderer, /* boundedLines= */ false);
        reorderer.finish();
        return List.copyOf(events);
    }

    /**
     * Detects each input profile and sends its events to the consumer in physical order.
     *
     * @param files normalized input files
     * @param consumer event consumer
     * @param boundedLines whether to enforce the streaming physical-line limit
     *
     * @throws IOException when an input cannot be read or decoded
     */
    @PackageAccess(reason = "DiagInputs and DiagQuery share this physical-order reader.")
    void read(final List<Path> files, final Consumer<DiagEvent> consumer, final boolean boundedLines)
    throws IOException {
        Objects.requireNonNull(consumer, "consumer");
        for (final Path file : files) {
            DiagInputLines.read(file, consumer, this, boundedLines);
        }
    }
}
