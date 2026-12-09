// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import com.twopiexpressions.diaglog.DiagLevel;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Qualifies the adapter against the actual TinyLog pipeline.
 */
@SuppressWarnings("PMD.UnitTestShouldIncludeAssert") // The shared provider contract owns the assertions.
final class TinylogProviderTest {
    /**
     * Creates a test fixture.
     */
    TinylogProviderTest() {
    }

    /**
     * Exercises every available native and mapped severity.
     */
    @Test
    void preservesConcreteSeverities() {
        ProviderContract.preservesConcreteSeverities(
            new TinylogProviderFixture(),
            List.of("TRACE", "DEBUG", "INFO", "WARN", "ERROR"),
            List.of(DiagLevel.TRACE, DiagLevel.DEBUG, DiagLevel.INFO, DiagLevel.WARN, DiagLevel.ERROR),
            List.of("TRACE", "TRACE", "DEBUG", "INFO", "INFO", "WARN", "ERROR", "ERROR")
        );
    }

    /**
     * Verifies synchronous native capture and submission-time location for deferred history.
     */
    @Test
    void capturesCallSites() {
        ProviderContract.capturesCallSites(new TinylogProviderFixture());
    }
}
