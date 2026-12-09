# DiagLog for Log4j 2

Use this optional module when an application or its dependencies log directly through Log4j 2 and those events
should carry DiagLog's original event and scope coordinates. It augments the provider's native events and delivers
them through your existing layout and destination.

Use the library publication `com.2pi-expressions:diaglog-provider-log4j2` at the same build version as
DiagLog. Create a capture hook with `DiagProviderCapture.using(manager)` and pass it to `Log4jDiagLog.wrap(...)`
with your configured Appender. Register the returned wrapper once, synchronously before any async dispatch.
The application owns provider configuration and destination lifecycle.

Run `./gradlew :diaglog-provider-log4j2:providerTest` from the DiagLog build or use the equivalent task in your IDE.
[Provider setup](../docs/users/provider-layouts.md) · [Runtime qualification](../docs/contributors/runtime-qualification.md)
