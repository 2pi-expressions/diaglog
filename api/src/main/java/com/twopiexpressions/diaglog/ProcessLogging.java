// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import org.jspecify.annotations.Nullable;

/**
 * Coordinates automatic initialization and ownership of the single application-wide manager.
 */
@PackageAccess(reason = "The public facade and logger handles share process control without exposing its state.")
final class ProcessLogging {
    /**
     * Category for initialization and ownership diagnostics.
     */
    private static final String CATEGORY = "diaglog.initialization";

    /**
     * Serializes initial publication, owner claims and explicit configuration.
     */
    private static final ReentrantLock LOCK = new ReentrantLock();

    /**
     * Fast-path singleton access after first use or explicit initialization.
     */
    private static final AtomicReference<DiagLogManager> PROCESS_MANAGER = new AtomicReference<>();

    /**
     * Capability to retrieve and configure the process manager. Guarded by {@link #LOCK}.
     */
    @SuppressWarnings("NonFinalStaticField") // Ownership is claimed under LOCK.
    private static @Nullable Object owner;

    /**
     * Whether explicit configuration completed. Guarded by {@link #LOCK}.
     */
    @SuppressWarnings("NonFinalStaticField") // Set once under LOCK.
    private static boolean configured;

    /**
     * Prevents creation of competing process controllers.
     */
    private ProcessLogging() {
    }

    /**
     * Resolves the process manager for logging without exposing its control interface to callers.
     *
     * @return initialized process manager
     */
    @PackageAccess(reason = "Logger handles need ordinary logging without returning the control interface.")
    static DiagLogManager current() {
        final DiagLogManager existing = PROCESS_MANAGER.get();
        if (existing != null) {
            return existing;
        }

        final DiagRuntimeProvider runtime = RuntimeRegistration.provider();
        final DiagLogManager initialized;
        LOCK.lock();
        try {
            final DiagLogManager selected = PROCESS_MANAGER.get();
            if (selected != null) {
                return selected;
            }
            initialized = runtime.process();
            PROCESS_MANAGER.set(initialized);
        } finally {
            LOCK.unlock();
        }
        runtime.emitStartupWarning(
            "DiagLog initialized automatically with JDK logging and default buffering", runtime.defaultSink()
        );
        return initialized;
    }

    /**
     * Checks or claims the manager using object identity before exposing the control interface.
     *
     * @param token private object retained by the application's composition root
     *
     * @return the single process manager
     *
     * @throws DiagManagerAccessException when someone else already owns the manager
     */
    @PackageAccess(
        reason = "The public facade delegates ownership checks without giving applications access to the controller."
    )
    static DiagLogManager manager(final Object token) {
        final Object required = Objects.requireNonNull(token, "owner");
        final DiagLogManager selected = current();
        try {
            LOCK.lock();
            try {
                checkOwner(required);
                owner = required;
                return selected;
            } finally {
                LOCK.unlock();
            }
        } catch (final DiagManagerAccessException refusal) {
            reportRefusal(refusal);
            throw refusal;
        }
    }

    /**
     * Applies explicit settings once without replacing the singleton or invalidating existing loggers.
     *
     * @param token owner capability
     * @param configuration selected buffering and delivery levels
     * @param sink selected destination, or null to keep JDK delivery
     *
     * @return singleton process manager
     */
    @PackageAccess(reason = "The initialization facade delegates the atomic transition to the process controller.")
    static DiagLogManager initialize(
        final Object token, final DiagLoggingConfiguration configuration, @Nullable final DiagSink sink
    ) {
        final Object required = Objects.requireNonNull(token, "owner");
        Objects.requireNonNull(configuration, "configuration");
        final DiagRuntimeProvider runtime = RuntimeRegistration.provider();
        final DiagLogManager initialized;
        final boolean late;
        final DiagSink selectedSink;
        try {
            LOCK.lock();
            try {
                checkOwner(required);
                if (configured) {
                    throw new DiagAlreadyInitializedException();
                }
                late = PROCESS_MANAGER.get() != null;
                initialized = runtime.process();
                selectedSink = sink == null ? runtime.defaultSink() : sink;
                runtime.configure(configuration, selectedSink);
                owner = required;
                configured = true;
                PROCESS_MANAGER.set(initialized);
            } finally {
                LOCK.unlock();
            }
        } catch (final DiagManagerAccessException refusal) {
            reportRefusal(refusal);
            throw refusal;
        }
        if (late) {
            runtime.emitStartupWarning(
                "DiagLog applied explicit configuration after automatic initialization", selectedSink
            );
        }
        return initialized;
    }

    /**
     * Refuses mismatches without calling any method on the presented token.
     *
     * @param token candidate capability
     */
    // An owner capability must be the original object.
    @SuppressWarnings({ "ReferenceEquality", "PMD.CompareObjectsWithEquals" })
    private static void checkOwner(final Object token) {
        if (owner != null && owner != token) {
            throw new DiagManagerAccessException();
        }
    }

    /**
     * Reports denied control access after releasing the lock. Tokens are never sent to the audit destination.
     *
     * <p>The report goes through the JDK's platform logging, {@link System.Logger}, since the refused caller cannot
     * use the process manager. Whatever logging the application uses for the platform logging receives it.</p>
     *
     * @param refusal exception returned to the caller
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private static void reportRefusal(final DiagManagerAccessException refusal) {
        try {
            final System.Logger audit = System.getLogger(CATEGORY);
            if (audit.isLoggable(System.Logger.Level.ERROR)) {
                audit.log(System.Logger.Level.ERROR, "Refused DiagLog process manager access", refusal);
            }
        } catch (final RuntimeException auditFailure) {
            // A logging handler failure cannot take precedence over the access refusal.
            refusal.addSuppressed(auditFailure);
        }
    }
}
