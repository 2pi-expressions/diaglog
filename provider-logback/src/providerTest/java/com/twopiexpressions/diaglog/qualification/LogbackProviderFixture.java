// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.Appender;
import ch.qos.logback.core.UnsynchronizedAppenderBase;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.logback.LogbackDiagLog;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * Uses Logback's normal logger and appender dispatch in an isolated JVM.
 */
@PackageAccess(reason = "The provider contract and load probe share this fixture within their package.")
final class LogbackProviderFixture implements ProviderFixture {
    /**
     * Context of the real provider loaded by SLF4J.
     */
    private final LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();

    /**
     * Category shared by direct and facade calls.
     */
    private final Logger logger = context.getLogger(CATEGORY);

    /**
     * Creates an uninstalled fixture for the provider in this JVM.
     */
    @PackageAccess(reason = "Only the qualification contract and benchmark create the provider fixture.")
    LogbackProviderFixture() {
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void install(final DiagProviderCapture capture, final Consumer<Observation> consumer) {
        context.reset();
        final Destination destination = new Destination(consumer);
        destination.setContext(context);
        destination.start();
        final Appender<ILoggingEvent> wrapper = LogbackDiagLog.wrap("wrapper", capture, destination);
        wrapper.start();
        final Logger root = context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        root.setLevel(Level.TRACE);
        root.addAppender(wrapper);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void nativeEvent(final String message, @Nullable final Throwable failure) {
        if (failure == null) {
            logger.info(message);
        } else {
            logger.error(message, failure);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void nativeAtLevel(final String level) {
        switch (Level.valueOf(level).toInt()) {
            case Level.TRACE_INT -> logger.trace(level);
            case Level.DEBUG_INT -> logger.debug(level);
            case Level.INFO_INT -> logger.info(level);
            case Level.WARN_INT -> logger.warn(level);
            case Level.ERROR_INT -> logger.error(level);
            default -> throw new IllegalArgumentException("unsupported test level: " + level);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        context.reset();
    }

    /**
     * Observes events from the provider only after its configured appender path has run.
     */
    private static final class Destination extends UnsynchronizedAppenderBase<ILoggingEvent> {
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
        protected void append(final ILoggingEvent event) {
                final IThrowableProxy failure = event.getThrowableProxy();
                consumer.accept(new Observation(
                    event.getMDCPropertyMap(),
                    event.getFormattedMessage(),
                    event.getLevel().toString(),
                    failure == null ? null : failure.getMessage()
                ));
        }
    }
}
