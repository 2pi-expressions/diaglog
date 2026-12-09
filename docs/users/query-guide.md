# Query DiagLog recordings

The CLI reads [supported human-readable logs](../../inspection/README.md#supported-inputs) directly.
Use ordinary provider files for delivery-time, severity, message, and logger searches. Use a scope-aware
recording for nested context or complete-block selection.

Use `diaglog query` to match recorded fields, find events inside a named scope, or ask what happened between
two other events. Its query surface is a set of command-line flags. Stock DuckDB also supports direct SQL over
the original native JSON Lines. The desktop viewer can show the scope tree and an event's effective context.
The [DuckDB examples](#write-queries-in-duckdb-sql) show two investigations sharing the same predicates.
[All CLI options](cli-options.md)

## Choose criteria for individual events

Run `diaglog query --help` for syntax and defaults. Severity thresholds use the level order. A query combines
its criteria with AND. With no filters, every event is selected after reordering. [Level names and order](levels.md)

| Criterion | Spelling | What it matches |
| --- | --- | --- |
| Absolute time | `--from 2026-11-25T18:00:00Z --until 2026-11-25T18:01:00Z` | The inclusive lower bound and exclusive upper bound on the recorded time. DiagLog uses occurrence time where recorded and otherwise labels JUL delivery time. |
| Severity | `--min-level warn` | WARN, ERROR and FATAL. |
| Logger category | `--category '^example\.Checkout$'` | A Java regular-expression search. Anchors require the entire category to match. |
| Message | `--message '^gateway timeout$'` | A Java regular-expression search of recorded text, including preserved provider continuation lines. |
| Effective diagnostic context | `--context 'tenant=north' --context 'stage=payment'` | One exact value per named key. Repeat the flag for different keys. The underlying recording must contain native scope context. |

`--context` compares the case-sensitive key and its rendered value. It supports equality against that text.
For example, a numeric `3` and the string `"3"` can both render as `3`. Use a native recording when the distinction
between scalar types or between a missing key and JSON null matters. The CLI flags have no type-sensitive
comparison or missing-key predicate. `--full-context` materializes reconstructed values in every output format.
`--stream` supports the time, severity, category and message criteria with JSON Lines output.
[Streaming CLI guide](../../cli/README.md#stream-a-large-recording)

## Find events with inherited diagnostic context

With the CLI installed, save the [standalone recording](../examples/query-events.jsonl) locally and search it.
The outermost scope supplies `requestId=import-42` and `tenant=north`. The inner payment scope supplies
`stage=payment`. The two selected error messages have none of those fields on their own records.

```sh
diaglog query --min-level error \
    --context requestId=import-42 --context tenant=north --context stage=payment \
    --format markdown --full-context query-events.jsonl
```

The result contains `gateway timeout` at source line 10 and `outside retry` at line 13. It excludes an error
that overrides `tenant` on its own event, an error in another runtime, and an error in a different scope.
The earlier openings supply context even though the severity filter hides them from the result. For this reason
the input must include the relevant openings. Supply a native recording for these predicates. The current
English JUL text reader preserves messages, source locations and available timing, with typed scope context unavailable.

The current CLI replay supports context declared on openings and deltas on the individual event. It evaluates
a `CONTEXT_CHANGED` record with its own delta, but subsequent events still use their opening snapshots.
Investigations that rely on propagation of such changes or restoration across attached bindings need the
completed replay contract. [Current replay implementation](../../inspection/src/main/java/com/twopiexpressions/diaglog/inspection/DiagContextReplay.java)

## Ask what happened inside a scope and between two events

To ask “Which errors for tenant north happened within checkout, after retry started and before retry ended?”
run this from the DiagLog project root.

```sh
./cli/build/install/diaglog/bin/diaglog query --min-level error --context tenant=north \
    --within-scope checkout --after 'retry started' --before 'retry ended' \
    query-events.jsonl
```

Only `gateway timeout` at original line 10 matches. `--within-scope checkout` includes the named scope
and its inner scopes. Each marker is an exact ordinary message in the candidate's same runtime and immediate scope. Either marker flag can be used alone. With both, the immediately preceding marker must
be the start and the immediately following marker must be the end. Endpoints are excluded.

The flags use original sequence even when timestamp values are equal or events were written late.
Openings and markers are considered before event filters run, so `--min-level error` can still use
an INFO marker as evidence. Supply the original native recording with its relevant scope openings.
These criteria use a completed scan and apply to the ordinary query.

## Write queries in DuckDB SQL

**Load the helpers once, then run either investigation.** The [helper file](../examples/diaglog-query.sql)
defines `diaglog_events` as a temporary view of the original recording. It registers shared SQL macros
such as `within_scope(event, name)` and `between_events(event, start, end)`. In a query, `e` is a row
from that view. DuckDB expands the macro definitions wherever a query calls them.

From the DiagLog project root, use stock DuckDB with its JSON reader. This session executes two saved
queries with the same predicates. It reads the original native JSON Lines directly and disables disk spill.

```sh
duckdb -no-init -bail :memory: <<'SQL'
SET VARIABLE diaglog_recording = 'docs/examples/query-events.jsonl';
.read docs/examples/diaglog-query.sql
.read docs/examples/retry-failures.sql
.read docs/examples/retry-errors-by-tenant.sql
SQL
```

You can also enter the queries interactively after setup. The temporary definitions belong to that DuckDB
connection. Load the helper file again when starting a new connection.

### Which errors for tenant north occurred during a checkout retry?

<!-- snippet: path=docs/examples/retry-failures.sql region=retry-selection -->
```sql
SELECT e.runtime_id, e.sequence, e.source, e.source_line, e.message
FROM diaglog_events e
WHERE level_at_least(e, 'ERROR')
  AND context_text(e, 'tenant') = 'north'
  AND within_scope(e, 'checkout')
  AND between_events(e, 'retry started', 'retry ended')
ORDER BY e.runtime_id, e.sequence;
```

The first query returns `gateway timeout` at original line 10. Its line follows the `retry ended` line in the file.
`between_events` finds it by original sequence and pairs adjacent markers in the same runtime, request,
and immediate scope. For overlapping retries, an attempt ID supplies the additional correlation.

### How many checkout retry errors occurred for each tenant?

The second query reuses the same scope, severity, and sequence predicates. It uses the context value as a
grouping key and counts the matching rows.

<!-- snippet: path=docs/examples/retry-errors-by-tenant.sql region=retry-counts -->
```sql
SELECT context_text(e, 'tenant') AS tenant, count(*) AS errors
FROM diaglog_events e
WHERE level_at_least(e, 'ERROR')
  AND within_scope(e, 'checkout')
  AND between_events(e, 'retry started', 'retry ended')
GROUP BY tenant
ORDER BY tenant;
```

The counts are `north = 1` and `south = 1`. Changing `checkout` to `search` in either query applies
the same ancestry rule to a different part of the recording. Both queries were verified with DuckDB 2.0.1.

### Input and execution limits

The helpers carry context from request and scope openings and apply each event's additions and removals.
`context_text` projects a value as text. `context_value` gives its JSON value, and `context_present` tests key
presence so a present JSON null can be distinguished from a missing key. A missing opening leaves ancestry and
effective context unknown. The setup checks the whole source for incompatible versions, provider observations
and explicit context changes. This prototype accepts one original native file with one event per line and no
blank lines, so SQL row ordinality equals the recorded physical line. Use a stable recording for this example
because its views may scan the file more than once. The planned adapter needs the shared
inspection reader and complete replay to qualify rotations, gaps, stateful deltas and provider text. Joins,
recursive traversal and ordering can retain rows while the query runs.
An in-memory connection with spill disabled can fail on a large query. DuckDB's memory setting governs its
buffer manager and is separate from process RSS.
[DuckDB JSON reader](https://duckdb.org/docs/current/data/json/format_settings) ·
[DuckDB macros](https://duckdb.org/docs/current/sql/statements/create_macro) ·
[DuckDB command line](https://duckdb.org/docs/current/clients/cli/overview) ·
[DuckDB resource limits](https://duckdb.org/docs/current/operations_manual/limits)

## How the other tools fit

| Tool | How to execute the query |
| --- | --- |
| DiagLog CLI | Run the flags above for context, scope, and sequence against a named recording. The CLI owns source interpretation and reordering for this route. |
| DiagLog viewer | Open the recording and choose **Query…** for time, severity, category, message, context, scope markers and block selection. Select a row to see its context, or **Export…** to save the results. |
| DuckDB | Use stock SQL over native JSON Lines as above. The proposed DiagLog table function exposes ordered events and replayed context to the same saved SQL from a CLI subcommand or viewer panel. A separately planned community extension would provide the scanner to stock DuckDB. |
| lnav | Open the original file and press `;` to run SQLite SQL or PRQL over a recognized log format. A DiagLog format and saved scope-aware queries have been probed. The distributable profile and matching semantic views are still planned. |
| Miller | Use its record DSL for transformations, filters and summaries of normalized events. Saved recipes can shape results after DiagLog supplies order and context. |
| DASEL | Use its selectors to inspect nested values in a selected event or bounded structured result. The diagnostic data reader supplies scope and sequence evidence. |

A proposed SQL subcommand could accept `diaglog sql --query-file retry-failures.sql app.log`. PRQL is a
candidate for a more readable query surface over the same event relations. lnav
compiles it to SQLite, and PRQL also has a DuckDB target. Both hosts still need a DiagLog reader and scope/order
semantics so a query can interpret a recording consistently.
[lnav PRQL support](https://docs.lnav.org/en/latest/sqlext.html#prql-support-v0-12-1) ·
[PRQL targets](https://prql-lang.org/book/project/target.html) ·
[Miller DSL](https://miller.readthedocs.io/en/latest/reference-dsl/) ·
[DASEL selectors](https://daseldocs.tomwright.me/)
