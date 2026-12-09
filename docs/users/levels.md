# Choose a diagnostic level and a filter

Use a level to describe what happened. Use a criterion to select what is delivered immediately, what activates
retained history, what is passed through at close, or what appears in a query. The two concepts have separate
Java types. A `DiagLevel` is the severity recorded on an event. A `DiagLevelCriteria` can select every severity
with `ALL`, none with `OFF`, or a named level and every higher one. Its `includedLevels()` view is immutable.
Use `includes(level)` to check one event.

The table starts with the most detailed level and ends with the most severe. Fine-grained messages can stay
buffered until a higher-level event makes the history useful. The provider and destination decide which
selected records they can ultimately deliver.

| Record level | Use it for | Platform logging (default) | JUL | SLF4J | Logback | Log4j 2 |
| --- | --- | --- | --- | --- | --- | --- |
| `FINEST` | The finest trace detail | TRACE | FINEST | TRACE | TRACE | TRACE |
| `TRACE` | Routine tracing | TRACE | FINER | TRACE | TRACE | TRACE |
| `DEBUG` | Diagnostic detail useful during troubleshooting | DEBUG | FINE | DEBUG | DEBUG | DEBUG |
| `CONFIG` | Effective settings and configuration decisions | INFO | CONFIG | INFO | INFO | INFO |
| `INFO` | Ordinary operational milestones | INFO | INFO | INFO | INFO | INFO |
| `WARN` | An unexpected condition that the operation can handle | WARNING | WARNING | WARN | WARN | WARN |
| `ERROR` | An operation failure | ERROR | SEVERE | ERROR | ERROR | ERROR |
| `FATAL` | A failure threatening a process or service | ERROR | SEVERE | ERROR | ERROR | FATAL |

Every level offers the same message, template, failure, instance and lazy forms; the
[integration guide](api-guide.md#choose-when-messages-are-built) lists them. Configuration events can still contain
sensitive values. Apply the same redaction policy as for other levels.

The default destination applies the platform-logging mapping and keeps the exact level in the `diaglog.level` field
at the start of each message. When platform logging reaches the JDK's own logging, its TRACE arrives as FINER and its
ERROR as SEVERE. `JulDiagLog.sink()` applies the JUL mapping before dispatch. Provider adapters apply the table when delivering
retained prerequisites and preserve the concrete level of native events they observe. The JUL adapter restores
FINER and CONFIG on forwarded records. The Log4j 2 adapter restores FATAL before forwarding a DiagLog failure
to its delegate. When DiagLog uses SLF4J, the SLF4J projection happens before the event reaches an adapter.
Configure that upstream logger to admit the projected level as well. For example, a Log4j 2 wrapper can restore
FATAL only after the SLF4J logger admits the ERROR event. A plain SLF4J delivery path keeps the SLF4J projection.

TinyLog projects FINEST and TRACE to TRACE, CONFIG and INFO to INFO, and ERROR and FATAL to ERROR.
The writer context retains the exact DiagLog level. Commons Logging delegates native messages to the selected
SLF4J backend, whose concrete levels determine what the wrapper observes.

Include the original `diaglog.level` metadata in your provider output when readers need to recover a level the
provider merges with another. Native JSON Lines always carries the original level. A native provider TRACE
maps to DiagLog TRACE when the provider gives no finer distinction. Older recordings labelled TRACE retain that
meaning. JUL's original text format distinguishes FINEST, FINER and CONFIG even without added metadata.

For example, `diaglog query --min-level config` includes configuration decisions and operational milestones.
`--min-level info` starts at INFO, and `--min-level finest` or `--min-level all` includes every recorded level.
`--min-level off` selects no events.

[Retention and activation](tutorial/retention.md) · [Provider layouts](provider-layouts.md) · [Query guide](query-guide.md)
