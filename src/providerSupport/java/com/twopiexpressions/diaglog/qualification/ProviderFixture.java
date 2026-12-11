// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import com.twopiexpressions.diaglog.slf4j.Slf4jDiagLog;
import java.util.Map;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Starts one real provider in the calling JVM.
 */
public interface ProviderFixture extends AutoCloseable {
    /**
     * Shared category used through both library and native emission paths.
     */
    String CATEGORY = "diaglog.qualification";

    /**
     * Creates an application manager using the provider selected for this fixture.
     *
     * @param configuration immutable runtime policy
     *
     * @return manager that routes to the fixture's underlying provider
     */
    default DiagLogManager manager(final DiagLoggingConfiguration configuration) {
        return DiagLogManager.create(configuration, Slf4jDiagLog.sink());
    }

    /**
     * Registers one wrapper and one appender/handler on the provider.
     *
     * @param capture DiagLog producer hook
     * @param consumer observation point installed as the native destination
     */
    void install(DiagProviderCapture capture, Consumer<Observation> consumer);

    /**
     * Emits one event through the provider API so the configured adapter can enrich it during dispatch.
     *
     * @param message message supplied to the native API
     * @param failure optional failure; activates native error severity when set
     */
    void nativeEvent(String message, @Nullable Throwable failure);

    /**
     * Emits one event at a named concrete provider level.
     *
     * @param level standard level name in this provider
     */
    void nativeAtLevel(String level);

    /**
     * Removes the test provider configuration.
     */
    @Override
    void close();

    /**
     * Captures the representation received after normal provider dispatch.
     */
    final class Observation {
        /**
         * Frozen metadata captured from the native event.
         */
        private final Map<String, String> capturedFields;

        /**
         * Provider-rendered text, without the throwable.
         */
        private final String renderedText;

        /**
         * Message on the separate native throwable representation, when supplied.
         */
        private final @Nullable String exceptionText;

        /**
         * Level received by the actual provider destination.
         */
        private final String deliveredLevel;

        /**
         * Detaches one observation from provider-owned storage.
         *
         * @param fields captured context and coordinates
         * @param message provider's formatted message
         * @param level provider severity after any projection
         * @param failureMessage optional exception message
         */
        public Observation(
            final Map<String, String> fields,
            final String message,
            final String level,
            @Nullable
            final String failureMessage
        ) {
            this.capturedFields = Map.copyOf(fields);
            this.renderedText = message;
            this.exceptionText = failureMessage;
            deliveredLevel = level;
        }

        /**
         * Returns immutable provider fields.
         *
         * @return detached snapshot
         */
        public Map<String, String> fields() {
            return capturedFields;
        }

        /**
         * Returns the message from the native event.
         *
         * @return provider message text
         */
        public String message() {
            return renderedText;
        }

        /**
         * Returns the level carried by the provider event.
         *
         * @return provider's event level name
         */
        public String nativeLevel() {
            return deliveredLevel;
        }

        /**
         * Returns the optional failure text observed independently of the event message.
         *
         * @return associated exception message, if any
         */
        public @Nullable String failureMessage() {
            return exceptionText;
        }
    }
}
