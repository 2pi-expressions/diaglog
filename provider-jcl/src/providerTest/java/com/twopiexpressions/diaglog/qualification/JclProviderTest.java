// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Uses actual Commons Logging calls and verifies the resulting backend evidence.
 */
@SuppressWarnings("PMD.UnitTestShouldIncludeAssert") // The provider contract owns the assertions.
final class JclProviderTest {
    /**
     * Uses the isolated JUL route declared in this test's runtime dependencies.
     */
    @BeforeAll
    static void configureBackend() {
        System.setProperty("slf4j.provider", "org.slf4j.jul.JULServiceProvider");
    }

    /**
     * Creates one provider test.
     */
    JclProviderTest() {
    }

    /**
     * Verifies native failure activation, continued delivery, and absence of leaked context.
     */
    @Test
    void preservesContextAndSortCoordinates() {
        ProviderContract.preservesContextAndSortCoordinates(new JclProviderFixture());
    }

    /**
     * Verifies that a direct JCL event retains the original application frame.
     */
    @Test
    void capturesCallSites() {
        ProviderContract.capturesCallSites(new JclProviderFixture());
    }
}
