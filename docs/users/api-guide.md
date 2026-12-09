# Record useful context and control lifetimes

[Previous, retention limits](tutorial/retention.md) · [All chapters](tutorial/README.md)

## Complete first setup

An application needs the DiagLog API and runtime, which depend on no logging library and write through the JDK's
logging by default. This example writes through SLF4J instead, so it also needs the optional `diaglog-provider-slf4j`
module and exactly one SLF4J 2.x provider appropriate to its runtime. The provider is an application/runtime
dependency, not part of the reusable DiagLog library. During application
startup, install one manager; application classes then keep conventional static class-category loggers. The
[tutorial](tutorial.md) explains the same runnable path and failure activation step by step; JavaDoc remains the
exhaustive per-type and per-member contract.

This excerpt is compiled and executed by the documentation build:

<!-- snippet: path=src/examples/java/com/twopiexpressions/diaglog/examples/DiagLoggingExample.java region=request -->
```java
        final Object owner = new Object();
        DiagLogging.initialize(owner, DiagLoggingConfiguration.defaults(), Slf4jDiagLog.sink());
        final DiagLogger log = DiagLogger.logger(DiagLoggingExample.class);

        try {
            try (
                DiagScope transaction = log.with(
                    "requestId",     "request-42",
                    "transactionId", "transaction-7"
                ).openScope("transaction")
            ) {
                try {
                    log.debug("loading entity state");
                    performWork();
                } catch (IllegalStateException failure) {
                    transaction.failure(failure);
                    throw failure;
                }
            }
        } catch (IllegalStateException expected) {
            assert "example persistence failure".equals(expected.getMessage()) : expected;
        }
```

Use `DiagLogging.initialize(owner, configuration, sink)` before acquiring class loggers when the application
controls startup order. If a logger is obtained first, DiagLog starts with JDK logging and emits a warning.
Explicit setup can still configure that same manager once and warns about the change. Logs inside an already
open block continue with their original settings and destination. New outer blocks and unscoped entries use the
new settings. The owner token is compared by object identity. Keep it private at the application's startup
boundary. Regular application code obtains loggers without receiving manager control.
[Build and provider setup](java-dependencies.md)

## Handle a failed logging callback

A failed message, scope-name, instance-ID or diagnostic-value callback can leave an omission marker while the
rest of the log continues. The marker names the exception class and withholds its detail text. Deferred message
and scope-name results are retained after the first successful or recovered evaluation. Java `Error` still
propagates. Treat a broken destination as an I/O failure at the sink boundary.

## When the destination fails

The lifecycle you ask for is kept apart from what happens to its records. Opening and closing a block,
attaching and detaching a worker, changing context and reporting a scope failure take effect as asked. DiagLog
attempts every record they produce. DiagLog sends exceptions from the destination or its per-thread context
callbacks to the effective `DiagErrorManager`. A block can set its own manager, inherited by blocks opened
inside it. Otherwise it uses the configuration's manager. The default writes the first failure to standard
error. If the destination cannot save the preceding per-thread context, the binding removes the entries
DiagLog set when it ends.

## Choose the lifetime of an operation

Choose a boundary such as one file imported by a worker, one command invocation, or one HTTP handler. Open a
named block with `log.openScope("import")`. When a block is already active on the thread, the new block is
nested and applies the logger's context as a delta. Calls outside a block go straight to the sink. Calls inside
follow the buffering policy. If no enclosed event requires delivery, DiagLog can discard the whole block.

## Run a callback in a scope

Use `logged(name, body)` for a `Runnable` or `Supplier`. Use `loggedDebug(name, body)` for DEBUG
boundaries, or any of `loggedFinest`, `loggedTrace`, `loggedConfig`, `loggedInfo`, `loggedWarn`,
`loggedError` and `loggedFatal` for the corresponding level. Managers, loggers and existing scopes
offer the same forms. A logger can add context with `with(...)` before the call.

For a callback that already takes arguments, select the scope with `logged(name)`, `logged(level, name)`
or a per-level method, then invoke the callback using its functional interface. Pass the inputs before
the callback. The prepared object opens a fresh scope each time you invoke it.

| Functional interface | Example |
| --- | --- |
| `Runnable`, `Supplier` and primitive suppliers | `log.logged("count").getAsLong(counter::sum)` |
| `Function`, `BiFunction` and primitive functions | `log.loggedDebug("lookup").apply(key, cache::get)` |
| `Consumer`, `BiConsumer` and primitive consumers | `log.logged("queue").accept(item, queue::add)` |
| `Predicate`, `BiPredicate` and primitive predicates | `log.loggedTrace("contains").testInt(id, index::contains)` |
| Unary and binary operators | `log.loggedInfo("increment").applyIntAsInt(41, value -> value + 1)` |
| Primitive conversions | `log.logged("count bytes").applyAsInt(text, String::length)` |

Primitive forms use the Java interface's input and output types directly. A name can be text,
a deferred supplier, or a template. A manager can also supply explicit context,
for example `manager.loggedInfo("count cached entries", context).get(cache::size)`. A live scope can supply
a `DiagContextChange` in the same position to add, replace or remove values within the callback.

Each callback runs once on the calling thread and returns its own result. Exceptions propagate as in a
plain try-with-resources block. If you need to explicitly report a scope failure, use the scope handle
and call `scope.failure(failure)`. [Runnable callback example](../../examples/compact-import/README.md)

## Instance attribution without per-call loggers

The preferred form keeps the class logger static and attaches a stable instance coordinate once at the operation
boundary:

<!-- snippet: path=src/examples/java/com/twopiexpressions/diaglog/examples/InstanceAttributionExample.java region=instance-scope -->
```java
        try (DiagScope operation = LOG.with("instance.id", workerId).openScope("process")) {
            assert operation.sequence() > 0 : "the opened scope has no sequence";
            LOG.debug("reading item {}", itemId);
            runWorker();
        }
```

All logging reached inside the live scope inherits the instance coordinate, including other class-owned loggers.
This creates no logger per instance and no contextual handle per log entry. The immutable `with(...)` handle and
scope are created once for the operation; the scope is already required for structural nesting and restoration.
Captured callbacks use the existing snapshot/attachment lifetime contract rather than retaining a stale object
reference.

When one entry needs attribution and propagation is neither needed nor desirable, pass the responsible object
directly:

<!-- snippet: path=src/examples/java/com/twopiexpressions/diaglog/examples/InstanceAttributionExample.java region=instance-entry -->
```java
        LOG.debug(this, "reading item {}", itemId);
```

Every level has `Object` and `LoggingObject` overloads. An arbitrary object contributes the decimal string form of
`System.identityHashCode(object)` as entry-local `instance.id`. A `LoggingObject` may override
`getLoggingInstanceId()` to return an existing stable, non-secret string; its default returns the same identity-hash
form. Runtime recognition still honors that interface when the variable is statically typed as `Object`. The
identifier is captured immediately and the object is not retained in the buffered record. This avoids per-instance
loggers and caller-created per-call wrappers, but the logger still creates the ordinary immutable record/context
snapshot required for safe deferred delivery. Identity hashes are process-local correlation hints, may collide and
are never semantic identity or authorization evidence.

Per-entry attribution does not flow into called code. Use the scope form when nested work must inherit the
coordinate. For the exceptional case of a small, bounded number of durable heavyweight instances,
`DiagLogger.logger(Owner.class, instanceReference)` creates one stable instance-category handle. Do not use it for
entities, transactions, requests or other high-cardinality values. A cached logger per arbitrary instance creates
unbounded category/cache cardinality. A mutable thread-local event builder avoids small allocations by introducing
reentrancy and callback-lifetime hazards. A future `ScopedValue` adapter may supplement, but cannot replace, the
current explicit cross-thread attachment contract.

## Capture values before they change

`logger.with("job.id", jobId, "job.stage", stage)` returns another immutable logger. Composing context writes
no record, opens no lifetime, and changes no thread context. A later `trace`, `debug`, `info`,
`warn`, `error`, `fatal`, `openRequest` or `openScope` call is the action that uses it. Every logging convenience is
therefore available both on the original logger and after `with(...)`.

`logger.withLazy("order", () -> order.snapshot())` adds one entry whose value is computed only when a destination
first reads it: when a record carrying it is written, or when a destination copies context into its library's own
per-thread context, as the SLF4J module does with MDC. The supplier runs at most once and its result is then
captured like any other value. It may run later and on another thread, so it must read only data that does not
change. Two deferred values are equal only when they are the same object, so comparing context never runs a
supplier.

Context values are otherwise captured immediately as immutable `DiagValue` data. Null, text, Boolean and
exact-number scalars,
maps with text keys, iterables and arrays retain their shape in native records. Text-only MDC receives each value's
stable projection. `Loggable` directly controls an application's structured and secret-aware representation;
its default writer emits `toLoggableString()` as text. `LoggableSnapshotSource` supplies a separate bounded
representation when state must be frozen, irrelevant data discarded, retained memory reduced or operational
references severed. `snapshotForLogging()` must return a detached `Loggable` that cannot observe subsequent
mutation or retain unwanted source references. If a class implements both contracts, the snapshot contract takes
precedence.

### Write one structured value

`DiagValueWriter` accepts exactly one root write. Scalar overloads use `write(...)`; `char` means one-character
text, while primitive numeric and final standard boxed numeric types avoid conversion through an arbitrary
`Number` extension. `writeNull()` is the only null scalar. Object callbacks receive `DiagObjectWriter`, whose
`put(...)` overloads return the same writer for fluent calls. Array callbacks receive `DiagArrayWriter`, whose
`add(...)` and `addAll(...)` methods preserve encounter order. Equivalent root map and container conveniences are
available directly on `DiagValueWriter`.

All three writers accept `Loggable` values and preserve `LoggableSnapshotSource` precedence. The
`writeTyped(...)`, `putTyped(...)` and `addTyped(...)` families accept either a `Loggable` or a single-value
callback plus the represented instance class. Typed object callbacks have matching `...TypedObject(...)` methods.
They produce a collision-free `{"$class": ..., "$value": ...}` envelope that works for scalar, array and object
content. `...ConciseTyped...` forms prefer the simple class name and fall back to the binary name when no simple
name exists. `TypedLoggable` and `ConciseTypedLoggable` apply these conventions automatically.

### Omit sensitive values

Implement `OmittedLoggable` when no object state may enter diagnostics. Its `<<omitted:fully.qualified.JavaType>>`
marker makes deliberate omission visible without a separate status field. `ConciseOmittedLoggable` uses only the
simple class name when shorter output is worth possible name ambiguity. Implement `IdentityLoggable` when only the
Java type and a process-local identity hash should be available for correlating appearances of one instance. Its
marker is `<<fully.qualified.JavaType:hexIdentityHash>>`. `ConciseIdentityLoggable` uses the simple class name when
the same shorter-output tradeoff is acceptable. The hash is neither globally unique nor a domain identifier.

Writers accept logical, unescaped names and text. A renderer, native codec, SLF4J projection, Markdown renderer or
GUI applies its destination's escaping. Therefore null and `"null"` remain different, and pre-escaped input is not
silently decoded. Secret handling is a separate obligation: redact or omit before capture.

The snapshot happens when `with(...)`, a template call or another capture boundary receives the object, not when a
buffered entry is eventually delivered. This protects deferred records from time-shifted mutable state. It does not
make arbitrary values safe: applications must omit or redact secrets in their explicit representations.

## Choose when messages are built

Every level offers the same methods. Those named after the level, such as `debug`, take the message's value:
fixed text, or a template whose `{}` placeholders take the arguments in order. Those named with `Lazy`, such as
`debugLazy`, take a supplier that builds the whole message, for when building it is expensive. Each form exists
with and without a leading failure, and with and without a leading object to which the event is attributed, so
`log.error(failure, "transaction {} failed", transactionReference)` and
`log.debugLazy(order, () -> order.describe())` read alike. The value forms never need a lambda, and the lazy forms
are never chosen by accident for a value. For a level chosen at run time, `log` and `logLazy` offer the same forms
with the level after the attributed object.

Template calls snapshot the argument array immediately and format only on delivery. A `Loggable` or
`LoggableSnapshotSource` argument becomes immutable `DiagValue` data immediately; every other referenced value must
itself be immutable or a caller-created submission-time snapshot. A failure is kept apart from the message, for the
destination to render.

Message suppliers are called at most once and only after a record is selected for delivery. Suppliers must capture
immutable snapshots rather than mutable application objects. A supplier may return text, which becomes the message
as written, or any other object, which is written as a template argument would be: a `Loggable` through its own
representation, a collection as compact JSON, anything else through `toString()`. So
`log.debugLazy(() -> order.snapshot())` writes an order's secret-aware representation without building it when
debug is off. Lazy scope names follow the same rule. DiagLog keeps throwables as separate record members for the
destination to render.

## Control retained history

Each block can control its retained history, including any nested blocks.

- `activate()` flushes the block's history and puts it in pass-through mode.
- `flush()` delivers the block's buffered history. Delivery may include outer openings or context changes needed
  to interpret the events.
- `clear()` discards the block's undelivered messages and completed silent structure. It preserves context and
  structural records needed by blocks that are still open.
- `reset()` clears history and removes the block's own activation after its nested blocks have closed. Pass-through
  inherited from an outer block remains in effect.

## Carry context across blocks and threads

`DiagContextChange` is explicit. A block applies its declared additions, replacements and removals. Closing
the block restores the saved outer state. Entry-local context leaves the surrounding state intact.

Closing a block with inner blocks still open reports a lifecycle error and closes the inner blocks first.
Repeated close is also reported. A live attachment keeps its captured block and all enclosing blocks open.
A close is refused while any attachment in the affected blocks remains active, or when it is attempted outside
the opening binding. The opening code can retry after the attached workers have detached.

## Expose context to your logging backend

The optional SLF4J sink emits coordinates through the provider's mapped diagnostic context (MDC) and context
changes as structured key/value pairs. Use
`Slf4jDiagLog.sinkWithFullContext()` only for existing layouts or appenders that cannot reconstruct block context.

A destination of your own whose logging library keeps per-thread context can implement `DiagAmbientContext` beside
`DiagSink`. DiagLog then keeps that context in step with the current request and scope, so that events written
directly through the library carry it, and restores it when the operation leaves the thread. A destination that
calls into a logging library wraps the call in `DiagSink.forward(record, call)`, so that the capture wrappers above
recognize the library's event as the record being written.

[Next, capture and inspect real logs](tutorial/inspection.md)
