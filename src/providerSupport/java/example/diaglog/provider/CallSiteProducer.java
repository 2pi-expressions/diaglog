// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package example.diaglog.provider;

import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.qualification.ProviderFixture;

/**
 * Supplies application frames outside the infrastructure package filters.
 */
public final class CallSiteProducer {
    /**
     * Prevents construction of the producer namespace.
     */
    private CallSiteProducer() {
    }

    /**
     * Submits a deferred event using the ordinary convenience API.
     *
     * @param logger DiagLog application logger
     */
    public static void writeDiagLog(final DiagLogger logger) {
        logger.debug("from DiagLog");
    }

    /**
     * Submits one immediately selected application event.
     *
     * @param logger DiagLog application logger
     */
    public static void writeImmediate(final DiagLogger logger) {
        logger.info("selected");
    }

    /**
     * Submits the same immediate benchmark message at the provider API.
     *
     * @param provider installed provider
     */
    public static void writeImmediate(final ProviderFixture provider) {
        provider.nativeEvent("selected", null);
    }

    /**
     * Emits directly through the selected provider, including its configured delegate.
     *
     * @param provider installed provider
     */
    public static void writeProvider(final ProviderFixture provider) {
        Interceptor$$SpringCGLIB$$Fixture.forward(provider);
    }

    /**
     * Supplies the binary-name shape introduced by Spring's class-based interception.
     */
    @SuppressWarnings("PMD.AvoidDollarSigns") // Matches the binary names generated for class-based proxies.
    private static final class Interceptor$$SpringCGLIB$$Fixture {
        /**
         * Prevents construction of the interceptor fixture.
         */
        private Interceptor$$SpringCGLIB$$Fixture() {
        }

        /**
         * Adds a framework-shaped frame between application code and the provider.
         *
         * @param provider installed provider
         */
        private static void forward(final ProviderFixture provider) {
            provider.nativeEvent("from provider", null);
        }
    }
}
