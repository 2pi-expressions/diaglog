// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.List;

/**
 * Writes selected records to their destination. Every record is attempted, and a destination failure goes to the
 * error manager in force where the record was created; it is never thrown at the code that logged.
 */
@PackageAccess(reason = "The manager and the request state's retention timer deliver records the same way.")
final class RecordDelivery {
    /**
     * Reports the first failure of a caller-supplied reporter.
     */
    private static final DiagErrorManager FAILED_REPORTER = DiagErrorManager.reportingFirstFailure();

    /**
     * Not instantiable: static members only.
     */
    private RecordDelivery() {
    }

    /**
     * Writes the records in order.
     *
     * @param sink the destination
     * @param records the records to write, in sequence order
     * @param fallback the error manager for a record that carries none
     */
    @PackageAccess(reason = "The manager and the request state's retention timer deliver records the same way.")
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // A destination failure goes to the error manager.
    static void deliver(final DiagSink sink, final List<DiagRecord> records, final DiagErrorManager fallback) {
        for (final DiagRecord record : records) {
            try {
                sink.write(record);
            } catch (final RuntimeException failure) {
                final DiagErrorManager errors = (
                    record instanceof InternalDiagRecord internal ? internal.errorManager() : fallback
                );
                reportFailure(
                    errors,
                    DiagErrorManager.Failure.WRITE,
                    "DiagLog could not write record " + record.sequence() + " to its destination",
                    failure
                );
            }
        }
    }

    /**
     * Reports a destination failure without letting a faulty error manager unwind accepted lifecycle state.
     *
     * @param errors selected reporter
     * @param kind failed destination operation
     * @param message diagnostic description
     * @param failure original destination failure
     */
    @PackageAccess(reason = "Writes and ambient-context operations share the reporting boundary.")
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // A user reporter is isolated from the pipeline.
    static void reportFailure(
        final DiagErrorManager errors,
        final DiagErrorManager.Failure kind,
        final String message,
        final RuntimeException failure
    ) {
        try {
            errors.error(kind, message, failure);
        } catch (final RuntimeException reporterFailure) {
            FAILED_REPORTER.error(kind, "DiagLog error manager failed while reporting " + message, reporterFailure);
        }
    }

}
