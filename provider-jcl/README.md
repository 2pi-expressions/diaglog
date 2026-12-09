# Commons Logging with DiagLog

Libraries that call Apache Commons Logging can contribute to the same diagnostic history as your application.
Add the optional `com.2pi-expressions:diaglog-provider-jcl` artifact to application startup and select a shared
SLF4J backend. Use `JclDiagLog.usingSlf4j()` when the application supplies the factory to a caller. For libraries
that obtain their factory through JCL's global API, configure JCL's `org.apache.commons.logging.LogFactory`
system property as `org.apache.commons.logging.impl.Slf4jLogFactory` before those libraries obtain loggers.

Install the appropriate DiagLog wrapper in the selected backend. It receives JCL messages on the producer
thread and can flush retained context before a native error. The application chooses the backend and its layout.
The provider suite exercises JCL through the JUL wrapper, including activation and optional call-site capture.
[Provider layout and setup](../docs/users/provider-layouts.md) · [Apache Commons Logging user guide](https://commons.apache.org/proper/commons-logging/guide.html)
