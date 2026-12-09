// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

/**
 * Receives the failures of DiagLog's destination: a record it could not write, or a per-thread logging context it
 * could not save, set or restore.
 *
 * <p>DiagLog never passes such a failure to the code that logged or that opened, closed, attached or changed a block,
 * and never undoes what that code asked for. It hands the failure to an error manager instead. Each logging
 * configuration has a global error manager ({@link DiagLoggingConfiguration#errorManager()}). A scope can name its own
 * with {@code setErrorManager}; that one then receives the failures of the block's records and of the blocks opened
 * inside it. Whether to count, alert or retry is the error manager's choice. A Java {@link Error} is never handed over;
 * it propagates.</p>
 *
 * <p>An error manager runs on the thread that met the failure, which can be the application's own thread or
 * DiagLog's retention timer, and must return promptly without logging through the failed destination.</p>
 */
@FunctionalInterface
public interface DiagErrorManager {
    /**
     * Handles one failure of the destination.
     *
     * @param kind what DiagLog was doing when the destination failed
     * @param message a description of that operation
     * @param failure the destination's failure
     */
    void error(Failure kind, String message, Exception failure);

    /**
     * Creates the default error manager, which reports only the first failure it receives, with its stack trace, on
     * the standard error stream and ignores the rest, so that a broken destination cannot flood that stream.
     *
     * @return a new error manager that has reported nothing yet
     */
    static DiagErrorManager reportingFirstFailure() {
        return new FirstFailureReporter();
    }

    /**
     * What DiagLog was doing when its destination failed.
     */
    enum Failure {
        /**
         * Writing a record.
         */
        WRITE,

        /**
         * Saving, setting or restoring the destination's per-thread logging context.
         */
        CONTEXT,
    }
}
