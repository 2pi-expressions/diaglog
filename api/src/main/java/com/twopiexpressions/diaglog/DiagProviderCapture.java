// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Provides synchronous logging-framework adapters with the coordinates and scope context of a native event.
 *
 * <p>Install one interception point before queues or dispatch to multiple destinations. Capture on the producer
 * thread. Continue delivering through the provider so that it retains ownership of layouts and destinations.</p>
 */
public interface DiagProviderCapture {
    /**
     * Creates a capture hook for one explicitly configured manager.
     *
     * @param manager manager used by the application's diagnostic logger
     *
     * @return capture hook for that manager
     */
    static DiagProviderCapture using(final DiagLogManager manager) {
        return Objects.requireNonNull(manager, "manager").providerCapture();
    }

    /**
     * Captures provider metadata. A direct provider failure may flush DiagLog history before this method returns.
     * A record already forwarded by DiagLog reuses its original coordinates.
     *
     * @param category nonblank provider logger category
     * @param level native severity mapped to the DiagLog scale
     * @param timestamp event time assigned by the provider
     * @param beforeNative writes a selected prerequisite directly to the delegate, without logging it again
     *
     * @return immutable metadata for the provider's structured context
     */
    Map<String, String> capture(
        String category, DiagLevel level, Instant timestamp, Consumer<DiagRecord> beforeNative
    );

    /**
     * Captures a typed event for a provider destination that formats the original diagnostic record. For a
     * forwarded event, the original record supplies its own message, failure and context instead.
     *
     * @param category nonblank provider logger category
     * @param level native severity mapped to the DiagLog scale
     * @param timestamp original provider occurrence time
     * @param beforeNative writes selected prerequisites to the provider destination
     * @param message native message renderer, used only for a direct provider event
     * @param failure native failure, if present
     *
     * @return original or newly captured structured event
     *
     * @throws UnsupportedOperationException if the capture implementation only supports text-projected metadata
     */
    default DiagRecord captureRecord(
        final String category,
        final DiagLevel level,
        final Instant timestamp,
        final Consumer<DiagRecord> beforeNative,
        final Supplier<String> message,
        @Nullable final Throwable failure
    ) {
        throw new UnsupportedOperationException("use DiagProviderCapture.using(manager) for typed capture");
    }

    /**
     * Projects an already selected record for direct delivery by the provider delegate.
     *
     * @param record prerequisite selected before the native event
     *
     * @return immutable provider metadata
     */
    Map<String, String> selected(DiagRecord record);

    /**
     * Returns the original text of a record that DiagLog forwarded, for logging libraries that write an event's
     * key-value pairs into its message.
     *
     * @param category provider logger category
     *
     * @return one-line application message when forwarded by DiagLog, or null for a provider-native event
     */
    @Nullable String forwardedText(String category);

    /**
     * Escapes untrusted data for the message column of a single-line provider layout.
     *
     * @param text logical diagnostic text
     *
     * @return text with line-breaking and display control characters escaped
     */
    static String lineText(final String text) {
        return DiagLogText.escape(text);
    }
}
