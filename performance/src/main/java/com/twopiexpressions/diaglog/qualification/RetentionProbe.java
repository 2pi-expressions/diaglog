// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import com.twopiexpressions.diaglog.DiagContext;
import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.DiagScope;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Holds one outer block open while large numbers of independent scopes come and go.
 */
public final class RetentionProbe {
    /**
     * Creates no probe instances because all state is local to the measurement run.
     */
    private RetentionProbe() {
    }

    /**
     * Runs the count and memory oracle under the heap fixed by the Gradle task.
     *
     * @param arguments optional `flush` mode for an outer block with periodic explicit drains
     */
    public static void main(final String[] arguments) {
        final int scopes = 1_000_000;
        final int flushPeriod = 128;
        final boolean periodicDrain = arguments.length > 0 && "flush".equals(arguments[0]);
        final AtomicLong openings = new AtomicLong();
        final AtomicLong closings = new AtomicLong();
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.defaults(),
            event -> {
                if (event.kind() == DiagRecordKind.SCOPE_OPENED) openings.incrementAndGet();
                if (event.kind() == DiagRecordKind.SCOPE_CLOSED) closings.incrementAndGet();
            }
        );
        final DiagLogger log = manager.logger(RetentionProbe.class);
        try (DiagScope request = manager.openScope("operation", DiagContext.empty())) {
            for (int index = 0; index < scopes; index++) {
                try (DiagScope scope = log.openScope("partition")) {
                    assert scope.sequence() > 0;
                    log.info("read");
                }
                if (periodicDrain && index % flushPeriod == 0) request.flush();
            }
            if (request.isActivated()) {
                throw new AssertionError("delivered scopes must not exhaust pending structure capacity");
            }
            request.flush();
        }
        if (openings.get() != scopes + 1L || closings.get() != scopes + 1L) {
            throw new AssertionError("did not deliver exactly one opening and closing for every scope");
        }
    }
}
