# DiagLog CLI options

Pass one or more input files, directories, or quoted globs to any of the three commands. A directory is
searched recursively. Input format detection uses the contents of each file, so a rotation named
`service.log.2` works the same way as `service.log`. By default the first nonblank line selects the reader. Ordinary
Java provider readers recognize a supported event line. The compact DiagLog reader can also read a file
that starts with its own format declaration. [Supported input layouts](../../inspection/README.md#supported-inputs)

| Command | What it produces |
| --- | --- |
| `diaglog query [OPTIONS] PATH_OR_GLOB...` | Matching events or complete outermost blocks in event order. |
| `diaglog reorder [OPTIONS] PATH_OR_GLOB...` | All available events in event order. |
| `diaglog profile [OPTIONS] PATH_OR_GLOB...` | Call counts and timings grouped by recorded scope. Supply a recording with scope boundaries. |

Run `diaglog --help` for the command list or `diaglog query --help`, `diaglog reorder --help`, or
`diaglog profile --help` for one command. Use `--version` (`-V`) on the launcher or a subcommand to
print the packaged build version. `-h` is short for `--help`.

## Input and ordering options

All three commands accept these options. The [desktop viewer launcher](../../viewer/README.md) accepts
the same input and ordering options.

| Option | Value and effect |
| --- | --- |
| `--input-format FORMAT` | Choose a built-in reader. Use `auto` (default), `compact`, `jsonl`, `jul`, `logback`, `log4j2`, or `spring-boot`. A named reader applies to every input. |
| `--compact-header HEADER` | The complete first line of a compact DiagLog recording, passed as one quoted argument. It tells the reader the format version, payload order, separator, quoting and run ID for compact files whose declaration is missing. [Header fields, column map and rotation example](compact-text-layout.md#decode-the-compact-header) |
| `--compact-run RUN_ID` | Assign this known run ID to headerless compact files and infer their column layout from their first event. Choose this option or `--compact-header`. Files with a preamble use their own metadata. |
| `--input-date YYYY-MM-DD` | Source date for all supported provider records in the invocation that give a time of day only. Supply the date the entries were recorded, such as `2026-12-05`. Run separate invocations for undated files from different days. |
| `--input-zone ZONE` | Zone for provider timestamps without an offset. Defaults to the machine's local zone. Use a zone such as `America/Toronto`, or a known offset such as `-05:00` to disambiguate repeated times during a daylight-saving change. |
| `--max-lateness DURATION` | How far a record may arrive behind the time already observed in a scan that uses a reorder window. Use an ISO 8601 duration such as `PT30S` for 30 seconds. Default `PT5M` is five minutes. Complete scans of compact-only recordings use original sequence within each run. |
| `--memory-budget SIZE` | Estimated inspection-state bound. Supply positive bytes or use `KiB`, `MiB`, or `GiB`. Default `64MiB`. [Ordering and memory details](../../inspection/README.md#streaming-query-state) |

```sh
diaglog query --input-date 2026-12-05 --input-zone=UTC --min-level warn 'logs/console.log.*'
```

### Choose a standard input format

The CLI and viewer detect standard recordings automatically. Use a format name when you want to select its
reader explicitly. The format name describes the original log. `--format` selects the output representation.

| Format | Where it comes from |
| --- | --- |
| `compact` | DiagLog compact text from `TextDiagSink` or the compact provider destination. |
| `jsonl` | DiagLog native JSON Lines from `JsonLinesDiagSink`. |
| `jul` | Supported JUL `SimpleFormatter` text and DiagLog's JUL inspection layout. |
| `logback` | Supported Logback thread-first and level-first layouts. |
| `log4j2` | Supported Log4j 2 plain text, including its UTC console layout. |
| `spring-boot` | Spring Boot's standard plain console and file layout. |

```sh
diaglog query --input-format logback --min-level warn --format markdown service.log.2
```

Examples of the standard record shapes and their available fields are in the inspection guide.
[Supported input layouts](../../inspection/README.md#supported-inputs)

### Read a custom provider layout

Pass a quoted `--input-layout` argument to `query`, `reorder`, or `diaglog-viewer`. List fields in the
order the producer writes them. A suffix such as `:iso` or `:delta` selects the recorded representation.

```sh
diaglog query --format markdown --full-context \
  --input-layout 'delivery:iso occurrence:iso level context:delta message:quoted' \
  --input-separator pipe service.log.2
```

An event in that layout looks like this.

```text
2026-12-05T18:00:04Z | 2026-12-05T18:00:02Z | WARN | {"set":{"tenant":"north","job":{"paths":["a|b"]}},"remove":["attempt"]} | "retrying | second try"
```

Whitespace separates the field declarations. Adjacent fields use the separator selected by
`--input-separator`. Horizontal padding around unquoted input fields is trimmed. Spaces inside a
decoded JSON string are preserved.

| Separator name | Boundary in the input |
| --- | --- |
| `whitespace` (default) | One or more whitespace characters on the same physical line, including a mix of spaces and tabs. |
| `space` | One or more ASCII spaces. |
| `tab` | One tab character. |
| `pipe` or `bar` | One literal `\|` character. |

Punctuation between fields overrides the default separator at that boundary. For example,
`'delivery:iso [thread] : level | message'` expects brackets around the thread, a colon before the level,
and a pipe before the message. Punctuation can touch a field name, as in `level|message`. Put a standalone
colon or hyphen between spaces when it would otherwise look like part of a field or type name.

Use `EOL` between declarations for successive physical lines of the same event. For example,
`'delivery:iso [thread] : level EOL context:delta | message:quoted'` reads this event.

```text
2026-12-05T18:00:04Z [worker 1] : WARN
{"set":{"job":"import"}} | "retrying"
```

Every event must have the lines declared by the layout. The reader reports the first source line of each
event and reports a truncated entry if its required next line is missing.

| Column | Representation and meaning |
| --- | --- |
| `occurrence` | Time the event was created. Defaults to `:iso`. |
| `delivery` | Time the provider wrote or delivered the event. Defaults to `:iso`. |
| `level` | Severity text such as `WARN` or JUL's `WARNING`. Required. |
| `message` | Required displayed message. Defaults to raw text. Use `:quoted` for a JSON string. |
| `logger`, `thread`, `call-site` | Optional displayed text. Each can use `:quoted`. |
| `context:json` | Optional JSON object of event-local context values. `context` is shorthand. |
| `context:delta` | Optional JSON object with a `set` object and a `remove` array of key strings. Use `-` for absent context in either form. |

Declare at least one timestamp. Use `:iso` for an ISO date-time such as `2026-12-05T18:00:02Z`.
Use `:java` for Java provider forms such as `2026-12-05 18:00:04,012`. A timestamp with a written offset
uses that offset. Use `--input-zone` for local times and `--input-date` for times of day. When both clocks
are recorded, the CLI filters and orders by occurrence within the normal lateness window, and the output
preserves both roles. With delivery alone, it uses delivery time.

Choose a separator that stays outside intermediate raw text values. A final raw message on any physical
line can include the separator. JSON strings and nested JSON objects are read as complete values, so
separators within them are preserved. The JSON parser retains arrays, numbers, booleans and null.

The custom layout applies to every input in the invocation. These fields support event-local context
filters and `--full-context`. Supply a scope-aware DiagLog recording for inherited scope context, blocks,
or profiling.

#### Reuse a JSON layout file

You can also pass an existing UTF-8 JSON layout file to `--input-layout`. This is useful for a shared
single-line layout or indented stack continuations.

```json
{
  "separator": "|",
  "trim": true,
  "columns": ["delivery:iso", "occurrence:iso", "level", "context:delta", "message:quoted"],
  "continuation": "indented"
}
```

Set `separator` for one literal delimiter at every boundary, or `separators` for one literal delimiter per
boundary. For example, `[" [", "] ", " - "]` fits a time followed by a bracketed thread, level, and message.
Set `trim` to `false` to preserve padding in unquoted values. With `continuation: indented`, start event
lines without indentation and indent lines that continue a message. The default is `none`. The file declares
its own separators.

## Query filters

Filters on an individual event combine with AND. The unfiltered query selects every event. Scope filters
use the original recording, including openings and markers that other filters would exclude from the result.

| Option | Value and effect |
| --- | --- |
| `--from INSTANT` | Include events at or after the given instant, for example `2026-12-05T18:00:00Z`. |
| `--until INSTANT` | Include events strictly before the given instant. |
| `--min-level LEVEL` | Include the named severity and higher severities. `warn` includes WARN, ERROR and FATAL. `all` accepts every level and `off` accepts none. [Level names and order](levels.md) |
| `--category REGEX` | Search the logger category with a Java regular expression. Quote shell metacharacters. Use anchors for a whole-category match, for example `'^example\.Loader$'`. |
| `--message REGEX` | Search message text with a Java regular expression, including continuation text preserved from supported provider logs. |
| `--context KEY=VALUE` | Match a case-sensitive key and its exact rendered value in the effective context. Repeat for different keys. Use a scope-aware recording for inherited fields. |
| `--within-scope NAME` | Match the exact scope name and its nested scopes. Quote names that contain spaces. |
| `--after MESSAGE` | Require an earlier ordinary message with this exact text in the same run and immediate scope. Excludes the marker itself. |
| `--before MESSAGE` | Require a later ordinary message with this exact text in the same run and immediate scope. Excludes the marker itself. |
| `--stream` | Emit matches as JSON Lines while reading. Supports time, level, category and message filters. Use the ordinary query for scope or context filters, block selection, `--full-context`, and other output formats. |

When both marker options are present, the candidate must be between the matching adjacent markers in its
scope. [Worked query examples](query-guide.md)

## Complete-block selection

Use `query` with scope-aware input. A qualifying outermost block contributes all its available events and
descendants. Any ordinary query filters first require at least one matching event inside that block.

| Option | Value and effect |
| --- | --- |
| `--block-min-level LEVEL` | Qualify a block if any event in it or a descendant meets the inclusive level threshold. |
| `--block-activation TYPE` | Qualify a block if it or a descendant records an `automatic`, `explicit`, or `any` activation. |
| `--block-match-all` | Requires both block criteria as options and selects only blocks that meet both. By default either one qualifies the block. |

## Output options

| Option | Commands | Value and effect |
| --- | --- | --- |
| `--format FORMAT` | `query`, `reorder` | `jsonl` (default, alias `native`), `json`, `yaml`, or `markdown` (alias `md`). This selects the **output** representation. |
| `--format FORMAT` | `profile` | `table` for an aligned report or `tsv` for tab-separated data. Defaults to `table` on stdout and `tsv` with `--out`. [Worked profiling example](scope-profiling.md) |
| `--full-context` | `query`, `reorder` | Show the reconstructed context on each output event, including inherited fields. Works with all document formats and with complete-block exports. |
| `--out FILE` | All | Write to a file. The default destination is stdout. With `query --split`, this is the base filename for the separate files. |
| `--out-dir DIR` | `query` | Write one file per selected outermost block, such as `DIR/block-0001.md` with Markdown output. |
| `--split --out FILE` | `query` | Write one file per selected outermost block, inserting the index before the final extension. For example, `service.errors.log` gives `service.errors-0001.log`. |
| `--out-pattern PATTERN` | `query` | Write one file per selected outermost block. Put `{index}` in the filename, as in `'results/service-{index}.md'`. |

Choose one split form and supply a block criterion. Numbering starts at `0001` in block opening order.
A successful query with zero matching blocks creates zero split files. [Block export examples](../../cli/README.md#export-complete-operations)

Exit status `0` means success, `2` means a command-line usage error, and `3` means execution failed.
Check the exit status when consuming `--stream` output. A later failure can leave a valid prefix on stdout.
