// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.examples;

import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLogging;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagScope;
import com.twopiexpressions.diaglog.DiagValueWriter;
import com.twopiexpressions.diaglog.LoggableSnapshotSource;
import com.twopiexpressions.diaglog.TypedLoggable;
import com.twopiexpressions.diaglog.slf4j.Slf4jDiagLog;

/**
 * Complete compiled example used by the diaglog tutorial.
 */
public final class DiagLoggingExample {
    /**
     * Prevents construction of the example namespace.
     */
    private DiagLoggingExample() {
    }

    /**
     * Opens a context-bearing transaction scope, which owns an implicit request around one operation.
     *
     * @param arguments ignored command-line arguments
     */
    public static void main(final String[] arguments) {
        assert arguments.length == 0 : "the example accepts no arguments";
        // @start region="request"
        final Object owner = new Object();
        DiagLogging.initialize(owner, DiagLoggingConfiguration.defaults(), Slf4jDiagLog.sink());
        final DiagLogger log = DiagLogger.logger(DiagLoggingExample.class);

        try {
            try (
                DiagScope transaction = log.with(
                    "requestId",     "request-42",
                    "transactionId", "transaction-7"
                ).openScope("transaction")
            ) {
                try {
                    log.debug("loading entity state");
                    performWork();
                } catch (IllegalStateException failure) {
                    transaction.failure(failure);
                    throw failure;
                }
            }
        } catch (IllegalStateException expected) {
            assert "example persistence failure".equals(expected.getMessage()) : expected;
        }
        // @end

        // @start region="structured-context"
        final MutableWorkState workState = new MutableWorkState(3, "temporary-credential");
        try (DiagScope work = log.with("work", workState).openScope("queued work")) {
            assert work.sequence() > 0 : "queued work must have a scope";
            workState.completeOne();
            log.debug("attempting queued work");
            try (DiagScope verification = log.with("phase", "verification").openScope("verify queue")) {
                assert verification.sequence() > 0 : "verification must have a scope";
                log.info("checked queued work");
            }
        }
        // @end
    }

    /**
     * Represents application work without obscuring the lifecycle example.
     */
    private static void performWork() {
        throw new IllegalStateException("example persistence failure");
    }

    /**
     * Example mutable state whose diagnostic representation must be captured when context is composed.
     */
    private static final class MutableWorkState implements LoggableSnapshotSource {
        /**
         * Number of work items not yet completed.
         */
        private int remaining;

        /**
         * Sensitive value that must never enter diagnostic output.
         */
        private final String credential;

        /**
         * Creates mutable example state.
         *
         * @param remaining initial number of work items
         * @param credential sensitive credential used by the work
         */
        private MutableWorkState(final int remaining, final String credential) {
            this.remaining = remaining;
            this.credential = credential;
        }

        /**
         * Records one completed item.
         */
        private void completeOne() {
            remaining--;
        }

        /**
         * Detaches current state and substitutes a safe credential description.
         *
         * @return immutable secret-aware diagnostic snapshot
         */
        @Override
        public TypedLoggable snapshotForLogging() {
            final String credentialState = credential.isEmpty() ? "missing" : "[redacted]";
            return new WorkStateSnapshot(remaining, credentialState);
        }
    }

    /**
     * Immutable representation retained by DiagLog after the mutable source changes.
     */
    private static final class WorkStateSnapshot implements TypedLoggable {
        /**
         * Number of work items at snapshot time.
         */
        private final int remaining;

        /**
         * Redacted credential state safe for diagnostics.
         */
        private final String credentialState;

        /**
         * Creates one detached representation.
         *
         * @param remaining number of work items at snapshot time
         * @param credentialState safe credential description
         */
        private WorkStateSnapshot(final int remaining, final String credentialState) {
            this.remaining = remaining;
            this.credentialState = credentialState;
        }

        /**
         * Writes searchable fields without exposing the credential.
         *
         * @param writer structure-aware diagnostic writer
         */
        @Override
        public void writeLogContent(final DiagValueWriter writer) {
            writer.writeObject(fields -> {
                fields.put("remaining", remaining);
                fields.put("credential", credentialState);
            });
        }
    }
}
