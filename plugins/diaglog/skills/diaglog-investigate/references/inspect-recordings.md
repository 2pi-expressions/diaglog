# Query original recordings with the installed CLI

Run `diaglog query --help`, `diaglog reorder --help`, or
`diaglog profile --help` before using options that may vary by tool version.
Use paths to the actual recording and include relevant rolled segments.
Quote globs as one shell argument so the CLI can interpret them.

## Select the input by what was recorded

- Native DiagLog JSON Lines and compact text preserve scope coordinates
  and context changes. For a compact rotation without a header,
  use `--compact-run` with the known run ID to infer the layout, or
  `--compact-header` with the complete first line from a segment of the
  same run and layout when the column positions need to be explicit.
- Supported Java texts include JUL, Logback, Log4j 2 and Spring Boot.
  Let the CLI detect supported layouts or pass a named profile with
  `--input-format jul|logback|log4j2|spring-boot`. Supply a known recording
  date via `--input-date YYYY-MM-DD` for time-only headers. Use
  `--input-zone` for a producer's local timestamp without an offset.
- For a custom provider layout, use fields in their actual order. For
  example, when the producer writes two ISO clocks and JSON context
  changes separated by pipes, use
  `--input-layout 'delivery:iso occurrence:iso level context:delta message:quoted'`
  and `--input-separator pipe`. Select typed fields based on the producer's
  configuration. Use a literal boundary for expected punctuation or
  `EOL` for a required next physical line.
- Plain provider text supports only the facts encoded in it. The file's
  timestamp may be delivery time. The existence of an ID, text message,
  or severity alone does not establish scope ancestry or activation.

```sh
diaglog query --input-format logback --min-level warn --format markdown 'logs/worker.log*'
```

Use a small time, severity or message query before widening the search.
If working without the CLI, use local search such as `rg -n --fixed-strings`
for an exact ID in a bounded set of files and read surrounding entries.
Distinguish observations from inferences about delayed delivery or nesting.

## Reconstruct a complete operation

For recordings with scope data, use `--context KEY=VALUE`, `--within-scope NAME`,
or exact message markers with `--after` and `--before`. Add `--full-context`
when the downstream reader needs inherited values materialized.
Use `--block-min-level warn` or `--block-activation automatic|explicit|any`
for complete top-level operations. When both are set, either criterion
qualifies by default. Add `--block-match-all` to require both.

```sh
diaglog query --context import.id=import-42 --block-min-level error \
  --full-context --format markdown --out investigation.md 'logs/import*.log'
```

Use `--out-dir` for a file per operation. For large inputs and metadata-only
filters, consider `--stream`. Check the exit status before interpreting stdout
as a complete result. Use a complete query for nested filters and block exports.
Keep verification evidence such as the original source file, its line, and the
runtime and sequence when available. Use `diaglog reorder` when you need all
available records back in occurrence order.

## Profile latency or repeated work

```sh
diaglog profile --format table 'logs/import*.log'
```

Use a complete scope-aware recording or a complete block export. The profile
pairs each actual open and close by run and scope coordinate, then groups
observations by stable scope name. A scope with no close can contribute a call
without a measured duration. Use `--format tsv` to see how many observed calls
contributed to each total. Timestamp-derived exclusive time can be too high
when nested scopes were omitted. Thread CPU requires a measured CPU field in
the source. Provider timestamps showing only delivery cannot measure an
operation's original elapsed time.

If missing evidence prevents a useful profile, recommend recording actual
scope boundaries at the target operations, leaving a useful enclosing context.
If a first-failure lead-up is missing, recommend an operation scope, deliberate
retention at ordinary log levels, and a failure or anomaly trigger at the
owning boundary. Keep the next run useful without enabling broad debug output.
