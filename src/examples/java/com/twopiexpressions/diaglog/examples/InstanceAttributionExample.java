// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.examples;

import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagScope;
import com.twopiexpressions.diaglog.LoggingObject;

/**
 * Compiled source for the scope-propagating and entry-local instance-attribution documentation.
 */
public final class InstanceAttributionExample implements LoggingObject {
    /**
     * One class-owned logger shared by every example instance.
     */
    private static final DiagLogger LOG = DiagLogger.logger(InstanceAttributionExample.class);

    /**
     * Existing stable correlation coordinate used by this example.
     */
    private final String workerId;

    /**
     * Creates one example worker.
     *
     * @param workerId stable non-secret correlation coordinate
     */
    public InstanceAttributionExample(final String workerId) {
        this.workerId = workerId;
    }

    /**
     * Returns the existing domain correlation coordinate for direct entry attribution.
     *
     * @return stable non-secret worker coordinate
     */
    @Override
    public String getLoggingInstanceId() {
        return workerId;
    }

    /**
     * Demonstrates scope-level attribution that propagates into called code.
     *
     * @param itemId item being processed
     */
    public void process(final String itemId) {
        // @start region="instance-scope"
        try (DiagScope operation = LOG.with("instance.id", workerId).openScope("process")) {
            assert operation.sequence() > 0 : "the opened scope has no sequence";
            LOG.debug("reading item {}", itemId);
            runWorker();
        }
        // @end
    }

    /**
     * Demonstrates one entry attributed directly to {@code this}.
     *
     * @param itemId item being read
     */
    public void readOne(final String itemId) {
        // @start region="instance-entry"
        LOG.debug(this, "reading item {}", itemId);
        // @end
    }

    /**
     * Represents nested application code that inherits the active scope context.
     */
    private static void runWorker() {
        LOG.debug("worker running");
    }
}
