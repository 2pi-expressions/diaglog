// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The default error manager: reports the first failure on the standard error stream and ignores the rest.
 */
@PackageAccess(reason = "The error manager factory provides the default reporter.")
final class FirstFailureReporter implements DiagErrorManager {
    /**
     * Whether a failure has been reported already.
     */
    private final AtomicBoolean reported = new AtomicBoolean();

    /**
     * Creates a reporter that has reported nothing yet.
     */
    @PackageAccess(reason = "Each call to the default reporter factory starts with no failures reported.")
    FirstFailureReporter() {
    }

    /**
     * Reports the failure if it is the first one; the standard error stream is read at that moment, so a redirection
     * made after this reporter was created applies.
     *
     * @param kind what DiagLog was doing when the destination failed
     * @param message a description of that operation
     * @param failure the destination's failure
     */
    @Override
    @SuppressWarnings({
        "SystemOut", // The standard error stream is the one place left when the destination itself has failed.
        "PMD.SystemPrintln", // As above.
    })
    public void error(final Failure kind, final String message, final Exception failure) {
        if (!reported.getAndSet(/* newValue= */ true)) {
            System.err.println("DiagLog " + kind.name().toLowerCase(Locale.ROOT) + " failure: " + message);
            failure.printStackTrace(System.err);
        }
    }
}
