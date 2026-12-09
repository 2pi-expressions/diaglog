// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.tinylog.TinylogDiagLog;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.tinylog.Logger;
import org.tinylog.configuration.Configuration;
import org.tinylog.core.LogEntry;
import org.tinylog.core.LogEntryValue;
import org.tinylog.writers.Writer;

/**
 * Exercises TinyLog's normal static logger, producer-thread writer and native event representation.
 */
@PackageAccess(reason = "The provider contract and benchmark create independent TinyLog fixtures.")
final class TinylogProviderFixture implements ProviderFixture {
    /**
     * Downstream observer shared across the native and DiagLog delivery paths.
     */
    private final Destination destination = new Destination();

    /**
     * Creates an uninstalled provider fixture.
     */
    @PackageAccess(reason = "Only the test and benchmark setup create the configured fixture.")
    TinylogProviderFixture() {
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DiagLogManager manager(final DiagLoggingConfiguration configuration) {
        return TinylogDiagLog.manager(configuration, destination);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void install(final DiagProviderCapture capture, final Consumer<Observation> consumer) {
        destination.consumer.set(consumer);
        TinylogTestWriter.install(TinylogDiagLog.wrap(capture, destination));
        if (!Configuration.isFrozen()) {
            Configuration.replace(Map.of(
                "writer",        TinylogTestWriter.class.getName(),
                "level",         "trace",
                "writingthread", "false",
                "autoshutdown",  "false"
            ));
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void nativeEvent(final String message, @Nullable final Throwable failure) {
        if (failure == null) {
            Logger.tag(CATEGORY).info(message);
        } else {
            Logger.tag(CATEGORY).error(failure, message);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void nativeAtLevel(final String level) {
        switch (level) {
            case "TRACE" -> Logger.tag(CATEGORY).trace(level);
            case "DEBUG" -> Logger.tag(CATEGORY).debug(level);
            case "INFO" -> Logger.tag(CATEGORY).info(level);
            case "WARN" -> Logger.tag(CATEGORY).warn(level);
            case "ERROR" -> Logger.tag(CATEGORY).error(level);
            default -> throw new IllegalArgumentException(level);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        destination.consumer.set(ignored -> { /* No destination is attached outside an active test. */ });
    }

    /**
     * Observes complete entries after TinyLog has sent them through the configured writer.
     */
    private static final class Destination implements Writer {
        /**
         * Accepts the immutable observations for this test.
         */
        private final AtomicReference<Consumer<Observation>> consumer = new AtomicReference<>(
            ignored -> { /* No destination is attached outside an active test. */ }
        );

        /**
         * Prepares a destination for one fixture.
         */
        private Destination() {
        }

        /**
         * Asks the provider for the native message and throwable required by the shared oracle.
         *
         * @return required TinyLog values
         */
        @Override
        public Set<LogEntryValue> getRequiredLogEntryValues() {
            return Set.of(LogEntryValue.CONTEXT, LogEntryValue.MESSAGE, LogEntryValue.EXCEPTION);
        }

        /**
         * Copies the destination-visible native event.
         *
         * @param entry event delivered by TinyLog or the adapter
         */
        @Override
        public void write(final LogEntry entry) {
            final Throwable failure = entry.getException();
            consumer.get().accept(new Observation(
                entry.getContext(),
                entry.getMessage(),
                entry.getLevel().name(),
                failure == null ? null : failure.getMessage()
            ));
        }

        /**
         * In-memory observations are available immediately.
         */
        @Override
        public void flush() {
        }

        /**
         * No native resources are owned by this observer.
         */
        @Override
        public void close() {
        }
    }
}
