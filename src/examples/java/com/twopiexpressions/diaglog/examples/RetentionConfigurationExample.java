// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.examples;

import com.twopiexpressions.diaglog.BufferOverflowPolicy;
import com.twopiexpressions.diaglog.DiagBufferLimits;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import java.time.Duration;

/**
 * Illustrates independently chosen request, thread and whole-manager limits.
 */
public final class RetentionConfigurationExample {
    /**
     * Keeps the example limited to constructing a policy.
     */
    private RetentionConfigurationExample() {
    }

    /**
     * Builds an import worker's example policy for explicit startup.
     *
     * @return settings ready for use with the owner's startup call
     */
    public static DiagLoggingConfiguration forImportWorker() {
        // @start region="bounded-history"
        return (
            DiagLoggingConfiguration.builder()
            .maxBufferedRecords(128)
            .maxStructuralRecords(128)
            .perThreadLimits(DiagBufferLimits.of(256, Duration.ofSeconds(15), 32))
            .globalLimits(DiagBufferLimits.of(8_192, Duration.ofSeconds(30), 512))
            .overflowPolicy(BufferOverflowPolicy.CLEAR_BUFFER)
            .build()
        );
        // @end
    }
}
