# DiagLog architecture

## Java dependency boundary

The API and SPI module exposes the types clients compile against. It owns the public factories, immutable values,
and capture of logging arguments. The runtime implements request and scope handling, selection, buffering
and delivery. The API initializes one fixed package-private class when a factory needs it. Each optional provider module builds against
the API/SPI and its own provider. Inspection tools use the API when reading records and add the runtime only in
tests that produce recordings. [Java dependencies](../users/java-dependencies.md)

## Process initialization and control

The API checks one published manager reference at logger acquisition. On first use it initializes one exact
runtime class through the API's defining loader. The runtime calls the API's package-private
`useTemporarily` registration method. It calls `use` when the application completes explicit setup.
The registration lock seals both paths after permanent setup. The JVM class-initialization check is never invoked
while holding the registration lock. There is no service enumeration or context class loader lookup.

The startup owner is a capability checked by reference identity. Logging never requires it. An unowned manager
can be claimed once, so configure DiagLog before invoking code you do not want to control it. Ownership mismatches
produce an audit event without either token. Normal classpath package visibility and an owner capability are
application boundaries. The classpath and its artifacts still need to be trusted.

Automatic initialization starts delivery through the JDK's platform logging and leaves explicit configuration open. Explicit setup reuses the
manager and sequence without moving open requests or their attachments to a new sink. A configured provider or
custom sink owns delivery. When using SLF4J, the composition root pins the provider class before starting that
framework. Optional wrappers attach to that configured pipeline and do not register a second DiagLog runtime.

## Operation lifetime and delivery

An operation can be a scheduled job, a worker task, a command, or an HTTP request. Use `openScope(...)` to
name its logging block. The outermost block starts a bounded history. Each nested block shares that history,
adds its own context and can select or clear its own buffered events and nested events.

The library separates selection from delivery. `BlockHistory` synchronizes one operation's bounded history.
DiagLog invokes the sink after record selection leaves that monitor. A process-local monotonic sequence
preserves event order when an immediate record is written before an earlier buffered one.

The conditional-history design originated in the author's production-logging work around 2000. DiagLog bounds ordinary
and structural retention; leaves explicit sequence-gap evidence after ordinary eviction; preserves creation-time
context and original order; emits dependency-aware scope structure; and constrains captured cross-thread work by the
operation and scope lifetimes.

### When event order differs from write order

If debug is buffered and info passes through, the sink can receive an info record before an earlier debug
record. When a failure activates history, the debug record still carries its original sequence number.
The example shows message records. DiagLog also emits any required opening records before the events that
depend on them.

```mermaid
sequenceDiagram
    participant Work as Application operation
    participant Log as DiagLog
    participant Sink as Log sink
    Work->>Log: Debug event (sequence 10)
    Note over Log: Retain in the operation buffer
    Work->>Log: Info event (sequence 11)
    Log->>Sink: Write info (sequence 11)
    Work->>Log: Failure (sequence 12)
    Log->>Sink: Write retained debug (sequence 10)
    Log->>Sink: Write failure (sequence 12)
```

## Scopes carry context

Context is a stack of immutable typed states. Scope opening records own explicit changes. Building a
context-bearing logger is inert. A log call may add entry-local values without modifying the stack. Before any entry is
emitted, the selector emits every still-hidden opening and relevant context-change record needed to interpret it.
Once an opening is visible, its close or failure is also visible. DiagLog can discard a wholly silent block as
a unit. Native recordings identify the outermost scope in the `requestSequence` correlation field. The
outermost opening is a `SCOPE_OPENED` record whose scope and request coordinates are equal.

## Capture values before writing them

The retained value algebra is JSON-like: null, text, Boolean, exact number, ordered array and insertion-ordered
object. Collection capture is recursive and immediate. Automatic traversal of ordinary Java collections rejects
nesting beyond 64 containers and traversal beyond 16,384 contained values per captured root. `Loggable` lets an application value control structure
and redaction without Java serialization; `LoggableSnapshotSource` first detaches a bounded representation to freeze
state, reduce retained memory or sever unwanted references. Native sinks retain those shapes. Provider MDC is a
deliberately lossy text projection at the ecosystem boundary.

The public value writer is a single-root state machine. Primitive and final standard boxed numeric overloads retain
their values without first allocating a decimal representation; an arbitrary `Number` implementation uses an
explicit fallback conversion contract. Characters are text. Nested object and array writers are callback-bound,
fluent interfaces and become invalid when their callback returns. Values remain logical and unescaped in the
retained algebra. Each output adapter owns format-specific escaping; redaction and omission happen before capture.

## Bound retained history

Ordinary retained records are bounded independently of structural records. `DROP_OLDEST` emits one gap record with
the dropped sequence interval. `ACTIVATE` flushes and stops buffering. Structural capacity exhaustion always
activates; it never silently drops scope topology. Already delivered prerequisites leave pending storage.
Once a scope closes, DiagLog releases its emitted-opening bookkeeping. An outermost scope that processes many
successive scopes therefore retains state for live scopes and pending records, rather than for its full history.

## Provider integration

The API and runtime name no logging library. A destination is a `DiagSink`; the runtime's default writes through
the JDK's platform logging, `System.Logger`, with DiagLog's fields at the start of each message, since platform
logging carries no original time or structured fields. Library-specific destinations live in provider modules:
`JulDiagLog.sink()` gives JUL the original time, exact level and call site, and `Slf4jDiagLog.sink()` writes through
SLF4J's fluent API with the fields as key-value pairs and in MDC.

A destination whose library keeps per-thread context also implements `DiagAmbientContext`. The manager then saves
that context when an operation binds to a thread, replaces DiagLog's entries only when a request binding, scope, or
explicit context change alters the context, and restores it when the operation leaves, so third-party calls made
inside that code still see the effective context. The SLF4J module does this with MDC. Applications select an SLF4J
2.x provider according to the [SLF4J provider contract](https://www.slf4j.org/manual.html); this library does not
install or implement one.


Optional JUL, Logback and Log4j 2 modules add native-event enrichment before provider dispatch. The manager can
select buffered history and topology when a native record arrives. The wrapper sends those prerequisites directly
to the delegate, preventing recursive appender dispatch. See the [provider setup](../users/provider-layouts.md).
