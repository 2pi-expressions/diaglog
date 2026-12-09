// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.jcl.JclDiagLog;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.function.Consumer;
import org.apache.commons.logging.Log;
import org.jspecify.annotations.Nullable;

/**
 * Routes real Commons Logging calls through the selected SLF4J and JUL backend.
 */
@PackageAccess(reason = "The Commons Logging provider suite and benchmark share one provider fixture.")
final class JclProviderFixture implements ProviderFixture {
    /**
     * Real Commons Logging entry point.
     */
    private final Log log = JclDiagLog.usingSlf4j().getInstance(CATEGORY);

    /**
     * Collects provider output through the backend's normal wrapper.
     */
    private final JulProviderFixture backend = new JulProviderFixture();

    /**
     * Opens a fixture after selecting the backend for this JVM.
     */
    @PackageAccess(reason = "The test and benchmark own installation of their provider fixture.")
    JclProviderFixture() {
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void install(final DiagProviderCapture capture, final Consumer<Observation> consumer) {
        backend.install(capture, consumer);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void nativeEvent(final String message, @Nullable final Throwable failure) {
        if (failure == null) {
            log.info(message);
        } else {
            log.error(message, failure);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void nativeAtLevel(final String level) {
        switch (level) {
            case "TRACE" -> log.trace(level);
            case "DEBUG" -> log.debug(level);
            case "INFO" -> log.info(level);
            case "WARN" -> log.warn(level);
            case "ERROR" -> log.error(level);
            case "FATAL" -> log.fatal(level);
            default -> throw new IllegalArgumentException(level);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        backend.close();
    }
}
