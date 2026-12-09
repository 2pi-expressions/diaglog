// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.Objects;

/**
 * Process-wide entry point for conventional class-owned diagnostic loggers.
 *
 * <p>Use {@link #initialize(Object, DiagLoggingConfiguration)} during application startup to claim
 * and permanently configure the process manager. If a logger is obtained first, the manager starts with
 * JDK logging and defaults. The owner can subsequently configure that same manager.</p>
 */
public final class DiagLogging {
    /**
     * Prevents construction of the static logging entry point.
     */
    private DiagLogging() {
    }

    /**
     * Returns a lightweight logger categorized by one owning class.
     *
     * <p>The handle can safely be retained in a {@code private static final} field. It resolves the process manager
     * after ensuring process initialization on acquisition.
     *
     * @param owner class owning the logger
     *
     * @return class-category logger sharing the process manager
     */
    public static DiagLogger logger(final Class<?> owner) {
        Objects.requireNonNull(owner, "owner");
        return logger(owner.getName());
    }

    /**
     * Returns a logger for one of a small number of durable heavyweight instances.
     *
     * <p>The instance coordinate is appended to the class category. Do not use ephemeral request, entity, or
     * transaction identifiers here; those belong in diagnostic context so logger-category cardinality remains
     * bounded.
     *
     * @param owner class owning the logger
     * @param instanceReference stable nonblank instance coordinate
     *
     * @return instance-category logger sharing the process manager
     */
    public static DiagLogger logger(final Class<?> owner, final String instanceReference) {
        Objects.requireNonNull(owner, "owner");
        return logger(owner.getName() + '[' + requireText(instanceReference, "instanceReference") + ']');
    }

    /**
     * Creates one logger that resolves the process-wide manager for every submitted record.
     *
     * @param category nonblank stable category
     *
     * @return dynamically configured logger
     */
    private static DiagLogger logger(final String category) {
        return ProcessLogging.current().logger(requireText(category, "category"));
    }

    /**
     * Claims and permanently configures the process manager with the default destination, the JDK's platform logging.
     *
     * @param owner private capability object retained by the application
     * @param configuration buffering and threshold policy
     *
     * @return the single process manager
     *
     * @throws DiagManagerAccessException if the manager belongs to a different owner object
     * @throws DiagAlreadyInitializedException if explicit configuration already completed
     */
    public static DiagLogManager initialize(final Object owner, final DiagLoggingConfiguration configuration) {
        return ProcessLogging.initialize(owner, configuration, null);
    }

    /**
     * Claims and permanently configures the process manager with an application-supplied destination.
     *
     * @param owner private capability object retained by the application
     * @param configuration buffering and threshold policy
     * @param sink selected destination for new operations and unscoped entries
     *
     * @return the single process manager
     *
     * @throws DiagManagerAccessException if the manager belongs to a different owner object
     * @throws DiagAlreadyInitializedException if explicit configuration already completed
     */
    public static DiagLogManager initialize(
        final Object owner, final DiagLoggingConfiguration configuration, final DiagSink sink
    ) {
        return ProcessLogging.initialize(owner, configuration, Objects.requireNonNull(sink, "sink"));
    }

    /**
     * Returns the process manager to its owner, or claims it on the first call if it is unowned.
     *
     * @param owner private capability; comparison uses object identity
     *
     * @return the single process manager, initialized with defaults if necessary
     *
     * @throws DiagManagerAccessException if the manager belongs to another owner object
     */
    public static DiagLogManager manager(final Object owner) {
        return ProcessLogging.manager(owner);
    }

    /**
     * Validates one nonblank logger-coordinate component.
     *
     * @param value proposed text
     * @param subject argument name used in diagnostics
     *
     * @return validated text unchanged
     */
    private static String requireText(final String value, final String subject) {
        final String required = Objects.requireNonNull(value, subject);
        if (required.isBlank()) {
            throw new IllegalArgumentException(subject + " must not be blank");
        }
        return required;
    }
}
