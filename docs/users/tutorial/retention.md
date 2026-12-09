# Control how much history to retain

[Getting started](../tutorial.md) · [All chapters](README.md) · [Next, context and lifetimes](../api-guide.md)

A fast job may generate ten debug entries. A slow worker or thousands of simultaneous operations can generate
enough entries to affect the application's memory. Choose limits from the burst the application can afford to
retain, the interval that helps diagnose a failure, and the amount of log output the destination can sustain.

## Discard detail from successful siblings

Choose branch activation when each item can fail independently. Enable discard on successful nested close
when future failures need the enclosing operation and the failing branch. The quiet-siblings program runs
5,000 successful items with nested DEBUG messages, then fails a later item. The program logs heap used
after the successful loop and checks that it delivered zero ordinary messages up to that point.
[Original log, heap report, and failure report](../../../examples/quiet-siblings/README.md)

<!-- snippet: path=examples/quiet-siblings/src/example/diaglog/QuietSiblingsExample.java region=policy -->
```java
    private static DiagLoggingConfiguration policy() {
        return (
            DiagLoggingConfiguration.builder()
            .activateCurrentBranch(true)
            .discardSuccessfulNestedHistory(true)
            .maxBufferedRecords(8)
            .maxStructuralRecords(16)
            .build()
        );
    }
```

## Limit requests, threads and the application separately

Each request has separate bounds for ordinary records and records needed to interpret scopes. Defaults are
1,024 ordinary records and 512 structural records per request. Each producer thread can hold up to 1,536 pending
records and open scopes up to depth 256. The manager can hold 65,536 pending records and 8,192 live scopes across
its requests. Already delivered entries leave the pending counts. Each buffered entry is charged to its original
thread even when that thread shares a request with others. A scope inherited by an attached thread counts toward
that thread's depth. The process singleton has one shared budget. Deliberately isolated managers own separate budgets.

Use `DiagBufferLimits.of(recordCount, age, scopes)` for both `perThreadLimits(...)` and `globalLimits(...)`.
The time allowance starts when a batch first retains a record. The shorter enabled time setting applies.
`Duration.ZERO` disables that setting. Both defaults disable timed expiry. When enabled, a background deadline
selects records even if the request stops logging. Selection follows elapsed time independently of event timestamps.
Sink I/O and scheduler delays can postpone delivery. Use a thread-safe sink and account for the difference between
the thread that generates an event and the thread that delivers an expired batch. Independent runtime instances share
the expiry worker.

The delivery, activation and closing thresholds take [level criteria](../levels.md). For example,
`DiagLevelCriteria.CONFIG` includes configuration decisions and every higher level.

## Decide how to handle pressure

| Policy | What happens to ordinary history |
| --- | --- |
| `DROP_OLDEST` | Replace an eligible older entry when the active request can reclaim capacity. If another request holds the shared capacity, drop the arriving entry. |
| `CLEAR_BUFFER` | Drop the active request's ordinary history and the entry that crossed the count limit. Record a gap so readers can see that detail was lost. |
| `ACTIVATE` | Select retained history for immediate writing and let later entries in that request pass through. |

When timed history expires under a discard policy, DiagLog drops the batch's ordinary records and emits gap and
scope evidence. For structural pressure, DiagLog preserves meaningful structure and activates delivery rather
than silently dropping an opening. At a depth or live-scope limit, it applies the retention policy to the
current request and refuses the new scope with `DiagScopeLimitException`. Already open scopes remain navigable and
closable. An overflow in one request never drains somebody else's retained records.

These bounds count entries and live scopes. Keep captured objects small and use detached snapshots for large or
mutable data. A small event count cannot reliably predict the heap retained by arbitrary suppliers.

## Select an initial policy

An import service might retain 128 ordinary events per request, with a per-thread batch age of 15 seconds. It
can set a tighter application-wide count when many workers run concurrently. Choose `ACTIVATE` if the destination
can absorb a burst and losing history is more costly. Choose `CLEAR_BUFFER` if protecting the destination and
application from long bursts matters more. Ordinary logging can start with the defaults and change after observing
real request concurrency and allocation measurements.

Pass the policy returned by this example to the initialization call. This configuration permits more concurrent
operations than any one thread could retain, with a separate cap for live scopes.

<!-- snippet: path=src/examples/java/com/twopiexpressions/diaglog/examples/RetentionConfigurationExample.java region=bounded-history -->
```java
        return (
            DiagLoggingConfiguration.builder()
            .maxBufferedRecords(128)
            .maxStructuralRecords(128)
            .perThreadLimits(DiagBufferLimits.of(256, Duration.ofSeconds(15), 32))
            .globalLimits(DiagBufferLimits.of(8_192, Duration.ofSeconds(30), 512))
            .overflowPolicy(BufferOverflowPolicy.CLEAR_BUFFER)
            .build()
        );
```
