// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.tinylog;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import org.tinylog.writers.Writer;

/**
 * Connects producer-thread TinyLog events and DiagLog records to a caller-owned TinyLog writer.
 */
public final class TinylogDiagLog {
    /**
     * Prevents instances of the adapter factory namespace.
     */
    private TinylogDiagLog() {
    }

    /**
     * Creates a manager that writes selected records directly to the configured TinyLog destination.
     *
     * @param configuration DiagLog retention and call-site policy
     * @param destination real provider writer responsible for layout and destination lifecycle
     *
     * @return manager ready to accept DiagLog events
     */
    public static DiagLogManager manager(final DiagLoggingConfiguration configuration, final Writer destination) {
        Objects.requireNonNull(destination, "destination");
        final AtomicReference<CaptureWriter> capture = new AtomicReference<>();
        final DiagLogManager manager = DiagLogManager.create(
            configuration,
            record -> {
                Objects.requireNonNull(capture.get(), "writer").writeSelected(record);
            }
        );
        capture.set(new CaptureWriter(manager.providerCapture(), destination));
        return manager;
    }

    /**
     * Wraps a writer that TinyLog invokes synchronously on the producer thread.
     *
     * @param capture capture belonging to the same manager as the application's DiagLog loggers
     * @param delegate writer that retains control over formatting and output
     *
     * @return provider writer that adds native event coordinates and replays prerequisites before errors
     */
    public static Writer wrap(final DiagProviderCapture capture, final Writer delegate) {
        return new CaptureWriter(capture, delegate);
    }
}
