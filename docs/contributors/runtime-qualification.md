# Qualify the production logging path

DiagLog runs in the application process. Its production boundaries include the core block and retention machinery,
JDK delivery, the SLF4J bridge, optional provider wrappers, and the provider's configured destination. Test the wrappers
with the underlying frameworks loaded one at a time. A benchmark with an in-memory destination can isolate
allocation and synchronization costs. For a deployment decision, also measure the exact destination, layout,
queue capacity, failure rate, and traffic distribution the service will use.

## Catch correctness and dependency regressions

Run these tasks from the DiagLog Gradle root.

| Task | Evidence |
|---|---|
| `./gradlew :diaglog-api:test :diaglog-runtime:test` | Core unit tests for buffering, scoped values, activation, overflow, reset, attachments and unsafe input. |
| `./gradlew :inspection:test :cli:test` | File, codec, query, rendering and command behavior through the public library and CLI entry points. |
| `./gradlew :cli:processTest` | Separate instrumented JVMs check the launcher's help, usage and input-failure exit statuses and streams. |
| `./gradlew providerTest` | Shared contract executed through actual JUL, Logback, Log4j 2, Commons Logging and TinyLog routes in isolated JVMs. |
| `./gradlew nativeRuntimeTest` | Builds and runs the application-side logging consumer with exact reachability checking on GraalVM CE. |
| `./gradlew verifySqlExamples verifyAttributionAndRetentionExamples runDiagLogExample` | Compiles and executes the Java and DuckDB documentation examples, with assertions on their documented behavior. |
| `./gradlew :viewer:desktopTest` | Drives the JavaFX viewer on a real or virtual display and checks filtering, selection, nesting, and inherited context. |
| `./gradlew jacocoCombinedCoverage` | Standard test coverage from JVM unit tests, headless component tests, isolated provider contract tests, executable examples and CLI launcher process tests. Select desktop or external recordings for expanded test coverage. |
| `./gradlew renderMeasuredCoverage` | Writes the measured module and method coverage to `coverage.md` directly from JaCoCo. |
| `./gradlew verifyCoverageGapClassification` | Writes `coverage-gaps.md` by joining the measurements to the reviewed gap classifications and actions. |
| `./gradlew verifyProviderPublications` | Generated POMs and resolved runtimes show that each adapter uses only its intended provider family. |
| `./gradlew :performance:boundedRetention` | One million sequential inner scope pairs in one outer block under a 32 MiB heap. The destination checks the exact number of matched openings and closings without premature activation. |
| `./gradlew :performance:boundedRetentionWithFlushes` | Repeats the million-scope test with periodic drains and the same heap cap. |
| `./gradlew check` | Headless JVM tests, examples, publication checks, retention probes, analysis, JavaDoc and formatting. Desktop and Native Image have separate tasks. |

The provider oracle emits an actual third-party-style error at a nested scope. It checks that a deferred callback
runs once, that prerequisites precede the native failure, and that outermost and nested scope coordinates have their original
values with no duplicate sequences. It also checks that successful history stays unevaluated, that later events
have no leaked context or forged topology, and that native throwables reach the destination separately.

Provider benchmarks measure both call-site settings at the DiagLog API and at the provider API. Development-machine
measurements indicate relative performance for the tested workload and setup.

The target is 100% exercised production code across all applicable test types. The combined report shows
which methods and branches executed. The maintained [coverage gap ledger](coverage-gaps.md) explains the
remaining gaps by class and gives method-level dispositions where the reason differs. Entries distinguish missing
witnesses, desktop and process boundaries, deliberately inaccessible namespace constructors, and defensive guards.
The build renders measured signature-level and module coverage in
`build/reports/jacoco/jacocoCombinedCoverage/coverage.md`. Its sibling `coverage-gaps.md` joins that evidence to
the reviewed reasons and actions. Both reports list the contributing test kinds and suite names before the totals.
Each `:diaglog-provider-<name>:renderMeasuredCoverage` reports coverage from that provider's isolated contract
tests. The gap check rejects missing, duplicate or stale assessments in the default run.
Coverage describes execution, so assertions still need review. The denominator covers shipped production code,
including every optional adapter. Benchmark fixtures and generated harnesses are outside it.

To include desktop coverage when running on Linux with Xvfb and `xauth` available, run
`xvfb-run -a ./gradlew verifyCoverageGapClassification -Pdiaglog.desktopCoverage=true`. On a desktop,
run the same Gradle command directly. The default report stays headless and excludes recordings from
earlier desktop runs. Read the generated report for the measured coverage and consult
the [coverage ledger](coverage-gaps.md) for the disposition of each gap.

To add JaCoCo recordings from independent service or system executions, pass
`-Pdiaglog.additionalCoverage=/absolute/run-a.exec:/absolute/run-b.exec` on Unix and
`'-PcoverageImportedSuites=Component tests=Parser fixtures;System tests=Packaged CLI'`.
Use the platform's path separator and give each file its test kind and suite in file order. Collect the files
against the same class bytes used by the report so JaCoCo can match their class IDs.
Native executables do not generate JVM JaCoCo traces. Check their results separately.

## Measure CPU, allocation, tail latency and contention

Use the explicit JMH tasks. They run in separate 128 MiB JVM forks with warm-up and measured iterations, using the
JMH GC profiler to report bytes allocated per operation, collections and GC time. Results go to
`performance/build/reports/benchmarks`.

```sh
./gradlew :performance:benchmarkCore
./gradlew :performance:benchmarkJul :performance:benchmarkLogback :performance:benchmarkLog4j2 \
  :performance:benchmarkJcl :performance:benchmarkTinylog
./gradlew :performance:benchmarkCore :performance:benchmarkJul :performance:benchmarkLogback \
  :performance:benchmarkLog4j2 :performance:benchmarkJcl :performance:benchmarkTinylog \
  -Pdiaglog.benchmark.threads=8 -Pdiaglog.benchmark.label=8-threads
```

The Markdown renderer reads the six saved JMH JSON files and their matching `.environment.json` files.
JMH supplies the JDK, JVM and trial settings. Each Gradle benchmark task saves its Gradle version and resolved
logging dependencies beside the recording. Keep both files together so the renderer can verify that the environment
describes the measurements. The report includes throughput, sampled latency and allocation. It can rerender existing results without timing the workloads
again. Use the same `diaglog.benchmark.label` that named the JMH files. Use `diaglog.benchmark.host` to describe the
machine that produced the timings when its identity is known.

```sh
./gradlew :performance:renderBenchmarkReport -Pdiaglog.benchmark.label=call-site-comparison
./gradlew :performance:refreshRuntimeQualification -Pdiaglog.benchmark.label=call-site-comparison \
  '-Pdiaglog.benchmark.host=an AMD Ryzen 9 5950X'
```

The standalone report is written to the recordings directory as `summary-call-site-comparison.md` for that label.
The refresh task copies the generated section into the [qualification results](runtime-qualification-results.md).
To reproduce the published run, use the six benchmark tasks in order under one Gradle invocation with
`--no-parallel --max-workers=1 -Pdiaglog.benchmark.forks=2 -Pdiaglog.benchmark.seconds=1s` and the same
label. Keep unrelated builds idle while JMH is taking measurements.

Core measures a selected top-level event, a successful operation that discards its debug record, and an operation
that activates deferred history. The provider runs use the same immediate INFO message at both entry points.
The in-memory destination observes fields and the message after the configured real provider pipeline. The
TinyLog sink can send a DiagLog record straight to the destination writer. The synthetic Spring proxy belongs
to the provider behavior tests, where it exercises source attribution. Each thread shares a
manager, so the tests include contention on the sequence space. High-concurrency results can also reflect the
observation point's shared volatile write.

## Preserve the security boundary when configuring output

DiagLog protects reserved coordinates, escapes line and display controls for its single-line projection, rejects
excessively deep or large automatically captured containers, and restores ambient context after delivery. It does
not infer which values are secrets. Use `OmittedLoggable` or an explicit redacted snapshot before values are
captured. Keep callbacks bounded, immutable and free of secrets. Structured template arguments are captured using the same bounded traversal as context
values, including omission of nested objects that declare it.

Native provider events and throwables keep their original representations through the wrappers. Choose a structured
encoder or a safely framed layout before writing them to a text destination. Test line breaks, Unicode controls,
quotes, invalid input, and exception text containing a plausible header against that exact layout. Treat application
messages and exception strings as untrusted data in any downstream inspection UI or query. Configure deployment-level
log access and retention separately.

The runtime bounds retained counts, elapsed time when enabled, and nested scopes at both thread and manager scope.
A count does not bound an individual caller-supplied message or exception, and DiagLog cannot limit an external
provider's queue. Include message size, simultaneous requests, scheduler delays and slow destinations in
deployment resource tests. [Retention tutorial](../users/tutorial/retention.md)

[Provider setup](../users/provider-layouts.md) · [Architecture](architecture.md)

[Measured runtime qualification results](runtime-qualification-results.md)
