// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagScope;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Writes a native inspection file without changing application log calls.
 */
public final class NativeInspectionExample {
    /**
     * Required destination-path argument count.
     */
    private static final int REQUIRED_ARGUMENTS = 1;

    /**
     * Prevents example construction.
     */
    private NativeInspectionExample() {
        throw new AssertionError("no instances");
    }

    /**
     * Writes one request and nested operation to the path supplied by the caller.
     *
     * @param args one destination path
     *
     * @throws IOException when the destination cannot be written
     */
    @SuppressWarnings({ "try", "PMD.UnusedLocalVariable" }) // The scope variable exists for automatic close only.
    public static void main(final String[] args) throws IOException {
        if (args.length != REQUIRED_ARGUMENTS) {
            throw new IllegalArgumentException("usage: NativeInspectionExample <events.jsonl>");
        }

        // @start region="native-sink"
        final Path destination = Path.of(args[0]);
        try (
            BufferedWriter writer = Files.newBufferedWriter(destination, StandardCharsets.UTF_8);
            JsonLinesDiagSink sink = new JsonLinesDiagSink(writer, "example-runtime", /* closeWriter= */ false)
        ) {
            final DiagLogManager logs = DiagLogManager.create(DiagLoggingConfiguration.defaults(), sink);
            final DiagLogger log = logs.logger(NativeInspectionExample.class);
            try (DiagScope work = log.with("requestId", "request-42").openScope("load sheep")) {
                log.with("entity.name", "Dolly").info("loaded entity");
            }
        }
        // @end
    }
}
