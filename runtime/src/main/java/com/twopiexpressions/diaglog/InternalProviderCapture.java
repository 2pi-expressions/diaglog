// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Resolves provider events against the manager that owns the active runtime.
 */
@PackageAccess(reason = "The public capture factory constructs this implementation without exporting its class.")
final class InternalProviderCapture implements DiagProviderCapture {
    /**
     * Resolves the active operation and assigns original-event coordinates.
     */
    private final InternalDiagLogManager manager;

    /**
     * Binds one provider enrichment hook to one manager.
     *
     * @param manager owner of the provider's sequence space
     */
    @PackageAccess(reason = "The capture interface factory owns construction and keeps the implementation hidden.")
    InternalProviderCapture(final InternalDiagLogManager manager) {
        this.manager = manager;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Map<String, String> capture(
        final String category,
        final DiagLevel level,
        final Instant timestamp,
        final Consumer<DiagRecord> beforeNative
    ) {
        return selected(captureRecord(category, level, timestamp, beforeNative, () -> "", null));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DiagRecord captureRecord(
        final String category,
        final DiagLevel level,
        final Instant timestamp,
        final Consumer<DiagRecord> beforeNative,
        final Supplier<String> message,
        @Nullable final Throwable failure
    ) {
        final DiagRecord forwarded = ProviderForwarding.record(category);
        return (
            forwarded == null
            ? manager.observeProvider(category, level, timestamp, beforeNative, message, failure) : forwarded
        );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Map<String, String> selected(final DiagRecord record) {
        return metadata(record, manager.runtimeId());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public @Nullable String forwardedText(final String category) {
        final DiagRecord record = ProviderForwarding.record(category);
        return record == null ? null : DiagProviderCapture.lineText(record.message());
    }

    /**
     * Projects known topology after values so application context cannot replace the actual coordinates.
     *
     * @param event event with request and source information
     * @param runtimeId stable identity of this sequence space
     *
     * @return immutable provider metadata
     */
    @SuppressWarnings("PMD.UseConcurrentHashMap") // The local map is never shared until it is frozen.
    private static Map<String, String> metadata(final DiagRecord event, final String runtimeId) {
        final Map<String, String> fields = new LinkedHashMap<>();
        event.context().values().forEach(
            (key, value) -> fields.put(key, DiagProviderCapture.lineText(value.toLogString()))
        );
        fields.put(DiagFields.RUNTIME, runtimeId);
        fields.put(DiagFields.TIMESTAMP, event.timestamp().toString());
        fields.put(DiagFields.SEQUENCE, Long.toString(event.sequence()));
        fields.put(DiagFields.LEVEL, event.level().name());
        fields.put(DiagFields.KIND, event.kind().name());
        fields.put(DiagFields.THREAD, Long.toString(event.threadId()));
        final StackTraceElement callSite = event.callSite();
        if (callSite != null) fields.put(DiagFields.CALL_SITE, callSite.toString());
        putCoordinate(fields, DiagFields.REQUEST, event.requestSequence());
        putCoordinate(fields, DiagFields.SCOPE, event.scopeSequence());
        putCoordinate(fields, DiagFields.OUTER_SCOPE, event.outerScopeSequence());
        return Collections.unmodifiableMap(fields);
    }

    /**
     * Omits absent topology coordinates.
     *
     * @param fields mutable metadata being assembled
     * @param key provider context key
     * @param value coordinate with zero representing absence
     */
    private static void putCoordinate(final Map<String, String> fields, final String key, final long value) {
        if (value != 0) {
            fields.put(key, Long.toString(value));
        }
    }
}
