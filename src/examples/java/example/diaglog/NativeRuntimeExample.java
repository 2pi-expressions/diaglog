// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package example.diaglog;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLogging;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.DiagScope;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the same direct consumer contract on the JVM and in a standalone native executable.
 */
public final class NativeRuntimeExample {
    /**
     * Prevents construction of an executable namespace.
     */
    private NativeRuntimeExample() {
    }

    /**
     * Checks deferred delivery, callback recovery and producer frames through the public runtime API.
     *
     * @param arguments unused command-line arguments
     */
    public static void main(final String[] arguments) {
        verifyExplicitStartup();
        final List<DiagRecord> delivered = new ArrayList<>();
        final DiagLogger ordinary = DiagLogManager.create(
            DiagLoggingConfiguration.defaults(), delivered::add
        ).logger(NativeRuntimeExample.class);
        ordinary.info("default call-site policy");
        require(delivered.get(0).callSite() == null, "call-site capture must default to off");

        final DiagLogger traced = DiagLogManager.create(
            DiagLoggingConfiguration.builder().captureCallSite(/* enabled= */ true).build(), delivered::add
        ).logger(NativeRuntimeExample.class);
        try (DiagScope request = traced.openScope("operation")) {
            queueWork(traced);
            traced.debugLazy(() -> {
                throw new IllegalArgumentException("do not expose this value");
            });
            request.flush();
        }
        final List<DiagRecord> messages = (
            delivered.stream()
            .filter(record -> record.kind() == DiagRecordKind.MESSAGE).toList()
        );
        require(messages.size() == 3, "two buffered events must survive activation");
        final StackTraceElement frame = messages.get(1).callSite();
        require(
            frame != null && "queueWork".equals(frame.getMethodName())
            && NativeRuntimeExample.class.getName().equals(frame.getClassName()),

            "the selected frame must be the original caller"
        );
        final String callbackMarker = messages.get(messages.size() - 1).message();
        require(callbackMarker.contains("IllegalArgumentException"), "callback must leave a type marker");
        require(!callbackMarker.contains("do not expose"), "callback details must stay private");
    }

    /**
     * Checks explicit JDK startup in a fresh JVM or native process using the existing singleton contract.
     */
    @SuppressWarnings("ReferenceEquality") // Process identity must remain exact.
    private static void verifyExplicitStartup() {
        final Object owner = new Object();
        final DiagLogManager process = DiagLogging.initialize(owner, DiagLoggingConfiguration.defaults());
        require(process == DiagLogging.manager(owner), "an explicitly configured process can start with the JDK sink");
    }

    /**
     * Submits a deferred record from a recognizable application frame.
     *
     * @param log application logger
     */
    private static void queueWork(final DiagLogger log) {
        log.debug("queued work");
    }

    /**
     * Fails the executable on a regression independently of Java assertion settings.
     *
     * @param satisfied observed contract result
     * @param reason summary of the contract
     */
    private static void require(final boolean satisfied, final String reason) {
        if (!satisfied) throw new AssertionError(reason);
    }
}
