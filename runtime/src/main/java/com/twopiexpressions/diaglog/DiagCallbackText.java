// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Objects;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Keeps diagnostic text available when application-supplied rendering fails.
 */
@PackageAccess(reason = "The manager and event rendering share the callback policy without exposing a public helper.")
final class DiagCallbackText {
    /**
     * Prevents construction of the text policy.
     */
    private DiagCallbackText() {
    }

    /**
     * Resolves one callback or records a safe reason without calling application-defined exception formatting.
     *
     * <p>Supplied text is used as written; any other object is written as a template argument would be.</p>
     *
     * @param source application producer of the text or object
     *
     * @return supplied text or a non-secret marker
     */
    // Suppliers may also throw checked exceptions through adapters.
    @PackageAccess(reason = "Record rendering and instance attribution need the same handling of text failures.")
    @SuppressWarnings({ "PMD.AvoidCatchingGenericException", "CatchingUnchecked" })
    static String resolve(final Supplier<?> source) {
        try {
            return DiagMessageArguments.text(Objects.requireNonNull(source.get(), "diagnostic callback result"));
        } catch (final Exception failure) {
            return DiagCallbackValues.failureMarker(failure);
        }
    }

    /**
     * Defers name computation and gives every event in a scope the same name, including after a failed callback.
     *
     * @param source original scope-name callback, supplying text or another object
     *
     * @return repeatable supplier shared by the scope lifecycle
     */
    @PackageAccess(reason = "The manager creates one deferred name for the scope coordinate it owns.")
    static Supplier<String> scopeName(final Supplier<?> source) {
        return new DeferredName(Objects.requireNonNull(source, "scope name"));
    }

    /**
     * Memoizes an application scope name independently of the opening and closing records' lifetimes.
     */
    private static final class DeferredName implements Supplier<String> {
        /**
         * Original callback until the first successful or recovered evaluation.
         */
        private @Nullable Supplier<?> source;

        /**
         * Name shared by all records for this scope.
         */
        @SuppressWarnings("PMD.AvoidUsingVolatile") // Publishes the memoized name to readers outside the monitor.
        private volatile @Nullable String name;

        /**
         * Retains the original name source without invoking it.
         *
         * @param source original name callback
         */
        private DeferredName(final Supplier<?> source) {
            this.source = source;
        }

        /**
         * Returns the first observed name, including a marker if retrieving the name failed.
         *
         * @return stable name for this scope
         */
        // Do not retain application references after name computation.
        @Override
        @SuppressWarnings({ "PMD.NullAssignment", "PMD.AvoidSynchronizedStatement" })
        public String get() {
            final String existing = name;
            if (existing != null) return existing;
            synchronized (this) {
                final String resolved = name;
                if (resolved != null) return resolved;
                final Supplier<?> current = Objects.requireNonNull(source, "scope source");
                final String value = resolve(() -> InternalDiagLogManager.requireText(
                    DiagMessageArguments.text(Objects.requireNonNull(current.get(), "scope name")), "scope name"
                ));
                source = null;
                name = value;
                return value;
            }
        }
    }
}
