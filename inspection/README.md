# DiagLog inspection library

Use this library when Java code needs to write a native DiagLog recording or inspect one or more log files. Start with
the [compact recording example](../docs/users/scope-profiling.md#start-with-ordinary-scoped-logging) if your application already uses
DiagLog. For interactive or scripted inspection, the [desktop viewer](../viewer/README.md) and
[command line](../cli/README.md) already provide the common operations.

This module owns the versioned normalized event, compact text and JSON Lines sinks, deterministic bounded reorder,
effective-context replay, typed selection, and shared renderers used by every DiagLog inspection interface.

Applications can select `TextDiagSink` for human-readable, scope-aware logs or `JsonLinesDiagSink` for full
timestamp precision and thread coordinates. [Compact text layout](../docs/users/compact-text-layout.md)

## Supported inputs

The CLI and viewer select a reader from the first nonblank line in each original file. The same command can read
files with different supported layouts, independently of their extensions.

| Input | Recognized first line | Evidence available |
| --- | --- | --- |
| Compact DiagLog text | `# diaglog-text/2 …` | Original run and sequence, millisecond UTC occurrence time, scope links, typed context and failures. |
| Native DiagLog JSON Lines | One versioned event object per line | Scope-aware evidence with original thread information and full recorded timestamp precision. |
| Two-line JUL console | English `SimpleFormatter` date or DiagLog UTC header, then `WARNING: …` | Delivery date and source category, or original time and sequence when present in the recognized DiagLog layout. |
| Logback or Log4j 2 plain text | `2026-12-05 12:07:11,020 [worker] WARN example.Loader - retrying` | Delivery time, displayed thread and logger, level, message and continuation text. |
| Log4j 2.26 UTC console | `2026-12-05T18:48:10.835575896Z main ERROR rejected orders` | UTC delivery time, thread, level, and message, with an empty logger field. |
| Spring Boot plain text | `2026-12-05T12:07:11.020+01:00 WARN 736 --- [worker] example.Loader : retrying` | The same provider evidence, with the header's explicit offset and optional application label recognized. |

Ordinary provider logs are recognized from the first event, so their rolled files can begin with an event.
If a compact DiagLog rotation begins with an event, supply its known run ID using `--compact-run` to infer
the layout, or supply the original declaration using `--compact-header`.
[Header fields and column map](../docs/users/compact-text-layout.md#decode-the-compact-header) ·
[Recover a compact rotation](../docs/users/compact-text-layout.md#read-a-rotation-without-a-preamble)

Logback and Log4j 2 text can also place the level before the thread. The plain Java console reader
accepts a time-only header such as
`12:07:11.020 [worker] WARN example.Loader -- retrying`. Supply the recording date with
`--input-date 2026-12-05`, using the same date for all undated files in that invocation. Handle files
that cross midnight as separate date ranges. Use `--input-zone` for timestamps without an explicit offset.
The default is the host's local zone. For ambiguous or invalid times around a daylight-saving transition,
supply the known numeric offset. Continuation lines and stack traces stay with the preceding header.

Ordinary provider observations support time, severity, category, and message queries. Structural operations
need a scope-aware recording. An abbreviated logger name is preserved as displayed. For a deployment-specific
column layout, pass `--input-layout` with typed fields and literal separators. Use `EOL` between physical lines.
[Custom provider layouts](../docs/users/cli-options.md#read-a-custom-provider-layout) ·
[Logback configuration](https://logback.qos.ch/manual/configuration.html) ·
[Log4j 2 Pattern Layout](https://logging.apache.org/log4j/2.x/manual/pattern-layout.html) ·
[Log4j 2 default configuration](https://logging.apache.org/log4j/2.x/manual/configuration.html) ·
[Spring Boot logging](https://docs.spring.io/spring-boot/reference/features/logging.html)

Exports identify the evidence in the `basis` field. `NATIVE` and `COMPACT_TEXT` carry original scope
coordinates, even across rotated segments with the same run identity. `JUL_OCCURRENCE` carries original
time and sequence within one file. `JUL_DELIVERY` and `PROVIDER_DELIVERY` carry delivery time and
physical source position. Keep the original file and header line when citing a result.

## Complete-block queries and effective context

Block selection follows scope openings identified by runtime and original sequence. A block query can
qualify an outermost scope from entries in any of its nested scopes. The combined result preserves the
restored order across operations. Split export uses that same order within each operation.
[Block query syntax and output naming](../cli/README.md#export-complete-operations)

Effective context is replayed from the original scope openings and recorded changes before event filtering.
The exported value can include fields absent from an individual event's delta. Inputs with a dropped or
unseen scope opening, incomplete provider fields, or separate thread snapshots that the recording profile
does not identify can limit what replay establishes. The structured export's `effectiveContext` is a
projection for inspection. Original recordings are the source for reordering and context replay.

## Streaming query state

`query --stream` passes settled events from the input reader and reorderer to a metadata predicate and an
incremental JSON Lines writer. It retains neither the complete ordered sequence nor the selected output.
The ordinary query still reads the complete recording before it renders a result.

The reorder estimate includes pending events and the last delivered sequence per runtime. Keep the lateness
window appropriate for the source's deferred writes. Native scope validation stores opening coordinates without
copying their context. It discards explicit scope closes and any remaining openings beneath a closed outermost scope.
A scope can log after reporting a failure while it is still live, so a failure alone does not free its opening.
Missing closures and many distinct runtimes can consume the budget. A later reference to an already closed opening fails in streaming mode. An automatic activation marker
can follow the closing record when accepting that record triggered the retention limit.

The reorder and opening trackers each enforce the estimated `--memory-budget` independently. The streaming
reader also caps physical lines before decoding, while the JUL reader limits the assembled message. Path and
glob expansion happens before reading and retains the matching paths. These bounds describe retained inspection
state. Peak process RSS also includes allocations for decoding and encoding a record, buffers and VM overhead.
The desktop viewer, the complete-document modes and effective-context queries still retain their input.

## Standalone qualification

The library and CLI tests exercise provider formats using local fixtures. To verify a live integration, capture
a successful request and a refusal from the application, then inspect the original provider output or native
recording.

An open-source release needs its own reproducible checks for malformed input, large records and recordings,
many ordering groups, delayed events, incomplete context, and identical results on the JVM and native build.
Measure time to first useful result, throughput and peak memory on representative inputs. The limits above
cover the streaming CLI profile. Large-file behavior for complete-document queries and the viewer remains open.

### Streaming measurements

A standalone Linux x86-64 run used original JUL and native JSON Lines files of 20,000 and 500,000 events.
Each input contains one runtime with 100 events per second. Native input includes one request opening and
close per 100 events. Both executables used a two-second reorder window, a 1 MiB estimated state budget and
a 128 MiB maximum heap. Sparse queries select one row per 10,000 events. Full queries select every row.
The command streamed stdout to a consumer that counted rows and hashed the bytes.

Each cell reports first-row latency in milliseconds, total seconds, and peak process RSS in MiB.

| Input and match rate | 20,000 JVM | 20,000 native | 500,000 JVM | 500,000 native |
| --- | ---: | ---: | ---: | ---: |
| JUL, sparse | 353 ms / 0.495 s / 141 MiB | 271 ms / 0.396 s / 52 MiB | 330 ms / 1.353 s / 171 MiB | 274 ms / 2.809 s / 53 MiB |
| JUL, all | 346 ms / 0.616 s / 203 MiB | 271 ms / 0.448 s / 51 MiB | 314 ms / 2.079 s / 236 MiB | 261 ms / 4.243 s / 54 MiB |
| Native JSON Lines, sparse | 351 ms / 0.594 s / 145 MiB | 272 ms / 0.443 s / 54 MiB | 409 ms / 2.060 s / 179 MiB | 271 ms / 3.980 s / 54 MiB |
| Native JSON Lines, all | 341 ms / 0.675 s / 187 MiB | 268 ms / 0.489 s / 53 MiB | 366 ms / 2.788 s / 215 MiB | 266 ms / 5.392 s / 53 MiB |

The 500,000-record inputs were about 37 MB for JUL and 213 MB for native JSON Lines. The JVM and
compressed native CLI produced byte-identical results for each input and filter. The compressed
native executable delivered a first row
faster in these runs, and the JVM finished each 500,000-record scan sooner. These single-run observations
include process startup and output consumption. Qualify other runtime counts, scope counts and lateness
windows before choosing a release budget.
