// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.examples;

import com.twopiexpressions.diaglog.BufferOverflowPolicy;
import com.twopiexpressions.diaglog.DiagLevelCriteria;
import com.twopiexpressions.diaglog.DiagLogging;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.DiagValue;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the attribution and retention fragments through the same public contracts presented to readers.
 */
public final class VerifyDocumentationExamples {
    /**
     * Prevents construction of the example oracle.
     */
    private VerifyDocumentationExamples() {
    }

    /**
     * Executes the documented examples and verifies their outcomes.
     *
     * @param arguments unused command-line arguments
     */
    public static void main(final String[] arguments) {
        verifyRetention();
        verifyAttribution();
    }

    /**
     * Checks the independent dimensions of the documented retention policy.
     */
    private static void verifyRetention() {
        final DiagLoggingConfiguration settings = RetentionConfigurationExample.forImportWorker();
        require(settings.maxBufferedRecords() == 128 && settings.maxStructuralRecords() == 128, "request limits");
        require(
            settings.perThreadLimits().maxRecords() == 256 && settings.perThreadLimits().maxScopes() == 32,
            "thread limits"
        );
        require(
            settings.globalLimits().maxRecords() == 8_192 && settings.globalLimits().maxScopes() == 512,
            "manager limits"
        );
        require(
            settings.perThreadLimits().maxAge().equals(Duration.ofSeconds(15))
            && settings.globalLimits().maxAge().equals(Duration.ofSeconds(30)),

            "age limits"
        );
        require(settings.overflowPolicy() == BufferOverflowPolicy.CLEAR_BUFFER, "overflow policy");
    }

    /**
     * Confirms that the scoped example propagates its ID and the direct example creates no scope.
     */
    private static void verifyAttribution() {
        final List<DiagRecord> observed = new ArrayList<>();
        final Object owner = new Object();
        DiagLogging.initialize(
            owner,

            DiagLoggingConfiguration.builder().immediateThreshold(DiagLevelCriteria.ALL)
            .build(),

            observed::add
        );
        final InstanceAttributionExample worker = new InstanceAttributionExample("worker-1");
        worker.process("first");
        worker.readOne("second");
        final List<DiagRecord> messages = (
            observed.stream()
            .filter(record -> record.kind() == DiagRecordKind.MESSAGE).toList()
        );
        require(
            messages.stream().map(DiagRecord::message).toList().equals(
                List.of("reading item first", "worker running", "reading item second")
            ),
            "attribution examples must deliver all three messages"
        );
        require(
            messages.stream().allMatch(record -> DiagValue.text("worker-1").equals(
                record.context().values().get("instance.id")
            )),
            "the scoped and direct calls must each preserve the worker ID"
        );
        require(
            messages.get(1).scopeSequence() > 0 && messages.get(messages.size() - 1).scopeSequence() == 0,
            "scope context must reach the called method and end before the direct entry"
        );
    }

    /**
     * Keeps this check effective independently of the Java assertion option.
     *
     * @param satisfied expected condition
     * @param reason evidence expected from the example
     */
    private static void require(final boolean satisfied, final String reason) {
        if (!satisfied) throw new AssertionError(reason);
    }
}
