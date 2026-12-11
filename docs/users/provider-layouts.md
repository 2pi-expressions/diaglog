# Choose a provider log layout

Keep the timestamp, level, thread, logger and message easy to read in the files your application already writes.
Keep machine-readable fields separate from message text. For example, record an import ID as diagnostic context
and write “import failed” as the message. That lets operators and coding agents look up one import without relying
on a particular sentence or matching the same ID in an unrelated message.

DiagLog defaults to the JDK logger and supports SLF4J through an optional destination. The CLI and viewer
can search supported JUL, Logback, Log4j 2, and Spring Boot text files directly. Choose a scope-aware layout
when you need inherited context, deferred-event order, or profiling. Compact text carries those coordinates
in a human-readable log. JSON Lines also preserves original thread information and full timestamp precision.
[Supported inputs](../../inspection/README.md#supported-inputs) · [Compact text](compact-text-layout.md)

Compare what real providers write and how the CLI reads it in the runnable examples.
[JUL](../../examples/jul-console/README.md) · [Logback](../../examples/logback-layout/README.md) ·
[Log4j 2](../../examples/log4j2-layout/README.md)

## Capture the context during ordinary operation

Choose a layout and retention policy when you set up the service. Keep them in use during normal operation
so a failure brings its own evidence. DiagLog retains the low-level history within configured bounds and
writes it when the policy activates. Keep the following information together whenever your provider writes
an event or its structural records.

- **Event order.** Write the original UTC timestamp and original sequence, along with the runtime identity, level,
  logger and thread. Keeping the runtime identity across rotation lets readers distinguish restarts and order
  events whose details were written later. A separate write timestamp can help measure delivery delays.
- **Scope and continuity.** Write the record kind, its request and scope coordinates, the outer scope link,
  openings and endings, and any buffer-gap records. Retain enough rotations to reach the relevant openings.
  Otherwise the reader cannot tell which operation supplied an inherited value.
- **Structured context and failures.** Keep context changes separate from prose, including removals and literal
  nulls. Put identifiers in the context where they first become relevant. Preserve throwable type, message,
  cause, frames and suppressed exceptions. Use unambiguous framing for multiline data and encode quotes,
  delimiters and controls as part of the value.

Context belongs on the record where it changes. A reader that follows scope links can recover inherited
values. Conventional MDC layouts can use `Slf4jDiagLog.sinkWithFullContext()` when their renderers
need every effective value on each event.

## Keep your provider's layout and destinations

[Compact text layouts](compact-text-layout.md) provides the shared layout options and the startup configuration
for a JUL handler or a direct DiagLog destination.

When designing a conventional `.log` layout with DiagLog metadata, use a familiar header and message with a versioned segment using logfmt
key/value quoting. When the provider emits RFC 5424 syslog, preserve the same DiagLog fields in syslog structured
data using RFC 5424 escaping. Keep a full-precision original timestamp in that metadata when the provider header
carries a later write time or a lower precision. The supported inputs table specifies what the current readers
can reconstruct. [Logfmt convention](https://brandur.org/logfmt) · [RFC 5424](https://www.rfc-editor.org/rfc/rfc5424.html#section-6)

For current human-readable output, configure your provider's normal text layout and include selected DiagLog
fields where they help; `DiagFields` names them all. The SLF4J sink supplies `diaglog.sequence`, `diaglog.level`,
`diaglog.kind`, `diaglog.request` and `diaglog.scope` through MDC when applicable. Its structured key/value fields also carry
`diaglog.timestamp`, the original event time. Check that your layout includes structured key/value fields as
well as selected MDC keys. The provider's usual timestamp can reflect when the delayed event was finally written.
This layout provides useful visible coordinates today. Typed scope replay requires the full inspection profile.
[Logback layouts](https://logback.qos.ch/manual/layouts.html) · [Log4j 2 Pattern Layout](https://logging.apache.org/log4j/2.x/manual/pattern-layout.html)

Keep `diaglog.level` in the layout when JUL, SLF4J or another provider projects several DiagLog severities
to one native level. See the [complete level mapping](levels.md).

## Enrich events from libraries that bypass DiagLog

| Provider | Optional publication | Installation |
|---|---|---|
| [JUL](../../provider-jul/README.md) | `com.2pi-expressions:diaglog-provider-jul` | Wrap your `Handler` with `JulDiagLog.wrap`. A formatter can get the structured fields through `JulDiagLog.fields`. |
| [Logback](../../provider-logback/README.md) | `com.2pi-expressions:diaglog-provider-logback` | Wrap your `Appender<ILoggingEvent>` with `LogbackDiagLog.wrap`. The enriched fields are in the event's MDC map. |
| [Log4j 2](../../provider-log4j2/README.md) | `com.2pi-expressions:diaglog-provider-log4j2` | Wrap your `Appender` with `Log4jDiagLog.wrap`. Read the enriched fields through the event context data. |
| Commons Logging | `com.2pi-expressions:diaglog-provider-jcl` | Route the facade to SLF4J using the explicit factory. Install the capture wrapper at the selected backend. |
| TinyLog | `com.2pi-expressions:diaglog-provider-tinylog` | Use `TinylogDiagLog.manager` for DiagLog events and `TinylogDiagLog.wrap` at the synchronous TinyLog writer for direct events. Read `LogEntry.getContext()`. |

The SLF4J module (`com.2pi-expressions:diaglog-provider-slf4j`) is a destination rather than a capture wrapper:
pass `Slf4jDiagLog.sink()` at startup, then install the wrapper of the backend that SLF4J binds to.

Each module also declares its library's packages through `DiagLoggingLibrary`, so that a captured call site names
the application code rather than a logging frame. If events reach a wrapper through a bridge that no module declares,
list your own `DiagLoggingLibrary` in `META-INF/services` with the bridge's packages.

Give the wrapper the capture hook from `DiagProviderCapture.using(manager)`. Configure the application to invoke
the wrapper once per event on the producing thread, upstream of any async queue. Route all of the manager's log
categories through it, including the structural `diaglog.request` and `diaglog.scope` categories. The wrapper and
its configured destination need to accept the structural levels required by your layout. Where the application
delivers through SLF4J, set an explicit provider class for the selected binding before SLF4J starts. Use
`slf4j-jdk14` for JUL or
`log4j-slf4j2-impl` for Log4j 2. Use a synchronous logger
even if the downstream appender dispatches asynchronously. JUL and Log4j 2 reject a visible thread mismatch.
Logback installation must enforce that ordering through the application configuration.

The wrapper reuses original DiagLog coordinates on synchronous SLF4J dispatch. Native error-level events can
activate deferred DiagLog history. Required openings and the selected history go straight to the same downstream
appender before the native error. The appender still owns filters, encoding, rolling and networking. These
wrappers expose text-projected provider fields. The native JSON Lines sink remains available for complete typed
recordings. The legacy layout reader cannot reconstruct data omitted by the chosen provider layout.

Keep the `diaglog.` field prefix for the framework. Use a structured or safely framed layout for native text and
throwable rendering. Validate the actual provider pipeline with delayed records, nested scopes, multiline failures
and values containing quotes and delimiters. [Runtime qualification](../contributors/runtime-qualification.md) ·
[Provider dependency setup](java-dependencies.md#select-an-optional-adapter-at-application-startup)

See [Java dependencies](java-dependencies.md) for the public API, runtime and optional integration artifacts.

## Include the application call site

Set `captureCallSite(true)` on the manager's configuration builder when the investigation needs a source
coordinate. Selected events carry the frame from the original call, even if another thread delivers them later.
Use `DiagRecord.callSite()` in a custom sink, `diaglog.callSite` in a provider layout, or `callSite` in native
JSON Lines. The runtime skips DiagLog and supported provider frames, JDK reflection and proxy frames, and common
interception frames including Spring, AspectJ, CGLIB, and Byte Buddy. Unknown interception mechanisms and VM
stack availability can affect attribution. Optional capture is off by default. It incurs a stack walk on each
submitted message even when that message later remains buffered or is discarded. Use named scopes and inherited
context to follow the enclosing work. The captured frame adds one source coordinate, and exceptions can still
carry their own traces through the provider's layout. The standalone GraalVM consumer test exercises both
capture settings. [Capture cost](../contributors/runtime-qualification-results.md#when-to-enable-call-site-capture)

## Inspect a provider file

```sh
diaglog query --min-level warn --format markdown service.log
```

If the header gives only the time of day, add `--input-date`. Use `--input-zone` for local times recorded
in a different zone. The JUL adapter's `DiagJulConsoleFormatter.useOnRootConsoleHandlers()` can write an
explicit UTC header for future JUL recordings. Use compact text or native JSON Lines when a query must
follow scope links or reconstruct context. [Supported inputs](../../inspection/README.md#supported-inputs)
