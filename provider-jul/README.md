# DiagLog for JUL

Use this optional module when an application or its dependencies log directly through JUL and those events
should carry DiagLog's original event and scope coordinates. It augments the provider's native events and delivers
them through your existing layout and destination.

Use the library publication `com.2pi-expressions:diaglog-provider-jul` at the same build version as
DiagLog. Create a capture hook with `DiagProviderCapture.using(manager)` and pass it to `JulDiagLog.wrap(...)`
with your configured Handler. Register the returned wrapper once, synchronously before any async dispatch.
The application owns provider configuration and destination lifecycle.

To have DiagLog write its own records straight to JUL, pass `JulDiagLog.sink()` at startup. Unlike DiagLog's
default destination, which goes through the JDK's platform logging, it gives JUL each record's original time, its
exact level among JUL's seven, and its call site as the source when call sites are captured. For a console,
`DiagJulConsoleFormatter.useOnRootConsoleHandlers()` writes those times as UTC instants.

Use `JulTextDestination` at startup with a dedicated handler for a
[shared compact text layout](../docs/users/compact-text-layout.md). It publishes selected DiagLog records directly to
the handler and disables that handler's level and filter by default. Add its native capture handler to include
direct JUL records. JUL writes the recording header at each rotation. If a provider filter is required,
`RESPECT_AND_REPORT` can report selected records rejected by the handler's loggability check.

Run `./gradlew :diaglog-provider-jul:providerTest` from the DiagLog build or use the equivalent task in your IDE.
[Provider setup](../docs/users/provider-layouts.md) · [Runtime qualification](../docs/contributors/runtime-qualification.md)
