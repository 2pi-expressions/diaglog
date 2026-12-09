// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

/**
 * Supplies a detached, purpose-built diagnostic snapshot at the logging call.
 *
 * <p>DiagLog calls {@link #snapshotForLogging()} synchronously before a context value or deferred message can be
 * buffered. Detachment can freeze mutable state, remove fields irrelevant to diagnostics, reduce the retained memory
 * footprint, sever references that should not remain reachable, and enforce a secret-aware representation. The
 * returned {@link Loggable} must no longer observe later source mutation or retain source references that
 * could affect the running system adversely.</p>
 *
 * <p>An immutable object can implement {@link Loggable} directly when its writer already supplies the right
 * bounded representation. It can instead implement this interface when a separate smaller or more isolated
 * representation is desirable.</p>
 *
 * <p>When an object implements both this interface and {@link Loggable}, DiagLog uses this snapshot contract.
 * That ordering prevents a mutable object's direct writer from accidentally observing delivery-time state.
 * {@link OmittedLoggable} takes precedence over both.</p>
 */
@FunctionalInterface
public interface LoggableSnapshotSource {
    /**
     * Captures the source's current bounded, secret-aware diagnostic representation.
     *
     * <p>The returned object may expose structured fields through
     * {@link Loggable#writeLogValue(DiagValueWriter)}, but must not retain mutable source state that can change
     * after this method returns. It should retain only information and references required for diagnostic output.</p>
     *
     * @return non-null detached value controlling its diagnostic representation
     */
    Loggable snapshotForLogging();
}
