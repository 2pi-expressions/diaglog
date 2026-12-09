// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.time.Clock;

/**
 * Internal bootstrap contract shared by the API and the runtime artifact.
 */
@PackageAccess(reason = "The runtime JAR implements this contract without exposing runtime control to clients.")
interface DiagRuntimeProvider {
    /**
     * Returns the lazily allocated process manager.
     *
     * @return singleton manager in this API class loader
     */
    DiagLogManager process();

    /**
     * Supplies the default destination, the JDK's platform logging, without selecting a logging library.
     *
     * @return default destination
     */
    DiagSink defaultSink();

    /**
     * Applies the owner's permanent configuration to the existing process manager.
     *
     * @param configuration buffering and threshold policy
     * @param sink selected destination
     */
    void configure(DiagLoggingConfiguration configuration, DiagSink sink);

    /**
     * Writes a startup warning directly to the associated destination, outside any enclosing operation.
     *
     * @param message startup transition
     * @param sink destination selected by this transition
     */
    void emitStartupWarning(String message, DiagSink sink);

    /**
     * Creates an independent manager for a separate recording and sequence space.
     *
     * @param configuration buffering and threshold policy
     * @param sink selected destination
     * @param clock clock for event timestamps
     *
     * @return independent manager
     */
    DiagLogManager create(DiagLoggingConfiguration configuration, DiagSink sink, Clock clock);

    /**
     * Runs a destination's call into a logging library while marking the record being written, for capture wrappers.
     *
     * @param record the record being written
     * @param emission the call into the logging library
     */
    void forward(DiagRecord record, Runnable emission);
}
