// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.jul.JulDiagLog;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.function.Consumer;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.jspecify.annotations.Nullable;

/**
 * Configures the real JUL logger and delegates observations through its handler API.
 */
@PackageAccess(reason = "The provider contract and load probe share this fixture within their package.")
final class JulProviderFixture implements ProviderFixture {
    /**
     * Category shared by the native and facade calls in the contract.
     */
    private final Logger logger = Logger.getLogger(CATEGORY);

    /**
     * Registered handler, when installed.
     */
    private @Nullable Handler wrapper;

    /**
     * Creates an uninstalled fixture for the provider in this JVM.
     */
    @PackageAccess(reason = "Only the qualification contract and benchmark create the provider fixture.")
    JulProviderFixture() {
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void install(final DiagProviderCapture capture, final Consumer<Observation> consumer) {
        final Destination destination = new Destination(consumer);
        final Handler selected = JulDiagLog.wrap(capture, destination);

        // DiagLog topology uses separate categories, so wire the provider's root logger in this isolated JVM.
        final Logger root = Logger.getLogger("");
        for (final Handler existing : root.getHandlers()) root.removeHandler(existing);
        root.setLevel(Level.ALL);
        logger.setLevel(Level.ALL);
        root.addHandler(selected);
        wrapper = selected;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void nativeEvent(final String message, @Nullable final Throwable failure) {
        logger.log(failure == null ? Level.INFO : Level.SEVERE, message, failure);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void nativeAtLevel(final String level) {
        logger.log(Level.parse(level), level);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        if (wrapper != null) Logger.getLogger("").removeHandler(wrapper);
    }

    /**
     * Observes events from the provider only after its configured appender path has run.
     */
    private static final class Destination extends Handler {
        /**
         * Observation boundary chosen by the test or benchmark.
         */
        private final Consumer<Observation> consumer;

        /**
         * Creates a destination that captures the provider-delivered representation.
         *
         * @param consumer observer called for each downstream event
         */
        private Destination(final Consumer<Observation> consumer) {
            super();
            this.consumer = consumer;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void publish(final LogRecord event) {
                final Throwable failure = event.getThrown();
                consumer.accept(new Observation(
                    JulDiagLog.fields(event),
                    event.getMessage(),
                    event.getLevel().getName(),
                    failure == null ? null : failure.getMessage()
                ));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void flush() {
                // The test destination is synchronous.
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() {
                // No resource was opened.
        }
    }
}
