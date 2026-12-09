// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import com.twopiexpressions.diaglog.DiagContext;
import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagScope;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;

/**
 * Measures core runtime without provider formatting, encoding or I/O.
 */
@State(Scope.Benchmark)
@BenchmarkMode({ Mode.Throughput, Mode.SampleTime })
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class RuntimeBenchmark {
    /**
     * Carries a data-dependent effect out of each operation.
     */
    private static final AtomicLong OBSERVED = new AtomicLong();

    /**
     * Stable manager shared by workers so contention on the ordering coordinate is measured.
     */
    private final DiagLogManager manager = DiagLogManager.create(
        DiagLoggingConfiguration.defaults(), event -> OBSERVED.set(event.sequence() ^ event.message().length())
    );

    /**
     * Acquires one logger per benchmark, as production code would.
     */
    private final DiagLogger log = manager.logger(RuntimeBenchmark.class);

    /**
     * For the JMH-generated harness.
     */
    public RuntimeBenchmark() {
    }

    /**
     * Emits one selected top-level event.
     */
    @Benchmark
    public void immediate() {
        log.info("selected");
    }

    /**
     * Submits one lazy debug item in a successful operation.
     */
    @Benchmark
    public void successful() {
        try (DiagScope request = manager.openScope("operation", DiagContext.empty())) {
            assert request.sequence() > 0;
            log.debugLazy(RuntimeBenchmark::neverEvaluate);
        }
    }

    /**
     * Submits a debug item and one activating failure-level event inside a scope.
     */
    @Benchmark
    public void activated() {
        try (DiagScope scope = log.openScope("work")) {
            assert scope.sequence() > 0;
            log.debugLazy(() -> "deferred detail");
            log.error("failure");
        }
    }

    /**
     * Verifies that discarded diagnostic suppliers stay unevaluated.
     *
     * @return always throws instead of returning a message
     */
    private static String neverEvaluate() {
        throw new AssertionError("discarded message was rendered");
    }
}
