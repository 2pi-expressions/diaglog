// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

@SuppressWarnings("PMD.AtLeastOneConstructor") // JUnit uses the implicit test constructor.
final class RuntimeUnavailableTest {
    @Test
    void firstLoggerAcquisitionExplainsTheMissingRuntimeArtifact() {
        final IllegalStateException failure = assertThrows(
            IllegalStateException.class,
            () -> DiagLogger.logger(
                getClass()
            ),
            "the API-only classpath cannot start logging"
        );
        assertTrue(
            failure.getMessage().contains("diaglog-runtime"), "the startup failure must identify the missing JAR"
        );
        assertInstanceOf(ClassNotFoundException.class, failure.getCause(), "the failure must retain its precise cause");
    }
}
