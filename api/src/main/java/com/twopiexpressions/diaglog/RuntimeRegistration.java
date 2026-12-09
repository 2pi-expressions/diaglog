// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Selects DiagLog's runtime through a single packaged entry point and one-way registration.
 */
@PackageAccess(reason = "The runtime bootstrap and API factories share registration without a public setter.")
final class RuntimeRegistration {
    /**
     * Active implementation, published before runtime access can proceed.
     */
    private static final AtomicReference<DiagRuntimeProvider> IMPLEMENTATION = new AtomicReference<>();

    /**
     * Serializes registering and sealing the implementation. Never held while loading the bootstrap class.
     */
    private static final ReentrantLock REGISTRATION = new ReentrantLock();

    /**
     * Irreversible lock on registration, guarded by {@link #REGISTRATION}.
     */
    @SuppressWarnings("NonFinalStaticField") // Transitioned once under the registration monitor.
    private static boolean permanent;

    /**
     * Prevents instantiation of the process-wide registry.
     */
    private RuntimeRegistration() {
    }

    /**
     * Installs a replaceable implementation. The packaged bootstrap and DiagLog's own tests use this path.
     *
     * @param runtime implementation trusted by this package
     *
     * @throws DiagAlreadyInitializedException when a permanent runtime was selected
     */
    @PackageAccess(reason = "The packaged runtime and owned tests must register from the same package.")
    static void useTemporarily(final DiagRuntimeProvider runtime) {
        install(runtime, /* seal= */ false);
    }

    /**
     * Installs and seals the implementation in the same monitor transition.
     *
     * @param runtime implementation trusted by this package
     *
     * @throws DiagAlreadyInitializedException when a permanent runtime was selected
     */
    @PackageAccess(reason = "Only the packaged runtime seals registration after applying the owner's settings.")
    static void use(final DiagRuntimeProvider runtime) {
        install(runtime, /* seal= */ true);
    }

    /**
     * Performs the registration transition under the registration lock.
     *
     * @param runtime implementation to publish
     * @param seal whether to prevent all future registration
     */
    private static void install(final DiagRuntimeProvider runtime, final boolean seal) {
        REGISTRATION.lock();
        try {
            if (permanent) {
                throw new DiagAlreadyInitializedException();
            }
            IMPLEMENTATION.set(Objects.requireNonNull(runtime, "runtime"));
            permanent = seal;
        } finally {
            REGISTRATION.unlock();
        }
    }

    /**
     * Reads the registered implementation or initializes the one fixed runtime class using this API's loader.
     *
     * @return registered implementation
     *
     * @throws IllegalStateException if the runtime artifact is missing
     */
    @PackageAccess(
        reason = "Runtime factories need the implementation while the application only sees interface handles."
    )
    static DiagRuntimeProvider provider() {
        final DiagRuntimeProvider selected = IMPLEMENTATION.get();
        if (selected != null) {
            return selected;
        }
        try {
            // No context class loader, service-provider enumeration, or configurable implementation name.
            Class.forName("com.twopiexpressions.diaglog.RuntimeProvider");
        } catch (final ClassNotFoundException failure) {
            throw new IllegalStateException(
                "DiagLog runtime is missing. Add com.2pi-expressions:diaglog-runtime to the runtime classpath.",
                failure
            );
        }
        return Objects.requireNonNull(IMPLEMENTATION.get(), "DiagLog bootstrap did not register its runtime");
    }
}
