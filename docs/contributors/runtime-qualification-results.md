# JVM runtime and benchmark results

DiagLog exercises JUL, Logback, Log4j 2, Apache Commons Logging through JUL, and TinyLog in separate JVMs.
Each suite checks what reaches the provider's configured destination. The coverage report shows which lines and
branches those tests exercise, and which cases still need evidence. [Coverage gaps](coverage-gaps.md)

## Behavior and resource bounds

- Native and DiagLog calls preserve their concrete severity, original sequence, scope and throwable. A native
  failure releases retained records in order, and the eight-worker tests check isolation and sequence uniqueness
  across 1,024 requests per provider.
- Opt-in call-site capture identifies the original producer at either API entry point, including for deferred
  delivery. The JVM tests also exercise a generated Spring proxy frame.
- The core suite checks startup with and without the runtime artifact, concurrent first logger acquisition,
  reuse of the same manager from fallback through explicit setup, owner protection, and count, elapsed-time and
  scope bounds. A failed application callback keeps other diagnostic values available. Java errors propagate.
- Two probes each verify complete, balanced delivery of one million scope pairs within a 32 MiB Java heap. One lets
  immediate events publish their dependencies. The other explicitly drains every 128 iterations. Both check
  that the request can still buffer subsequent events. JVM native memory and external queues are outside the heap cap.
- Tests check reserved coordinates, escaping of line breaks and display controls, bounded container capture,
  redaction in deferred arguments, and restoration of ambient context. The destination encoder still controls
  framing of native messages and stack traces. The JUL adapter refuses both serialization and deserialization
  of enriched log records. [Output safety checks](runtime-qualification.md#preserve-the-security-boundary-when-configuring-output)

## Development-machine performance

<!-- diaglog-benchmarks:start -->
These measurements indicate relative performance on a development machine with an AMD Ryzen 9 5950X. The results describe the tested setup and workloads. Qualify the actual deployment and its logging destination separately.
Gradle 9.9.1 launched JMH 1.37 with 1 producer thread and 2 forks.
The benchmark used JDK 25.0.5.1 (OpenJDK 64-Bit Server VM).
Each trial used 3 warm-up iterations of 1 s and 4 measurement iterations of 1 s.
The provider routes include synchronous dispatch to an in-memory destination. Disk and network I/O are outside the trials.

### Logging dependencies resolved for the trials

The JUL implementation ships with the JDK shown above. The listed modules are the logging libraries and bindings on each route's classpath.

| Route | Resolved logging modules |
| --- | --- |
| Core runtime | `org.slf4j:slf4j-api:2.0.20`, `org.slf4j:slf4j-nop:2.0.20` |
| JUL | `org.slf4j:slf4j-api:2.0.20`, `org.slf4j:slf4j-jdk14:2.0.20` |
| Logback | `ch.qos.logback:logback-classic:1.6.8`, `ch.qos.logback:logback-core:1.6.8`, `org.slf4j:slf4j-api:2.0.19`, `org.slf4j:slf4j-api:2.0.20` |
| Log4j 2 | `org.apache.logging.log4j:log4j-api:2.26.1`, `org.apache.logging.log4j:log4j-core:2.26.1`, `org.apache.logging.log4j:log4j-slf4j2-impl:2.26.1`, `org.slf4j:slf4j-api:2.0.17`, `org.slf4j:slf4j-api:2.0.20` |
| Apache Commons Logging through JUL | `commons-logging:commons-logging:1.3.5`, `org.slf4j:slf4j-api:2.0.20`, `org.slf4j:slf4j-jdk14:2.0.20` |
| TinyLog | `org.slf4j:slf4j-api:2.0.20`, `org.slf4j:slf4j-nop:2.0.20`, `org.tinylog:tinylog-api:2.7.0`, `org.tinylog:tinylog-impl:2.7.0` |

### Core runtime

| Workload | Million operations/s | Sampled p99 (µs) | Allocated bytes/op |
| --- | ---: | ---: | ---: |
| Immediate event | 17.870 | 0.120 | 168 |
| Successful operation discarding debug history | 1.633 | 1.530 | 2,816 |
| Scope with deferred history and activation | 1.011 | 2.228 | 4,016 |

### Logging with call-site capture off

Call-site capture is off by default. Both entry points log the same immediate INFO message to the same in-memory destination with DiagLog integration.

- **DiagLog API** starts at `DiagLogger.info(...)`. The manager prepares the record and forwards it through SLF4J to the configured provider. The TinyLog fixture instead sends DiagLog's record straight to its destination writer.
- **Provider API** starts at the logging library's own API. The installed DiagLog adapter enriches the event during dispatch. The Commons Logging fixture goes through SLF4J to JUL.

The median describes a typical call. The p99 is the threshold met by about 99% of sampled calls.
Allocation is the average number of bytes allocated per call in a separate throughput trial.

| Provider | Entry point | Median (µs) | p99 (µs) | Allocated bytes/op |
| --- | --- | ---: | ---: | ---: |
| JUL | DiagLog API | 7.90 | 15.62 | 5,655 |
| JUL | Provider API | 3.33 | 6.47 | 3,092 |
| Logback | DiagLog API | 0.90 | 2.09 | 3,380 |
| Logback | Provider API | 0.51 | 1.09 | 1,744 |
| Log4j 2 | DiagLog API | 9.10 | 18.75 | 9,367 |
| Log4j 2 | Provider API | 5.62 | 11.84 | 5,788 |
| Apache Commons Logging through JUL | DiagLog API | 7.90 | 14.93 | 5,626 |
| Apache Commons Logging through JUL | Provider API | 5.80 | 11.81 | 3,536 |
| TinyLog | DiagLog API | 0.38 | 0.79 | 1,396 |
| TinyLog | Provider API | 0.59 | 1.42 | 1,892 |

### When to enable call-site capture

Opt in with `DiagLoggingConfiguration.builder().captureCallSite(true)` when you need the exact logging location, such as when several branches emit the same message.
DiagLog walks the producer's stack past known logging and infrastructure frames and stops at the first available application frame. It preserves the class, method, file and line when the JVM supplies them.

Named scopes, their nesting and inherited context already show the operation that produced an event. Recording one source location gives you a place to inspect in the code. Walking, retaining, formatting and writing a full stack for every message would use more CPU, memory and log space.
A throwable can still carry its own stack trace through the destination's exception rendering.

Capture runs at submission, including for messages a successful scope later discards. A retained record keeps its original location after deferred delivery. Provider calls can capture that location when the adapter runs on the calling thread.

Each cell shows the enabled result and the signed difference from the baseline above. Differences are calculated before rounding.
Compare enabled and disabled values for the same provider and entry point to estimate the capture cost. The provider entry point reaches capture from deeper in its dispatch stack and can have more frames to examine. The two entry points can therefore trade places when capture is enabled.
Timing differences also reflect variation between trials. Layout rendering and writing a full stack trace are outside this benchmark.

| Provider | Entry point | Median (µs) | p99 (µs) | Allocated bytes/op |
| --- | --- | ---: | ---: | ---: |
| JUL | DiagLog API | 9.86 (+1.96) | 19.97 (+4.35) | 8,468 (+2,813) |
| JUL | Provider API | 7.30 (+3.98) | 13.50 (+7.04) | 6,452 (+3,360) |
| Logback | DiagLog API | 2.79 (+1.89) | 8.24 (+6.15) | 6,051 (+2,671) |
| Logback | Provider API | 4.26 (+3.75) | 9.32 (+8.23) | 5,944 (+4,200) |
| Log4j 2 | DiagLog API | 11.57 (+2.46) | 25.92 (+7.17) | 12,400 (+3,033) |
| Log4j 2 | Provider API | 12.37 (+6.75) | 25.28 (+13.44) | 12,661 (+6,873) |
| Apache Commons Logging through JUL | DiagLog API | 9.79 (+1.89) | 19.78 (+4.85) | 8,508 (+2,883) |
| Apache Commons Logging through JUL | Provider API | 9.47 (+3.67) | 19.17 (+7.36) | 7,836 (+4,300) |
| TinyLog | DiagLog API | 1.87 (+1.49) | 4.00 (+3.21) | 3,607 (+2,211) |
| TinyLog | Provider API | 4.28 (+3.69) | 9.09 (+7.67) | 5,420 (+3,528) |
<!-- diaglog-benchmarks:end -->

Stack depth, VM, concurrency, provider configuration and the destination affect these measurements. Repeat
the trials with a representative destination before using the figures to set a latency or memory budget.
[Reproduce the benchmarks and render this report](runtime-qualification.md#measure-cpu-allocation-tail-latency-and-contention)

## Examples and native execution

The build compiles and runs the logging, instance attribution, retention and structured-context examples.
It runs the published DuckDB queries against the tutorial recording and asserts the original line and tenant counts.
The GraalVM Native Image runtime smoke test checks that a call has no captured location with the default
configuration and that a deferred record retains its original class and method when capture is enabled. DiagLog
uses `StackWalker` to read frame names without retaining class references or requiring application reflection
registration in that test. The test runs with strict reachability and missing-registration diagnostics.
File and line information depends on what the image makes available.

All performance figures above come from JVM runs. Native Image has its own compilation and optimization model,
so measure the native executable if location capture is part of its workload. The CLI and viewer also have
separate Native Image suites. [Qualification and reproduction commands](runtime-qualification.md)
