# JVM runtime and benchmark results

DiagLog exercises JUL, Logback, Log4j 2, Apache Commons Logging through JUL, and TinyLog in separate JVMs.
Each suite checks what reaches the provider's configured destination. The coverage report shows which lines and
branches those tests exercise, and which cases still need evidence. [Coverage gaps](coverage-gaps.md)

## Behavior and resource bounds

- Native and DiagLog calls preserve their concrete severity, original sequence, scope and throwable. A native
  failure releases retained records in order, and the eight-worker tests check isolation and sequence uniqueness
  across 1,024 requests per provider.
- Opt-in call-site capture identifies the producer through the DiagLog and direct provider paths, including when
  the record is delivered later. The JVM tests also exercise a generated Spring proxy frame.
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
Gradle 9.9.1 launched JMH 1.37 with 1 producer thread and 1 fork.
The benchmark used JDK 25.0.5.1 (OpenJDK 64-Bit Server VM).
Each trial used 3 warm-up iterations of 250 ms and 4 measurement iterations of 250 ms.
The provider routes include synchronous dispatch to an in-memory destination. Disk and network I/O are outside the trials.

### Logging dependencies resolved for the trials

The JUL implementation ships with the JDK shown above. The listed modules are the logging libraries and bindings on each route's classpath.

| Route | Resolved logging modules |
| --- | --- |
| Core runtime | `org.slf4j:slf4j-api:2.0.20`, `org.slf4j:slf4j-nop:2.0.20` |
| JUL | `org.slf4j:slf4j-api:2.0.20`, `org.slf4j:slf4j-jdk14:2.0.20` |
| Logback | `ch.qos.logback:logback-classic:1.6.8`, `ch.qos.logback:logback-core:1.6.8`, `org.slf4j:slf4j-api:2.0.20` |
| Log4j 2 | `org.apache.logging.log4j:log4j-api:2.26.1`, `org.apache.logging.log4j:log4j-core:2.26.1`, `org.apache.logging.log4j:log4j-slf4j2-impl:2.26.1`, `org.slf4j:slf4j-api:2.0.20` |
| Apache Commons Logging through JUL | `commons-logging:commons-logging:1.3.5`, `org.slf4j:slf4j-api:2.0.20`, `org.slf4j:slf4j-jdk14:2.0.20` |
| TinyLog | `org.slf4j:slf4j-api:2.0.20`, `org.slf4j:slf4j-nop:2.0.20`, `org.tinylog:tinylog-api:2.7.0`, `org.tinylog:tinylog-impl:2.7.0` |

### Core runtime

| Workload | Million operations/s | Sampled p99 (µs) | Allocated bytes/op |
| --- | ---: | ---: | ---: |
| Immediate event | 27.848 | 0.070 | 16 |
| Successful operation discarding debug history | 3.249 | 0.768 | 1,200 |
| Scope with deferred history and activation | 1.099 | 2.068 | 3,248 |

### Provider baseline with call-site capture disabled

DiagLog leaves call-site capture off by default. This is the usual setup when a logging layout does not request caller location.
The DiagLog path starts at DiagLog's API. The direct path starts at the provider's API and still uses the DiagLog adapter.
Both paths use the same destination.

The median describes a typical call. The p99 is the threshold met by about 99% of sampled calls.
Allocation is the average number of bytes allocated per call in a separate throughput trial.

| Provider | Call path | Median (µs) | p99 (µs) | Allocated bytes/op |
| --- | --- | ---: | ---: | ---: |
| JUL | DiagLog | 7.000 | 13.760 | 5,391 |
| JUL | Direct provider | 3.168 | 9.088 | 2,946 |
| Logback | DiagLog | 0.870 | 2.540 | 3,280 |
| Logback | Direct provider | 0.410 | 0.890 | 1,592 |
| Log4j 2 | DiagLog | 8.656 | 21.665 | 9,506 |
| Log4j 2 | Direct provider | 5.576 | 13.370 | 5,526 |
| Apache Commons Logging through JUL | DiagLog | 7.080 | 14.016 | 5,247 |
| Apache Commons Logging through JUL | Direct provider | 5.648 | 13.520 | 3,432 |
| TinyLog | DiagLog | 0.380 | 1.021 | 1,328 |
| TinyLog | Direct provider | 0.470 | 1.140 | 1,800 |

### Call-site capture enabled and its added cost

With capture enabled, DiagLog walks the stack of the thread making the logging call.
It skips logging and infrastructure frames to keep the first application frame available, usually including the class, method, file and line.
You can opt in with `DiagLoggingConfiguration.builder().captureCallSite(true)`.
The runtime walks the stack when it receives the message, even if buffering eventually discards it.
A retained record keeps its origin if written later. Capture also covers direct provider calls when the DiagLog adapter runs on the calling thread.
A throwable can carry its own stack trace, separate from the logging call site.

Each cell shows the enabled result and the signed difference from the baseline above. Differences are calculated before rounding.
A negative difference can occur because timing samples vary between trials.

| Provider | Call path | Median (µs) | p99 (µs) | Allocated bytes/op |
| --- | --- | ---: | ---: | ---: |
| JUL | DiagLog | 8.928 (+1.928) | 17.600 (+3.840) | 8,236 (+2,846) |
| JUL | Direct provider | 6.856 (+3.688) | 14.162 (+5.074) | 6,450 (+3,504) |
| Logback | DiagLog | 2.520 (+1.650) | 8.013 (+5.473) | 5,980 (+2,700) |
| Logback | Direct provider | 4.008 (+3.598) | 9.418 (+8.528) | 5,594 (+4,002) |
| Log4j 2 | DiagLog | 11.696 (+3.040) | 27.671 (+6.005) | 12,427 (+2,922) |
| Log4j 2 | Direct provider | 12.160 (+6.584) | 24.384 (+11.014) | 12,511 (+6,985) |
| Apache Commons Logging through JUL | DiagLog | 9.008 (+1.928) | 18.976 (+4.960) | 8,218 (+2,971) |
| Apache Commons Logging through JUL | Direct provider | 9.296 (+3.648) | 20.224 (+6.704) | 7,220 (+3,788) |
| TinyLog | DiagLog | 1.880 (+1.500) | 4.434 (+3.413) | 3,472 (+2,144) |
| TinyLog | Direct provider | 3.940 (+3.470) | 8.916 (+7.776) | 5,264 (+3,464) |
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
