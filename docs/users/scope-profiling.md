# Profile diagnostic scopes

Diagnostic scopes can answer two questions after a run. How often did an operation happen, and how much time
did it spend in its own work versus the nested operations it called? If the log already records scope openings
and closes, the CLI and viewer can estimate wall time from that log. Enable the live profiler when you need
monotonic timing, thread CPU time, call-site grouping, or measurements of scopes whose history is discarded.

The compact import example supplies a reproducible timeline, two original layouts, and a checked-in CLI
profile. It records selected boundaries at the levels supplied by the application.
[Compact import project](../../examples/compact-import/README.md)

## Start with ordinary scoped logging

An import reads two order files and a product index. Both readers use the diagnostic scope name `read`.
The order reader opens a nested `decode` scope. The filename lives in context, so each invocation can be found
without putting the filename in the operation name. The example uses short waits to stand in for I/O.

<!-- snippet: path=inspection/src/test/java/example/diaglog/ScopeProfilingExample.java region=import-orders -->
```java
    private static void importOrders(final DiagLogger log) throws InterruptedException {
        try (DiagScope job = log.with("job", "import-42").openScope("import orders")) {
            readOrders(log.with("file", "north.csv"));
            readOrders(log.with("file", "south.csv"));
            readIndex(log.with("file", "products.idx"));
            log.info("order import complete");
        }
    }

    private static void readOrders(final DiagLogger log) throws InterruptedException {
        try (DiagScope file = log.openScope("read")) {
            TimeUnit.MILLISECONDS.sleep(12);
            try (DiagScope decoding = log.openScope("decode")) {
                TimeUnit.MILLISECONDS.sleep(8);
                log.info("orders decoded");
            }
        }
    }

    private static void readIndex(final DiagLogger log) throws InterruptedException {
        try (DiagScope index = log.openScope("read")) {
            TimeUnit.MILLISECONDS.sleep(5);
            log.info("product index loaded");
        }
    }
```

For this run, application startup selects a compact text destination and
`DiagLoggingConfiguration.builder().recordScopeBoundaries(true).build()`. That setting writes every admitted
scope opening and actual close, including quiet operations. The application code stays the same when you switch
the destination or enable live measurements. [Recording settings](configuration.md#choose-inspection-evidence)

## Read the compact log and report

[Download the complete .log recording](../examples/scope-profile.log). The CLI recognizes the layout from the
header. These lines show the first `read` and its nested `decode`, then the opening of the second `read`.

```text
# diaglog-text/2 message-first space bare "import-example"
2026-12-05T18:38:34.446Z OPEN #1 - diaglog.scope - "scope opened: import orders" {"set":{"job":"import-42"}}
2026-12-05T18:38:34.637Z OPEN #2 #1 diaglog.scope - "scope opened: read" {"set":{"file":"north.csv"}}
2026-12-05T18:38:34.649Z OPEN #3 #2 diaglog.scope - "scope opened: decode" {"set":{"file":"north.csv"}}
2026-12-05T18:38:34.658Z INFO #4 #3 example.diaglog.ScopeProfilingExample - "orders decoded" {"set":{"file":"north.csv"}}
2026-12-05T18:38:34.661Z CLOSE #5 #3 diaglog.scope - "scope closed: decode"
2026-12-05T18:38:34.662Z CLOSE #6 #2 diaglog.scope - "scope closed: read"
2026-12-05T18:38:34.662Z OPEN #7 #1 diaglog.scope - "scope opened: read" {"set":{"file":"south.csv"}}
```

Each opening has its own sequence in the recording run. The reader pairs a close with that opening using the
run identity and scope sequence. The parent link on the opening places the invocation in the tree.
Opening `#3` belongs to `#2`. Closing event `#5` points back to opening `#3`.
The first read took 25 ms from opening `#2` to closing event `#6`. Its decode took 12 ms, leaving 13 ms of
exclusive time in this read. The second read starts at `#7`. A recursive read would also have its own opening
and matching close, even with the same display name.

```sh
diaglog profile scope-profile.log
```

```text
     Calls        Wall        Self  Scope
         2       21 ms       21 ms  decode
         1      243 ms      191 ms  import orders
         3       52 ms       31 ms  read
```

The report groups observations by **scope name** across the supplied recordings. The two order-file reads and
the index read make one row with three calls. Choose distinct stable names such as `read orders` and `read index`
when you want separate rows in the recording report. The viewer's **Scope profile…** uses the same calculation
for the current query result. Use complete blocks when narrowing a recording for a profile.

- **Calls** counts the observed openings. Each invocation contributes at most one duration to each total.
- **Wall** measures the opening through the close, including nested work.
- **Self** subtracts time spent in direct children. Overlapping child intervals are subtracted once.
- **CPU** and **Self CPU** appear when the recording contains opening-thread CPU timings.

A dash means no call contributed a timing. An asterisk marks a total computed from only some of the observed
calls. For example, an opening without its close counts as a call but contributes no wall time. A child with
an incomplete interval also makes its parent's estimated self time unavailable. A child missing from the
recording altogether can make the estimated self time too high. Inclusive totals for recursive or concurrent
calls can exceed elapsed time for the whole job.

The table shortens long scope names. Use `--format tsv` for full names, exact durations and per-column
timing counts. An `--out` destination uses TSV by default.

```sh
diaglog profile scope-profile.log --format tsv --out scope-times.tsv
```

In TSV, `*_samples` counts the calls that contributed a duration to that column. For example, if two of
three observed calls have valid closes, `inclusive_samples` is 2. These counts describe completed lifetime
measurements. DiagLog reads the two boundaries and computes the difference without periodic stack sampling.

## Record only the scopes you want to profile

Use `openScope(level, name)` or a convenience method such as `openDebugScope(name)` to record
selected boundaries. Use `loggedDebug(name, body)` when the body fits in a lambda. In the runnable
compact import example, `read` gets DEBUG boundaries and `decode` gets TRACE
boundaries. The `applyIntAsInt` call passes an `int` into the scoped body and returns its `int` result.

<!-- snippet: path=examples/compact-import/src/example/diaglog/CompactImportExample.java region=profile-selected-scopes -->
```java
        log.loggedDebug(
            "read",
            () -> {
                now.updateAndGet(time -> time.plusMillis(6));
                final int padding = log.logged(DiagLevel.TRACE, "decode").applyIntAsInt(
                    4,
                    milliseconds -> {
                        now.updateAndGet(time -> time.plusMillis(milliseconds));
                        log.info("rows | decoded");
                        return milliseconds / 2;
                    }
                );
                now.updateAndGet(time -> time.plusMillis(padding));
            }
        );
```

The example also uses `loggedDebug` for a quiet index check. It has two DEBUG boundaries and
no message records of its own, so its elapsed time appears in the profile without an activation.
[Compact recording](../../examples/compact-import/log/message-first.log) ·
[CLI profile](../../examples/compact-import/output/profile.tsv)

## Opt in to the runtime profiler

Use the same `importOrders(log)` code and configure a profiler at startup. The second run of the example turns
on thread CPU timing and opening-site grouping.

<!-- snippet: path=inspection/src/test/java/example/diaglog/ScopeProfilingExample.java region=live-profiler -->
```java
        final DiagScopeProfiler profiler = DiagScopeProfiler.create(
            16, /* threadCpu= */ true, /* openingSite= */ true
        );
        recordRun(Path.of(paths[1]), "measured-import-example", profiler);
        final List<DiagScopeProfiler.Statistics> report = profiler.snapshot();
```

The startup code chooses the sink and profiler. The first run supplies no profiler. The second uses the
collector above.

<!-- snippet: path=inspection/src/test/java/example/diaglog/ScopeProfilingExample.java region=recording -->
```java
        final DiagLoggingConfiguration.Builder configuration = DiagLoggingConfiguration.builder().recordScopeBoundaries(
            true
        );
        if (profiler != null) {
            configuration.profiler(profiler);
        }
        try (
            TextDiagSink sink = new TextDiagSink(
                Files.newBufferedWriter(file), runId, DiagTextLayout.defaults(), /* closeWriter= */ true
            )
        ) {
            final DiagLogger log = DiagLogManager.create(configuration.build(), sink).logger(
                ScopeProfilingExample.class
            );
            importOrders(log);
        }
```

`snapshot()` returns cumulative rows. The example prints their durations in milliseconds.

```text
Scope          Site          Calls   Wall ms   Self ms    CPU ms  Self CPU
decode         readOrders        2     17.24     17.24      0.79      0.79
read           readOrders        2     50.61     33.36     10.09      9.30
read           readIndex         1      5.81      5.81      0.35      0.35
import orders  importOrders      1     64.48      8.06     12.21      1.76
```

Here the live profiler groups by **name and opening stack frame**. The two order-file reads opened at the same
line in `readOrders`, so they share a row. The index read opened at a different site and gets another row.
The example prints only the method name. In an exporter, use `row.openingSite()` to retain the class, method,
and source line when the VM provides them. With opening-site capture disabled, live grouping also uses the
name alone. Recursive invocations opened at the same site contribute separately to the count and time of that group. The group cap bounds the number of names
and sites tracked individually, with one overflow row for additional groups.

The live profiler reads Java's monotonic elapsed-time clock once at opening and once at closing. Java returns
nanoseconds as a unit. The actual resolution depends on the JVM and host, and the display rounds durations
to practical units. Compact text timestamps alone give millisecond-resolution wall-time estimates. An existing
recording with complete boundaries can be profiled offline without enabling the live collector.
[Java elapsed-time clock](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/lang/System.html#nanoTime())

CPU timing and opening-site capture are independent options. For live wall time alone, pass
`DiagScopeProfiler.create(128, false, false)`. CPU timing adds a JVM CPU-time read at each boundary.
It measures the opening platform thread. Self CPU subtracts children on that thread. Work on attached
worker threads contributes to their own scopes. CPU timings can be unavailable, for example on virtual
threads. Opening-site capture adds one stack walk per opening.
[Java thread CPU timing](https://docs.oracle.com/en/java/javase/17/docs/api/java.management/java/lang/management/ThreadMXBean.html)

Take a snapshot from a scheduled reporter or an on-demand diagnostics handler. Reads are consistent with
concurrent completions and the counters stay cumulative. An interval exporter can subtract its last successfully
exported snapshot using one serialized exporter. Reset that baseline if the profiler instance changes.

When both the profiler and boundary recording are enabled, compact text and native JSON Lines also carry
`scopeTiming` on the close record. CLI and viewer reports use those measurements where present, with the same
name grouping shown above. Use the live snapshot for call-site grouping.

## Run both versions

From a [contributor checkout](../contributors/contributor-guide.md#source-setup), run:

```sh
./gradlew :inspection:runScopeProfilingExample :cli:installDist
./cli/build/install/diaglog/bin/diaglog profile inspection/build/scope-profile.log
./cli/build/install/diaglog/bin/diaglog profile inspection/build/scope-profile-measured.log
```

The Gradle example prints the live snapshot and writes both logs. Scope names and call counts are reproducible.
Durations and CPU availability depend on the run. Ordinary provider text remains useful for searching and
troubleshooting. Scope profiling requires the opening and closing records from a scope-aware layout.
[Supported inputs](../../inspection/README.md#supported-inputs)
