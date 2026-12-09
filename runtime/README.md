# DiagLog Java runtime

Install `com.2pi-expressions:diaglog-runtime` on the application's runtime classpath. This module supplies
the operation lifecycles, sequencing, bounded history and delivery behind the public interfaces.
The API loads one fixed package-visible bootstrap class from this JAR. It registers the runtime without scanning
the classpath. The default destination is the JDK's platform logging (`System.Logger`); the runtime depends on no
logging library. A process owner can select a destination from a provider module, such as SLF4J or JUL, or a custom
sink.

Use the [dependency guide](../docs/users/java-dependencies.md) to assemble an application. Read the
[architecture](../docs/contributors/architecture.md) before changing runtime behavior or supply paths.
[Gradle configuration](build.gradle.kts)
