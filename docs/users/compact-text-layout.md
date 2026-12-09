# Read and configure compact DiagLog text

If you have a file to inspect, start with the [header and column map](#decode-the-compact-header).
Applications that write compact text choose the layout when configuring their destination.

Choose a shared `DiagTextLayout` at application startup. Each destination can use a different layout for the same
events. Start with `DiagTextLayout.defaults()` and select the options that matter for that destination.

| Method | Default | Other choice |
| --- | --- | --- |
| `withPayloadOrder` | `MESSAGE_FIRST` | `CONTEXT_FIRST` |
| `withSeparator` | `SPACE` | `PIPE` |
| `withQuoting` | `AUTOMATIC` | `ALWAYS` |

Each method returns a layout with one option set. You can call them in any order. Repeating a method selects
its latest value. Automatic quoting writes safe text bare. The `ALWAYS` option quotes every text value.
The exception column follows the message and context in either payload order.

## Select a destination at startup

Use the inspection module's `TextDiagSink` as the common destination. Give it a writer for a fresh physical
segment and a run identity unique to the source and run, such as `farm/550e8400-e29b-41d4-a716-446655440000`.
Reuse that identity across rotations. Here `textWriter` is the application's open writer and `runId` is its
startup identity. Close the sink at shutdown.

```java
final DiagTextLayout layout = DiagTextLayout.defaults()
    .withPayloadOrder(DiagTextLayout.PayloadOrder.CONTEXT_FIRST)
    .withSeparator(DiagTextLayout.Separator.PIPE)
    .withQuoting(DiagTextLayout.Quoting.ALWAYS);
final var textSink = new TextDiagSink(textWriter, runId, layout, /* closeWriter= */ true);
DiagLogging.initialize(owner, configuration, textSink);
```

For a JUL-owned destination, give a dedicated handler to `JulTextDestination` and pass that destination to
`DiagLogging.initialize(...)` as the sink. It publishes selected DiagLog records directly to the handler.
By default it sets that handler to `Level.ALL` and clears its custom filter. JUL still owns encoding, writing
and rotation. For direct JUL calls, register `destination.captureNative(manager.providerCapture())` once on the
producing thread. JUL logger settings still determine which direct JUL calls reach that capture point.

An application can retain the handler settings with `Filtering.RESPECT`. `RESPECT_AND_REPORT` also reports
selected records refused by the handler's loggability check to its JUL error manager. Filtering out a scope
opening can leave an emitted record with a missing reference. Use `DISABLE` for a recording that should preserve
everything DiagLog selects. When using `JulDiagLog.wrapWithText(...)` with events forwarded through JUL loggers,
configure those loggers to admit the selected records as well.

Use `JsonLinesDiagSink` when the destination needs full time precision and thread information. Use the
[provider setup guide](provider-layouts.md) for backend-specific patterns and legacy text profiles.

## Decode the compact header

The compact writer starts a fresh segment with a format declaration, also called the header or preamble.
It tells the reader how to split and interpret the event lines that follow. The reader gets the standard
column positions from the format version. For a rolled file missing this line, `--compact-run` supplies
the run ID and lets the reader infer the layout. `--compact-header` supplies the complete declaration.

```text
# diaglog-text/2 message-first space bare "import-example"
```

| Part of the declaration | What it controls |
| --- | --- |
| `# diaglog-text/2` | Selects version 2 of the compact format, with a single column for either message severity or a structural event type. Copy the leading `#` too. |
| `message-first` | Put the message before the context fields. Use `context-first` when the recorded fields come before the message. This choice affects only those two columns. |
| `space` | Separate complete columns with a space. With `pipe`, the separator is ` \| ` (space, pipe, space). Separators inside a quoted string or a JSON object belong to that value. |
| `bare` | Simple text values may appear without quotes. Text such as `"orders decoded"` uses JSON quotes. With `quoted`, the logger, call site, and message are always quoted when present. |
| `"import-example"` | Run ID, always a quoted string. Each fresh run has its own ID. Rotations of that run reuse it so that the reader can connect events and scopes across files. |

### Map a log line to its columns

Here is event `#4` from the [compact sample log](../examples/scope-profile.log) under the declaration above.

```text
2026-12-05T18:38:34.658Z INFO #4 #3 example.diaglog.ScopeProfilingExample - "orders decoded" {"set":{"file":"north.csv"}}
```

| Position | Column | Value in this example |
| --- | --- | --- |
| 1 | Occurrence time | `2026-12-05T18:38:34.658Z`, in UTC with millisecond precision |
| 2 | Type | `INFO`, the severity of this message. A scope opening here would say `OPEN`. |
| 3 | Sequence | `#4`, the event's original order within its run |
| 4 | Scope | `#3`, the sequence of the opening that contains this event |
| 5 | Logger | `example.diaglog.ScopeProfilingExample` |
| 6 | Call site | `-`, because this event carries no source location |
| 7 | Message | `"orders decoded"`, read as one text value |
| 8 | Context fields | `{"set":{"file":"north.csv"}}`, an addition or replacement for the key `file` |
| 9 | Exception | Omitted here. When present, this column is a JSON object containing the exception type, message, stack, cause and suppressed exceptions. |

With `context-first pipe quoted`, the same event would be written as follows. Positions 7 and 8 switch, and
the first six columns keep their meanings. An exception still comes last.

```text
# diaglog-text/2 context-first pipe quoted "import-example"
2026-12-05T18:38:34.658Z | INFO | #4 | #3 | "example.diaglog.ScopeProfilingExample" | - | {"set":{"file":"north.csv"}} | "orders decoded"
```

The scope column on an opening points to its parent. The opening's own sequence becomes the new scope ID.
A `-` in the scope column means there is no containing scope. Context objects use `set` for additions or
replacements, `remove` for removed keys, and `provider` for optional attributes from the logging backend.
Message-first logs omit absent trailing context and exceptions. A `-` holds a column open when another
column follows, including an absent context value before a message in context-first logs.

A structural type is one of `OPEN`, `CLOSE`, `FAIL`, `CONTEXT`, `GAP`, `AUTO`, and `ACTIVATE`.
An opening or closing with a level other than TRACE appends the level to the kind, for example
`OPEN/DEBUG` or `CLOSE/DEBUG`.
[Compact import recording](../../examples/compact-import/log/message-first.log)
A `FAIL` records a reported scope failure. A message may also carry an exception.
`scope.changeContext(...)` can emit a standalone `CONTEXT` record. Context attached to a scope opening
or to a message travels on that record. Inspection reconstructs the internal delivery level of structural
tokens for severity queries. `AUTO` records activation by threshold or retention policy. `ACTIVATE` records an
explicit transition. Their messages explain the reason and their scope identifies the activated block.
Version 1 recordings place severity in the type column and add the record kind immediately after the
sequence. For example, `WARN #4 ENTRY #3` describes a warning message. Use the header with
`# diaglog-text/1` for that layout. Older recordings can lack activation markers.

To include JUL-native details, create the destination with `JulTextDestination.withProviderFields(...)` and
`layout::formatWithProvider`. The adapter supplies the backend name, level label and integer level. A direct
JUL call can also supply its source class and method as `callSite`. DiagLog's captured stack frame takes precedence
in `AT`. A provider adapter can supply its own typed fields through the same renderer. Inspection exports those
fields as `providerFields` separately from the diagnostic context used for scope queries.

A text token can be bare if it is nonempty, differs from the reserved `-`, and uses only
`[A-Za-z0-9_.$/:()<>@+-]`. Common Java class names and source locations qualify. A location such as
`example.Native.call(Native Method)` needs JSON quoting because it contains a space. DiagLog prepares both
representations of its logger name at construction and shares them with contextual handles. It renders the message
and call site from each record. Strings inside context and exceptions always use JSON quoting.

A pipe outside a complete token is a separator in pipe mode. A pipe inside a string is data. Escape sequences
keep newlines, terminal controls and Unicode line separators within one physical record. An empty message
is `""`. A literal hyphen is `"-"`. A context key can be added with a JSON null, added with the text `"null"`,
or removed.

The layout follows OpenTelemetry's separation of a message body and typed attributes. JSON provides the
payload representation. The versioned columns and scope links are the DiagLog text format.
[OpenTelemetry logs data model](https://opentelemetry.io/docs/specs/otel/logs/data-model/) ·
[JSON strings](https://www.rfc-editor.org/rfc/rfc8259.html#section-7)

## Inspect original files

Give the [CLI](../../cli/README.md) or [viewer](../../viewer/README.md) the original segments, including the file that
contains the opening of the scope you want to inspect. For example, pass every matching rotation to the CLI.

```text
diaglog query --full-context --format markdown 'logs/farm*.diaglog'
```

Complete inspection of compact segments sorts numerically by sequence within each run, even when a wall clock
moves backward. The memory budget applies to the events retained for ordering. Streaming inspection and
complete queries mixing recording profiles use the configured lateness window. You can concatenate compact
segments with their preambles intact. The reader retains each record's physical file and line.
[Resource and format details](../../inspection/README.md)

### Read a rotation without a preamble

An external rotator or an extracted slice can leave a compact file beginning directly with an event. Its fixed
columns identify the record as DiagLog text. If you know the run ID, pass it with `--compact-run`.
The reader infers the separator, version, and payload order from the first event in each headerless file
and accepts both legal ways to quote text.

```sh
diaglog query --full-context --format markdown --compact-run import-example service.log.2 service.log.1
```

To specify the layout exactly, use `--compact-header`. Copy the whole format declaration from a segment
of the same run and layout, including the leading `#` and the double quotes around the run ID. In a POSIX
shell such as Bash, wrap the whole line in single quotes so it reaches `diaglog` as one argument.

```sh
diaglog query --full-context --format markdown \
  --compact-header '# diaglog-text/2 message-first space bare "import-example"' \
  service.log.2 service.log.1
```

If no segment contains the declaration, get the layout settings and run ID from the producer. An application
with those values can recreate the full line with `layout.header(runId)`. The run ID matters even when the
visible columns are identical because sequence numbers can repeat after a restart.

Both options apply to compact inputs that begin without their own declaration. Those inputs must all be
from the supplied run. With `--compact-header` they must also use the declared layout. A file's own
declaration takes precedence. Supply earlier segments when a scope's opening lies outside the selected
rotation. `reorder`, `profile`, and `diaglog-viewer` accept both options. [All CLI options](cli-options.md)
