// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package org.springframework.diaglogfixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagRecord;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Exercises a direct logging frame in the Spring namespace without adding a Spring dependency.
 */
final class SpringCallSiteTest {
    /**
     * Creates the fixture for JUnit.
     */
    SpringCallSiteTest() {
    }

    /**
     * The framework's own diagnostic belongs to its logging method.
     */
    @Test
    void retainsTheExplicitSpringProducer() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = DiagLogManager.create(
            DiagLoggingConfiguration.builder().captureCallSite(/* enabled= */ true).build(), records::add
        ).logger(getClass());

        log.info("framework diagnostic");

        assertEquals(1, records.size(), "the explicit logging call should deliver a record");
        final StackTraceElement origin = records.getFirst().callSite();
        assertNotNull(origin, "the emitting method must be available");
        assertEquals(getClass().getName(), origin.getClassName(), "the producer must remain in the Spring namespace");
        assertEquals(
            "retainsTheExplicitSpringProducer", origin.getMethodName(), "the record identifies the logging method"
        );
    }
}
