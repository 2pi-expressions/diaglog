// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.log4j2.Log4jDiagLog;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.function.Consumer;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;
import org.jspecify.annotations.Nullable;

/**
 * Installs a capture wrapper upstream of a real Log4j 2 appender.
 */
@PackageAccess(reason = "The provider contract and load probe share this fixture within their package.")
final class Log4jProviderFixture implements ProviderFixture {
    /**
     * Category shared by native and facade calls.
     */
    private final Logger logger = LogManager.getLogger(CATEGORY);

    /**
     * Active provider configuration in the isolated test JVM.
     */
    private final LoggerContext context = (LoggerContext) LogManager.getContext(false);

    /**
     * Creates an uninstalled fixture for the provider in this JVM.
     */
    @PackageAccess(reason = "Only the qualification contract and benchmark create the provider fixture.")
    Log4jProviderFixture() {
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void install(final DiagProviderCapture capture, final Consumer<Observation> consumer) {
        final Configuration configuration = context.getConfiguration();
        final LoggerConfig root = configuration.getRootLogger();
        root.getAppenders().keySet().forEach(root::removeAppender);
        final Destination destination = new Destination(consumer);
        destination.start();
        final Appender wrapper = Log4jDiagLog.wrap("wrapper", capture, destination);
        wrapper.start();
        root.setLevel(Level.TRACE);
        root.addAppender(wrapper, null, null);
        context.updateLoggers();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void nativeEvent(final String message, @Nullable final Throwable failure) {
        logger.log(failure == null ? Level.INFO : Level.ERROR, message, failure);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void nativeAtLevel(final String level) {
        logger.log(Level.valueOf(level), level);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        context.getConfiguration().getRootLogger().removeAppender("wrapper");
        context.updateLoggers();
    }

    /**
     * Observes events from the provider only after its configured appender path has run.
     */
    private static final class Destination extends AbstractAppender {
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
            super("destination", null, null, /* ignoreExceptions= */ false, Property.EMPTY_ARRAY);
            this.consumer = consumer;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void append(final LogEvent event) {
                final Throwable failure = event.getThrown();
                consumer.accept(new Observation(
                    event.getContextData().toMap(),
                    event.getMessage().getFormattedMessage(),
                    event.getLevel().name(),
                    failure == null ? null : failure.getMessage()
                ));
        }
    }
}
