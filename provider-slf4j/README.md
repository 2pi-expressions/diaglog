# DiagLog for SLF4J

Use this optional module when an application already sends its logs through SLF4J 2.x and DiagLog's selected
records should go the same way. Its destination writes each record through the SLF4J logger named by the record's
category, at the matching SLF4J level, with DiagLog's [fields](../api/src/main/java/com/twopiexpressions/diaglog/DiagFields.java)
as key-value pairs and in the mapped diagnostic context (MDC).

Use the library publication `com.2pi-expressions:diaglog-provider-slf4j` at the same build version as DiagLog, and
pass `Slf4jDiagLog.sink()` to `DiagLogging.initialize(...)` or `DiagLogManager.create(...)`. Use
`Slf4jDiagLog.sinkWithFullContext()` for layouts that read the complete context from the MDC on every event. Select
the SLF4J binding explicitly with `-Dslf4j.provider` before any SLF4J use; the destination refuses to start without
it, so that SLF4J never picks a binding by discovery.

While a request or scope is open on a thread, the destination also keeps DiagLog's context and coordinates in that
thread's MDC, so that events written directly through SLF4J carry them. It restores the thread's earlier MDC when the
operation leaves the thread.

Run `./gradlew :diaglog-provider-slf4j:providerTest` from the DiagLog build or use the equivalent task in your IDE.
[Provider setup](../docs/users/provider-layouts.md) · [Runtime qualification](../docs/contributors/runtime-qualification.md)
