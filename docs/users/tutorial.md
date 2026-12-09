# Getting started with DiagLog

[All chapters](tutorial/README.md) · [Next, retention limits](tutorial/retention.md)

This tutorial follows a transaction that fails. You will give the transaction its own logging history and
find the debug message written before the error. Use Java 17 or newer and artifacts from your release or internal
artifact repository.

## What DiagLog records

- A **block** is a named lifetime, such as one request, transaction, job or a method. Open it with `openScope`.
  An outermost block starts its own history. A nested block describes one step within that history.
- **Context** is a set of named values, such as `requestId`. A nested block inherits its outer context.
  It can add or replace fields for its work. Closing it restores the enclosing context.
- **Retained history** holds low-level events within configured size and age limits. **Activation** delivers
  retained detail and lets subsequent events through. A severity threshold can activate history automatically.
  Code can call `activate()` explicitly. `flush()` delivers pending history while keeping the current mode.
- A **destination** receives the selected events. The default uses Java platform logging. Choose a compact
  text or native JSON Lines recording to preserve block openings, original order, and typed context for queries.

## Why scopes matter

Suppose an import has a job ID and tries two input files. Put the job ID on the outer scope and each filename
on its own nested scope. Each entry inherits the fields that describe its work. The recording can write those
fields once at the relevant scope boundary and recover them later. The runtime can share the captured values
across buffered entries instead of building a new message or capturing the same object for every step.

Scope openings have distinct identities even when two recursive calls use the same name. Reading their nesting
shows which invocation produced an entry, where it returned, and how much recorded time it spent in deeper calls.

The same boundaries can show how often a method or operation ran and where it spent time. If the log
already records those boundaries, you can calculate elapsed time afterward. Live timing and CPU samples
are optional. [Profile diagnostic scopes](scope-profiling.md)

The scope hierarchy also defines what retained history contributes when a failure triggers delivery. Explicitly
activating an inner scope publishes its history and the enclosing structure needed to read it. With the branch
policy, a severity trigger can use that same boundary. If an inner operation succeeds, choose to discard its
pending history with `clear()` before it closes or configure automatic discard for successful nested scopes.
This frees capacity for still-active work. [Configuration guide](configuration.md)

## Declare the API and runtime dependencies

Use the same version for each dependency. These two dependencies are sufficient for Java platform logging.
The later example uses SLF4J, so it also needs `com.2pi-expressions:diaglog-provider-slf4j` at the same version
and a runtime SLF4J binding. [Provider dependencies](java-dependencies.md)

### Gradle

Set `diaglogVersion` to the version in your artifact repository.

```kotlin
dependencies {
    implementation("com.2pi-expressions:diaglog-api:$diaglogVersion")
    runtimeOnly("com.2pi-expressions:diaglog-runtime:$diaglogVersion")
}
```

### Maven

Set the `diaglog.version` property in your POM.

```xml
<dependencies>
    <dependency>
        <groupId>com.2pi-expressions</groupId>
        <artifactId>diaglog-api</artifactId>
        <version>${diaglog.version}</version>
    </dependency>
    <dependency>
        <groupId>com.2pi-expressions</groupId>
        <artifactId>diaglog-runtime</artifactId>
        <version>${diaglog.version}</version>
        <scope>runtime</scope>
    </dependency>
</dependencies>
```

If you are designing diagnostics with an agent, use the packaged review to decide where operation
boundaries, context, and first-failure triggers belong. [Agent diagnostic design review](../../plugins/diaglog/skills/diaglog-java/references/diagnostic-design.md)

## Give the operation a scope

Use the same pattern for each batch task, command invocation, scheduled job, or HTTP handler. Choose the unit
whose debug history you would want together if it failed. In this example, the unit is a transaction. Its two
IDs are application fields that make the recorded events easier to find.

Initialize once at application startup using a private owner object, then obtain loggers with
`DiagLogger.logger(Owner.class)`. A class logger can be a `private static final` field. If acquiring it is the
first DiagLog use, it starts the default process logger and warns. The default uses the JDK logger.
Call `DiagLogging.initialize(owner, configuration)` for explicit startup with that same destination.
The runnable example calls the three-argument form to select the SLF4J destination from the optional
`diaglog-provider-slf4j` module, because it writes through SLF4J. Building context with `with(...)` records
nothing by itself. Opening a scope adds context once and restores the outer context when it closes. If the thread
has no active logging block, `openScope(...)` opens the outermost block. The same call opens a nested
block within existing work.

The example catches a failure before the try-with-resources scope closes. Calling `failure(...)` records
the exception and activates retained debug history. The throwable remains a separate object for the logging provider
to render.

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

## Record a scope around one expression

Use `log.logged("lookup", () -> cache.get(key))` when the scope only needs to surround one expression.
It returns the result of the lookup and closes the scope as the call returns or throws. Use a void lambda
for work with no result. These calls use the same retention policy as an ordinary `openScope("lookup")`.

Use `log.loggedDebug("lookup", () -> cache.get(key))` when you want the lookup's opening and closing
written at DEBUG even when the body is quiet. The equivalent try-with-resources starts with
`log.openDebugScope("lookup")`. When the level comes from configuration or a caller, pass it first to
`openScope(level, "lookup")` or `logged(level, "lookup", body)`. A null level uses the usual policy.
The requested level controls the boundaries. Messages inside follow the usual policy, and the destination
must accept the selected level. [Scoped callback forms](api-guide.md#run-a-callback-in-a-scope) ·
[Runnable compact example](../../examples/compact-import/README.md)

## Run the source examples

If you are already contributing from a source checkout, run `./gradlew runDiagLogExample` after completing
the [source-build setup](../contributors/contributor-guide.md#source-setup). The complete example uses an
SLF4J binding supplied by the example build. Its log is at `build/reports/examples/tutorial.log`.
To try inspection with an unpacked command distribution, follow the
[recording walkthrough](tutorial/inspection.md#try-it-with-a-sample-recording).

## Read the failure and its history

Constant messages need no callback. Use `debug("entity {} loaded", entityRef)` for a template formatted on
delivery, or `debugLazy(() -> expensiveDetail())` when constructing the entire message is expensive. Lazy
arguments must be immutable values or submission-time snapshots: buffering deliberately defers their rendering.
An error writes the required block openings first, then the retained detail and error in sequence order. After
activation, later records pass through until the operation's logging lifetime ends.

Find `loading entity state` and `example persistence failure` in the output. The former describes work that took
place before the error. The `requestId` and `transactionId` identify the scope it belongs to. If the application
produces no output, check that the runtime has an SLF4J provider and that its configuration allows the emitted
levels. The provider can filter a record after DiagLog sends it.

## Keep runtime values structured and snapshot mutable state

Use context for identifiers and runtime state that operators or agents may query. Messages should describe what
happened; context should identify the subject and relevant dimensions. Context values retain JSON-like scalar,
array and object shapes in DiagLog's native sink. They are projected to strings only when an SLF4J provider MDC
requires text.

An application value implements `Loggable` when it can directly supply explicit structure and redaction. It
implements `LoggableSnapshotSource` when DiagLog should instead retain a detached, smaller or reference-safe
representation. This is important for mutable state but also for large immutable object graphs and objects carrying
operational references irrelevant to logging. DiagLog calls `snapshotForLogging()` synchronously and retains the
returned detached `Loggable`. The snapshot must not retain mutable collections or unnecessary source state.

A call such as `final DiagLogger workLog = log.with("work", workState)` captures a snapshot without writing
anything. Using `workLog.debug(...)` for every step then attaches the same `work` field as a local change on
every entry. Use an entry-local field when it describes only one event. When a value describes several steps,
open a scope with the value and call the ordinary logger inside that scope.

The compiled example captures the queue state while three items remain. The outer opening records that snapshot
once. Both messages and the inner verification scope inherit it, even after the original object changes.
Verification adds its own `phase` key. Closing it restores the outer context. The credential remains redacted.

<!-- snippet: path=src/examples/java/com/twopiexpressions/diaglog/examples/DiagLoggingExample.java region=structured-context -->
```java
        final MutableWorkState workState = new MutableWorkState(3, "temporary-credential");
        try (DiagScope work = log.with("work", workState).openScope("queued work")) {
            assert work.sequence() > 0 : "queued work must have a scope";
            workState.completeOne();
            log.debug("attempting queued work");
            try (DiagScope verification = log.with("phase", "verification").openScope("verify queue")) {
                assert verification.sequence() > 0 : "verification must have a scope";
                log.info("checked queued work");
            }
        }
```

### Write typed and redacted values

`Loggable.writeLogValue(...)` must write exactly one root value. Use `writeNull()` for null or the overloaded
`write(...)` methods for text, Boolean, primitive numeric, boxed standard numeric and arbitrary-precision numeric
values. A `char` is one-character text, not a UTF-16 number. `writeObject(...)` exposes a fluent
`DiagObjectWriter`; `writeArray(...)` exposes a fluent `DiagArrayWriter`. Both also have map, iterable, object-array
and primitive-array conveniences. The default `Loggable` implementation writes `toLoggableString()` as a
text scalar for gradual adoption.

Every root, object and array writer accepts a `Loggable`. Use `writeTyped(...)`, `putTyped(...)` or
`addTyped(...)` when the diagnostic value must also retain the represented Java class. These methods wrap any
scalar, object or array content as `{"$class": "fully.qualified.Type", "$value": ...}`. Their `ConciseTyped`
variants prefer the simple class name. Callback overloads accept the class separately so the callback only writes
the value. Implement `TypedLoggable` or `ConciseTypedLoggable` to make that convention automatic for a class.

For a secret or other value whose state must never enter diagnostic output, implement `OmittedLoggable`; its
default writer emits `<<omitted:fully.qualified.JavaType>>`. Use `ConciseOmittedLoggable` for the shorter
`<<omitted:SimpleJavaType>>` form when possible simple-name ambiguity is acceptable. For a generic instance that
needs only process-local correlation, implement `IdentityLoggable`; its default writer emits
`<<fully.qualified.JavaType:hexIdentityHash>>` without object state. `ConciseIdentityLoggable` emits
`<<SimpleJavaType:hexIdentityHash>>`. The identity hash is not a stable business identifier.

Pass logical values to writers. Do not JSON-escape, quote or otherwise pre-encode field names or text: the selected
JSON, YAML, Markdown, terminal, database, GUI or provider boundary applies the escaping required by that format.
Escaping does not make a secret safe; omit or redact secrets before writing them. Null is explicit and remains
distinct from the literal text `"null"`. Do not use ordinary serialization as a logging policy: it does not
establish redaction, shape stability or snapshot timing.

## Manage a lifetime or attach a callback

The block returned by `openScope(...)` also supports `activate()`, `flush()`, `clear()` and `reset()`.
For example, call `item.clear()` before a successful item's block closes to discard its buffered detail
while retaining the rest of the job's history.

Use `block.capture()` while the block is live to capture the current context. The callback attaches the snapshot
in a try-with-resources block. Attachment requires the captured block to still be open.

## Produce native inspection input

Choose compact text for a scope-aware log people can read directly. JSON Lines is also available when you
need full timestamp precision, thread coordinates, or a structured export. Both preserve typed context,
scope links, and structured failures. The application still uses ordinary `DiagLogger` calls. Choose the
sink at startup. [Compact recording and profiling example](scope-profiling.md#start-with-ordinary-scoped-logging)

The example below writes JSON Lines to show the structured option.

<!-- snippet: path=inspection/src/test/java/com/twopiexpressions/diaglog/inspection/NativeInspectionExample.java region=native-sink -->
```java
        final Path destination = Path.of(args[0]);
        try (
            BufferedWriter writer = Files.newBufferedWriter(destination, StandardCharsets.UTF_8);
            JsonLinesDiagSink sink = new JsonLinesDiagSink(writer, "example-runtime", /* closeWriter= */ false)
        ) {
            final DiagLogManager logs = DiagLogManager.create(DiagLoggingConfiguration.defaults(), sink);
            final DiagLogger log = logs.logger(NativeInspectionExample.class);
            try (DiagScope work = log.with("requestId", "request-42").openScope("load sheep")) {
                log.with("entity.name", "Dolly").info("loaded entity");
            }
        }
```

Run the example from the DiagLog root to produce a recording. Then restore and inspect it.

```sh
./gradlew :inspection:runNativeInspectionExample :cli:installDist
./cli/build/install/diaglog/bin/diaglog reorder \
    --format markdown --full-context inspection/build/events.jsonl
```

Find `loaded entity` in the Markdown output. Its `entity.name` field carries `Dolly` and its `requestId` field
matches the enclosing operation. The native sink
writes the recording directly, so the example succeeds even if SLF4J warns that there is no provider.

Use the [command-line guide](../../cli/README.md) to select a subset of events and the [architecture](../contributors/architecture.md) to
understand what happens when a buffer fills. To change DiagLog itself, follow the
[contributor guide](../contributors/contributor-guide.md). For individual Java types and methods, generate JavaDoc with
`./gradlew javadoc`.

[Next, choose how much history to retain](tutorial/retention.md)
