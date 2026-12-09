# Find and use the version-matched Java reference

## Select the resolved version

DiagLog's libraries and provider adapters require Java 17 or newer. Use the
same version for the API, runtime, and any DiagLog adapter. Prefer the version
already selected by the application or its version catalog, BOM, lockfile, or
artifact repository. Use an approved version from that repository for a new
integration. The agent plugin's own version is a separate identifier.

| Maven group and artifact | Use |
| --- | --- |
| `com.2pi-expressions:diaglog-api` | Compile against the application API and extension contracts. |
| `com.2pi-expressions:diaglog-runtime` | Include at runtime. Application code calls the API. |
| `com.2pi-expressions:diaglog-provider-slf4j` | Deliver DiagLog records to the application's selected SLF4J backend. |
| `com.2pi-expressions:diaglog-provider-jul`, `diaglog-provider-logback`, `diaglog-provider-log4j2`, `diaglog-provider-jcl`, `diaglog-provider-tinylog` | Add only the optional integration needed for the actual provider. Each artifact uses the group `com.2pi-expressions`. |

For Gradle, inspect the relevant source set's resolved dependencies, for
example `./gradlew dependencyInsight --dependency diaglog-api --configuration compileClasspath`.
Select the real application module and use its runtime class path as well.
For Maven, use the project's effective POM or
`mvn dependency:tree -Dincludes=com.2pi-expressions:diaglog-api,com.2pi-expressions:diaglog-runtime`.

## Inspect JavaDoc locally

Resolve the `javadoc` classifier at the exact version of the selected
artifact using the application's normal Maven repositories or local cache.
Start with `com.2pi-expressions:diaglog-api`. The matching adapter's
JavaDoc describes its sink, wrapper, or bridge. The runtime's documentation
explains packaging and directs application developers to the public API.

With the resolved version in the shell variable `diaglog_version`, copy and
extract the Maven artifact from the application project.

```sh
mvn dependency:copy \
  "-Dartifact=com.2pi-expressions:diaglog-api:${diaglog_version}:jar:javadoc" \
  -DoutputDirectory=target/diaglog-reference
unzip -q "target/diaglog-reference/diaglog-api-${diaglog_version}-javadoc.jar" \
  -d "target/diaglog-reference/api-${diaglog_version}"
```

Use Maven offline mode (`-o`) when the classifier and build plugin are cached.
For an adapter, substitute its artifact ID. In a Gradle project an IDE can
download the library documentation. Alternatively, use a separate resolvable
nontransitive configuration with `com.2pi-expressions:diaglog-api:<version>:javadoc`
in Gradle notation and copy its result out. Keep the classifier off the
application compile and runtime configurations. Reuse the project's configured
artifact repositories and authentication.

Read the extracted `index.html` or search the local pages. Start with
`DiagLogging`, `DiagLogManager`, `DiagLogger` and `DiagScope`.
Use `DiagLoggingConfiguration`, `DiagLevelCriteria` and `DiagBufferLimits`
for policy, `DiagContextChange` and `DiagContextSnapshot` for context, and
`DiagRecord` and `DiagSink` for destinations. Use the adapter's primary type,
such as `Slf4jDiagLog` or `JulDiagLog`, to check the specific integration.

If the JavaDoc classifier is unavailable, look for the same version's
`sources` classifier or inspect the locally resolved binary with `javap`.
For example, pass the resolved API JAR to
`javap -classpath "$diaglog_api_jar" com.twopiexpressions.diaglog.DiagScope`.
A signature confirms what can compile. Use the bundled conceptual references
and an application test for behavior when exact reference text is unavailable.
If the project cannot resolve any suitable DiagLog release, provide the
scoped integration design and report the missing coordinate. Do not substitute
another release's documentation for the artifact that will run.

## Declare the dependencies

Set `diaglogVersion` to the selected release, or use the project's corresponding
version-catalog accessor.

```kotlin
dependencies {
    implementation("com.2pi-expressions:diaglog-api:$diaglogVersion")
    runtimeOnly("com.2pi-expressions:diaglog-runtime:$diaglogVersion")
}
```

A library that exposes DiagLog types in its Java API can declare the API with
`api`; the application selects and packages the runtime. An application that
calls an adapter directly declares that adapter on its compile class path.

In Maven, use the managed version if supplied. Otherwise use the resolved
`diaglog.version` property for both declarations.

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

## Use scope-aware calls

At startup, call `DiagLogging.initialize(owner, configuration)` once with a
private, stable owner object to use the JDK destination. Use the three-argument
form to keep a chosen sink, such as `Slf4jDiagLog.sink()`. Initialize before
first acquiring a process-wide logger. A class loaded before startup can trigger
the fallback if it has a static logger field. For isolated tests, create
`DiagLogManager.create(configuration, sink)` and obtain the logger from it.

The example assumes the class has a `DiagLogger` called `log` and application
methods `decode` and `store` that can fail with `IOException`. Put the ID once
on the outer scope. Keep a low-severity message at the work it describes and
report an escaping failure at the boundary that owns the result.

```java
void importOrder(String importId, String input) throws IOException {
    try (DiagScope operation = log.with("import.id", importId).openScope("import order")) {
        try {
            final Order order;
            try (DiagScope stage = log.openDebugScope("decode order")) {
                log.debug("decoding order input");
                order = decode(input);
            }
            store(order);
        } catch (IOException failure) {
            operation.failure(failure);
            throw failure;
        }
    }
}
```

If the destination keeps the selected DEBUG and enclosing boundaries, quiet
decode calls are available for profiling. Use ordinary `openScope("decode order")` when
that level of boundary output is unnecessary. Use `logged("lookup", () -> cache.get(key))`
or `loggedDebug("lookup", () -> cache.get(key))` for a short callback with
try-with-resources lifetime semantics. Those convenience calls propagate callback
exceptions. Use the explicit handle when the operation needs to report failure,
activate, or attach context. Check the resolved API before using newer overloads.

Use `with(...)` for stable context additions and `DiagContextChange` for explicit
context removal or replacement. Capture mutable values at the log call, or
implement `LoggableSnapshotSource` to provide a bounded, detached representation.
`Loggable` can control the typed shape and redaction at the application boundary.
`OmittedLoggable` and `IdentityLoggable` can restrict the representation further.
Use lazy messages and context values only with stable captured inputs. Retention
can prolong the lifetime of anything a supplier captures.
[Diagnostic design review](diagnostic-design.md) · [Retention and destinations](retention-and-destinations.md)
