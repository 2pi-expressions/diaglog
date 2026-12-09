// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagProviderCapture;
import example.diaglog.provider.CallSiteProducer;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;

/**
 * Measures selected DiagLog and direct native events through each provider's synchronous wrapper.
 */
@State(Scope.Benchmark)
@BenchmarkMode({ Mode.Throughput, Mode.SampleTime })
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class ProviderBenchmark {
    /**
     * Makes the complete observed event visible beyond the logging call.
     */
    private static final AtomicReference<ProviderFixture.Observation> OBSERVED = new AtomicReference<>();

    /**
     * Real provider selected in the fork, with no competing provider on its runtime classpath.
     */
    private @Nullable ProviderFixture provider;

    /**
     * Compares the same synchronous route with and without submission-time stack walking.
     */
    @Param({ "false", "true" })
    public boolean captureCallSite;

    /**
     * Selected application logger after the provider fixture is installed.
     */
    private @Nullable DiagLogger log;

    /**
     * For the JMH-generated harness.
     */
    public ProviderBenchmark() {
    }

    /**
     * Configures the application-owned downstream appender once per fork trial.
     */
    @Setup(Level.Trial)
    @SuppressWarnings("PMD.CloseResource") // The matching JMH trial teardown closes this installed destination.
    public void install() {
        final ProviderFixture selected = switch (System.getProperty("diaglog.benchmark.provider")) {
            case "jul" -> new JulProviderFixture();
            case "logback" -> new LogbackProviderFixture();
            case "log4j2" -> new Log4jProviderFixture();
            case "jcl" -> new JclProviderFixture();
            case "tinylog" -> new TinylogProviderFixture();
            default -> throw new IllegalStateException("unknown benchmark provider");
        };
        final DiagLogManager manager = selected.manager(
            DiagLoggingConfiguration.builder().captureCallSite(captureCallSite).build()
        );
        selected.install(DiagProviderCapture.using(manager), OBSERVED::set);
        log = manager.logger(ProviderFixture.CATEGORY);
        provider = selected;
    }

    /**
     * Removes the application-owned provider configuration at the end of the trial.
     */
    @TearDown(Level.Trial)
    public void uninstall() {
        requireProvider().close();
    }

    /**
     * Delivers one selected event through DiagLog and the provider.
     */
    @Benchmark
    public void diagLogEvent() {
        CallSiteProducer.writeImmediate(Objects.requireNonNull(log, "benchmark logger"));
    }

    /**
     * Delivers one observed event through the provider's native API.
     */
    @Benchmark
    public void directProviderEvent() {
        CallSiteProducer.writeProvider(requireProvider());
    }

    /**
     * Retrieves the pipeline installed for this trial.
     *
     * @return active provider
     */
    private ProviderFixture requireProvider() {
        return Objects.requireNonNull(provider, "benchmark provider");
    }
}
