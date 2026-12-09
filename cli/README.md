# DiagLog command line

Use `diaglog` when the order of lines in a file differs from the order in which events happened. The command
reconstructs the timeline from timestamps and sequence numbers in native DiagLog records and
[compact text recordings](../docs/users/compact-text-layout.md). It can also select a
time window, an operation, or a particular failure and export the matching events. The
[recording tutorial](../docs/users/tutorial.md#produce-native-inspection-input) shows how to create a native recording.

[All CLI options](../docs/users/cli-options.md) · [Compact text header and column map](../docs/users/compact-text-layout.md#decode-the-compact-header)

## Install and try it

Unpack a [JVM distribution](https://github.com/2pi-expressions/diaglog/releases) and run its `bin/diaglog`
launcher with Java 17 or newer, or place a native executable for your platform on your PATH. On Windows the JVM
launcher is `bin\diaglog.bat`. Download the
[compact import log](../examples/compact-import/log/message-first.log) and query a file.

```sh
diaglog query --context file=north.csv --format markdown --full-context message-first.log
```

To build the command from source, follow the
[contributor setup](../docs/contributors/contributor-guide.md#source-setup) and run `./gradlew :cli:installDist`
or `./gradlew :cli:nativeCompile :cli:nativeTest`. These put the respective launchers in
`cli/build/install/diaglog/bin/` and `cli/build/native/nativeCompile/`.

Quote globs so the command can expand them. If deferred events arrive later than the configured window,
increase `--max-lateness` and check the memory budget before retrying.
[Supported input profiles](../inspection/README.md) · [Query guide](../docs/users/query-guide.md)
[Runnable examples and exports](../examples/README.md)

## Investigate one operation

Use a known context key and value to narrow the [checkout failure recording](../docs/examples/query-events.jsonl)
to one operation.

```sh
diaglog query --min-level error --context tenant=north --full-context query-events.jsonl
```

Look for `gateway timeout` with original file and line coordinates. Apply more criteria with
`--category`, `--message`, `--from`, `--until`, `--within-scope`, `--after`, and `--before`.
`--full-context` works with all ordinary filters and each output format. JSON Lines, JSON, and YAML add a
typed `effectiveContext` object while preserving the original context deltas. Markdown displays recovered
fields in the event detail. A filtered export can omit the opening records used to recover those fields.

## Export complete operations

```sh
diaglog query --block-min-level warn --block-activation any \
    --context tenant=north --full-context --out investigation.jsonl query-events.jsonl
```

`--block-min-level` sets an inclusive severity threshold such as `warn`, `error`, or `fatal`.
`--block-activation` takes `automatic`, `explicit`, or `any`. Either configured criterion qualifies a
block by default. Use `--block-match-all` to require both. Evidence can come from different entries in the
block or its descendants. Ordinary filters require at least one matching entry in the block. Once a block
qualifies, output includes all its available entries and nested blocks in original order, including entries
outside the row filters' time window. An unscoped entry never qualifies as a block.

| Destination | Example | Result |
| --- | --- | --- |
| Combined file | `--out investigation.jsonl` | One ordered file across all matching blocks |
| Directory | `--out-dir results --format json` | `results/block-0001.json`, then one file per remaining block |
| Base filename | `--split --out service.errors.jsonl` | `service.errors-0001.jsonl`, with the index before the last extension |
| Custom filename | `--out-pattern 'results/service-{index}.md' --format markdown` | `results/service-0001.md`, then one file per remaining block |

Numbering starts at one in block opening order. An empty split result creates no files. Each split file is
staged before replacement. An I/O failure can leave earlier successful files, and existing files beyond the
current result count are kept. Use a new directory for a self-contained result set.

Block selection requires scope openings from a compact DiagLog recording or native JSON Lines. Activation
queries require recorded activation events. Older files can still be searched by severity and scope.
A plain JUL console recording supports the ordinary metadata filters.
[Context and order details](../inspection/README.md)

## Stream a large recording

Use `query --stream` to receive JSON Lines as matching events settle in time and sequence order. It reads the
original JUL or native recording directly. Filter by time, severity, category or message when you need to
look through a long recording without retaining the complete result.

```sh
diaglog query --stream --min-level warn --format jsonl app.log
```

For a native recording, this mode still checks that records refer to observed, unclosed structures when they
claim an opening. This includes events the filters exclude. For inherited `--context` matches, `--full-context`
or a document format such as Markdown, use the ordinary query. A successful streaming query with no matches
emits no rows.

The first match is flushed as soon as the reorder window permits. If a later record fails validation or exceeds
a limit, the process exits nonzero and reports the issue on stderr. Stdout may already hold a result prefix,
so check the exit status before treating it as complete. Use `--out FILE` when a successful query must atomically
replace an output file. That mode requires support for atomic moves on the destination filesystem.

The reorder state and retained opening coordinates each use the estimated `--memory-budget` limit. A single
physical input line can contain at most 4,194,304 UTF-16 units in streaming mode. Limit the number of expanded
input paths as well when scanning many files. [Memory assumptions and qualification](../inspection/README.md#streaming-query-state)

## Inspect ordinary Java logs

```sh
diaglog query --min-level error --format markdown application.log
diaglog query --input-date 2026-12-05 --input-zone UTC --min-level warn console.log
```

Use `--input-date` when a Logback or Log4j 2 console header gives only a time of day. Use `--input-zone`
to interpret local timestamps from another host. Spring Boot headers with an offset use the written
offset. Supported JUL, Logback, Log4j 2, and Spring Boot logs can be searched directly by date, message,
category, and severity. [Supported headers and recorded fields](../inspection/README.md#supported-inputs)

Choose a standard reader by name with `--input-format`, such as `--input-format logback`. Use
`--input-layout 'delivery:iso level message'` to declare custom typed columns. Select a default with
`--input-separator` or write literal delimiters and `EOL` in the layout.
[Custom provider layout example](../docs/users/cli-options.md#read-a-custom-provider-layout)

## Inspect compact rotations

The first line of a compact DiagLog segment normally specifies the version, column options, and run ID.
If a rotation starts directly with an event, supply the run ID using `--compact-run` to infer the layout,
or supply that full line using `--compact-header`.
[Header fields and column map](../docs/users/compact-text-layout.md#decode-the-compact-header) ·
[Recover a compact rotation](../docs/users/compact-text-layout.md#read-a-rotation-without-a-preamble)

## Profile recorded scopes

```sh
diaglog profile scope-profile.log
diaglog profile scope-profile.log --format tsv --out scope-times.tsv
```

Try it with the [compact sample log](../docs/examples/scope-profile.log). The report counts invocations
and shows inclusive and exclusive wall time in an aligned table. CPU columns appear when CPU timings are
available. TSV preserves full labels, exact durations, and timing counts. Standard output defaults to the
table. An explicit `--out` destination defaults to TSV and also accepts `--format table`.
[Worked scope profiling example](../docs/users/scope-profiling.md)
