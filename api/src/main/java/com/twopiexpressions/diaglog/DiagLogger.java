// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.Objects;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Lightweight interface-typed category handle for contextual diagnostic logging.
 *
 * <p>The returned object hides its implementation class. Level-specific convenience families are composed as
 * default-method interfaces so this public contract remains navigable without turning one implementation class into
 * an overload container.</p>
 */
public interface DiagLogger extends
    DiagScopes<DiagContext>,
    DiagFinestLogging,
    DiagTraceLogging,
    DiagDebugLogging,
    DiagConfigLogging,
    DiagInfoLogging,
    DiagWarnLogging,
    DiagErrorLogging,
    DiagFatalLogging
{
    /**
     * Returns a lightweight logger categorized by one owning class.
     *
     * <p>Acquisition initializes the process runtime on first use. The handle can be retained in a
     * {@code private static final} field and uses that same manager after explicit setup.</p>
     *
     * @param owner class owning the logger
     *
     * @return class-category logger on the process manager
     */
    static DiagLogger logger(final Class<?> owner) {
        return DiagLogging.logger(owner);
    }

    /**
     * Returns a lightweight logger for one durable, bounded-cardinality instance coordinate.
     *
     * <p>Ephemeral request, entity, transaction or callback coordinates belong in diagnostic context instead.</p>
     *
     * @param owner class owning the logger
     * @param instanceReference stable nonblank instance coordinate
     *
     * @return instance-category logger on the process manager
     */
    static DiagLogger logger(final Class<?> owner, final String instanceReference) {
        return DiagLogging.logger(owner, instanceReference);
    }

    /**
     * Returns the category fixed when this lightweight handle was created.
     *
     * @return stable category used for every record from this handle
     */
    String category();

    /**
     * Returns a logger carrying this handle's context plus one or more key/value pairs.
     *
     * <p>This is an inert immutable builder operation: it writes no record, opens no scope, and changes
     * no thread context. Additional entries alternate between a string key and a value. Values are captured
     * immediately as immutable diagnostic data and may be null.</p>
     *
     * @param key first context key
     * @param value first context value, including null
     * @param additionalEntries alternating additional string keys and values
     *
     * @return new logger with accumulated context and the same category and manager
     *
     * @throws IllegalArgumentException when entries are not complete pairs or a key is not text
     * @throws NullPointerException when a key or the additional-entry array is null
     */
    default DiagLogger with(final String key, @Nullable final Object value, final Object... additionalEntries) {
        Objects.requireNonNull(additionalEntries, "additionalEntries");
        if ((additionalEntries.length & 1) != 0) {
            throw new IllegalArgumentException("additional context entries must be complete key/value pairs");
        }
        DiagContext additions = DiagContext.of(key, value);
        for (int index = 0; index < additionalEntries.length; index += 2) {
            if (!(additionalEntries[index] instanceof String additionalKey)) {
                throw new IllegalArgumentException("additional context keys must be strings");
            }
            additions = additions.with(additionalKey, additionalEntries[index + 1]);
        }
        return withContext(additions);
    }

    /**
     * Returns a logger carrying this handle's context plus one entry whose value is computed only when a destination
     * first reads it.
     *
     * <p>Like {@link #with}, this writes no record, opens no scope, and changes no thread context. The
     * supplier runs at most once, possibly later and on another thread, so it should read only data that does not
     * change; {@link DiagContext#ofLazy(String, Supplier)} describes when it runs. For several entries, call this
     * method once for each.</p>
     *
     * @param key context key
     * @param value supplier of the entry's value
     *
     * @return new logger with accumulated context and the same category and manager
     *
     * @throws IllegalArgumentException when the key is blank, reserved or unsafe
     * @throws NullPointerException when the key or the supplier is null
     */
    default DiagLogger withLazy(final String key, final Supplier<?> value) {
        return withContext(DiagContext.ofLazy(key, value));
    }

    /**
     * Returns a logger with additional already-captured context.
     *
     * @param additions immutable values that replace any same-named local entries
     *
     * @return logger with the combined context
     */
    DiagLogger withContext(DiagContext additions);

}
