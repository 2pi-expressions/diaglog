# Configure DiagLog

Set the recording policy when you create a `DiagLogManager` or initialize the process-wide manager.
Choose the destination separately. If you use a logging provider, its handlers, filters and output layout
also affect what reaches disk. [Application integration](api-guide.md) · [Provider layouts](provider-layouts.md)

```java
DiagLoggingConfiguration policy = DiagLoggingConfiguration.builder()
    .immediateThreshold(DiagLevelCriteria.WARN)
    .activationThreshold(DiagLevelCriteria.ERROR)
    .activateCurrentBranch(true)
    .discardSuccessfulNestedHistory(true)
    .maxBufferedRecords(512)
    .build();

DiagLogManager manager = DiagLogManager.create(policy, destination);
```

## Decide when to write history

| Setting | Default | Effect |
| --- | --- | --- |
| `immediateThreshold` | `INFO` | Writes matching events immediately with the scope records needed to understand them. |
| `activationThreshold` | `ERROR` | Releases retained history and enables immediate delivery for the activated lifetime. |
| `closePassthroughThreshold` | `WARN` | Selects qualifying retained events at a close without activation. |
| `activateCurrentBranch` | `false` | With `true`, a nested activation writes the triggering scope and its descendants, plus pending messages and required context from its ancestors. Sibling histories stay pending. |
| `discardSuccessfulNestedHistory` | `false` | With `true`, an unactivated inner scope that closes without reporting failure releases unpublished messages. Previously delivered records remain visible. |

Use `DiagLevelCriteria.OFF` to disable a threshold. An explicit `scope.activate()` inside nested work activates
that branch. The default severity trigger activates the whole outer operation. Activate the outer scope
explicitly to release all of its pending history. Use `scope.clear()` when application logic knows at a
particular point that past work can be discarded. `discardSuccessfulNestedHistory(true)` makes that decision
at every eligible close, so a later failure cannot recover messages purged by that rule.
[Levels and criteria](levels.md) · [Retention tutorial](tutorial/retention.md)

The quiet-siblings example writes a JVM heap sample after 5,000 successful nested items. It shows which
history survives when a later sibling fails. [Quiet siblings](../../examples/quiet-siblings/README.md)

## Bound retained history

| Setting | Default | What it limits |
| --- | --- | --- |
| `maxBufferedRecords` | 1,024 | Pending ordinary records in one outer operation. |
| `maxStructuralRecords` | 512 | Pending structural records for one outer operation. |
| `perThreadLimits` | 1,536 pending records, 256 scope depth, no age limit | Retained records and nesting on one thread. |
| `globalLimits` | 65,536 pending records, 8,192 live scopes, no age limit | Retention across one manager. |
| `overflowPolicy` | `DROP_OLDEST` | Drops the oldest ordinary records and emits gap evidence. `ACTIVATE` flushes the operation and `CLEAR_BUFFER` discards its ordinary history with a gap record. |

Use `DiagBufferLimits.of(recordCount, maximumAge, scopeLimit)` to override the thread or manager limits.
`Duration.ZERO` disables that age bound. Retained record limits count records rather than bytes. Large
values or callbacks that capture large application objects can retain more memory per record. Use small
typed values and stable scope names.

## Choose inspection evidence

Enable `recordScopeBoundaries(true)` to write every admitted opening and actual close to the configured
destination, including scopes with no emitted messages. It increases output volume. Use a native JSON
Lines or compact-text destination and confirm any provider also passes TRACE structural records.
For selected scopes, specify the level in `openScope(level, name)` or use a method such as
`openDebugScope(name)` or `loggedDebug(name, body)`. The reported level must pass the destination's
filter. The opening and closing stay visible through DiagLog's retention policy and leave activation
and the body's messages under that policy. An enclosing opening or context change may be written
so inspection can reconstruct the selected scope. If the destination filters out those TRACE ancestors,
give the enclosing scopes a level it accepts as well.
`captureCallSite(true)` records the producer frame for ordinary events. A separate optional profiler can
collect totals even when the scope history is discarded. The walkthrough starts with ordinary application code
and compares a compact log report with a live snapshot. [Scope profiling](scope-profiling.md)
