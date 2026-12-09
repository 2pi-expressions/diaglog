// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.time.Clock;

/**
 * Fixed runtime bootstrap, initialized by name from the API's class loader.
 */
@PackageAccess(reason = "The API loads this fixed entry point and registration does not need a public runtime type.")
@SuppressWarnings("PMD.MissingStaticMethodInNonInstantiatableClass") // The JVM initializer creates the sole instance.
final class RuntimeProvider implements DiagRuntimeProvider {
    static {
        register();
    }

    /**
     * Registers the instance when the API loads this class.
     */
    private static void register() {
        RuntimeRegistration.useTemporarily(new RuntimeProvider());
    }

    /**
     * Creates the singleton only when process-level logging is needed.
     */
    private static final class ProcessManagerHolder {
        /**
         * Default manager whose identity and sequence survive explicit configuration.
         */
        private static final InternalDiagLogManager MANAGER = new InternalDiagLogManager(
            DiagLoggingConfiguration.defaults(), PlatformDiagSink.INSTANCE, Clock.systemUTC()
        );

        /**
         * Keeps the lazy holder limited to class initialization.
         */
        private ProcessManagerHolder() {
        }
    }

    /**
     * Restricts construction to the fixed bootstrap.
     */
    private RuntimeProvider() {
    }

    /**
     * Returns the process manager through the interface consumed by the API.
     *
     * @return stable process manager
     */
    @Override
    public DiagLogManager process() {
        return ProcessManagerHolder.MANAGER;
    }

    /**
     * Supplies the built-in destination, the JDK's platform logging.
     *
     * @return shared fallback sink
     */
    @Override
    public DiagSink defaultSink() {
        return PlatformDiagSink.INSTANCE;
    }

    /**
     * Seals selection, then publishes new settings on the same manager.
     *
     * @param configuration policy for new operations
     * @param sink destination for new operations
     */
    @Override
    public void configure(final DiagLoggingConfiguration configuration, final DiagSink sink) {
        RuntimeRegistration.use(this);
        ProcessManagerHolder.MANAGER.configure(configuration, sink);
    }

    /**
     * Reports startup transitions directly to the process destination.
     *
     * @param message description of the transition
     * @param sink destination selected by this transition
     */
    @Override
    public void emitStartupWarning(final String message, final DiagSink sink) {
        ProcessManagerHolder.MANAGER.startupWarning(message, sink);
    }

    /**
     * Marks the record that a destination is writing through a logging library, for capture wrappers.
     *
     * @param record the record being written
     * @param emission the call into the logging library
     */
    @Override
    public void forward(final DiagRecord record, final Runnable emission) {
        ProviderForwarding.write(record, emission);
    }

    /**
     * Creates a private sequence space for an explicitly isolated application use.
     *
     * @param configuration buffer settings
     * @param sink record destination
     * @param clock original event clock
     *
     * @return independent manager
     */
    @Override
    public DiagLogManager create(final DiagLoggingConfiguration configuration, final DiagSink sink, final Clock clock) {
        return new InternalDiagLogManager(configuration, sink, clock);
    }
}
