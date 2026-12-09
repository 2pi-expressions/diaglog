# Add DiagLog to a Java build

The published libraries and provider adapters require Java 17 or newer.

Maven and Gradle use the group `com.2pi-expressions`. Java imports use
`com.twopiexpressions` because each package component must be a valid Java identifier.

Compile against `com.2pi-expressions:diaglog-api` for loggers, configuration and extension interfaces. Add
`com.2pi-expressions:diaglog-runtime` only to the running application. This keeps the implementation outside
the application's compiler inputs and allows DiagLog to change it while preserving the API.

Use the same published version for both artifacts and any DiagLog adapter. The examples below name that version
`diaglogVersion`.

## Gradle

An application declares these dependencies in its build. A library that exposes DiagLog types in its public
signatures can use `api` in place of `implementation`. The application still selects the runtime.

```kotlin
dependencies {
    implementation("com.2pi-expressions:diaglog-api:$diaglogVersion")
    runtimeOnly("com.2pi-expressions:diaglog-runtime:$diaglogVersion")
}
```

## Maven

Set the `diaglog.version` property to the selected version in your application's POM. Maven's `runtime` scope keeps
the implementation off the main compile classpath and makes it available to the application and tests.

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

For both build tools, ship the matching JARs on the same application classpath and under the same defining class
loader. DiagLog loads one fixed class by name and keeps registration package-visible. Keep its package name when
shading. The API and runtime currently use the classpath split-package model. Avoid putting the two JARs in
separate named JPMS modules.

## Read JavaDoc for the version you resolved

The API and each provider adapter publish a `javadoc` classifier with the same group, artifact,
and version as their binary. Resolve that classifier from your usual artifact repository or cache,
extract the JAR, and open its `index.html`. The runtime's documentation artifact explains its
packaging contract and directs you to the public API. Use the JavaDoc for your resolved version
when checking whether a method is available. [Local Java reference and retrieval commands](../../plugins/diaglog/skills/diaglog-java/references/java-reference.md)

## Select an optional adapter at application startup

The API and the runtime depend on no logging library. By default DiagLog writes through the JDK's platform logging,
`System.Logger`, which reaches whatever logging the application routes platform logging to, or the JDK's own logging
otherwise. Platform logging takes only a level, a message and a throwable, so each message begins with DiagLog's
fields, including the original time. For JDK logging with the original time in its header, the exact level and the
call site as source, pass `JulDiagLog.sink()` from `diaglog-provider-jul` instead. When the application already uses
SLF4J, add `com.2pi-expressions:diaglog-provider-slf4j`, select
its binding directly and pass `Slf4jDiagLog.sink()` to `DiagLogging.initialize(...)`. Set `-Dslf4j.provider` to a
binding's exact class before any SLF4J use. The property belongs to SLF4J. DiagLog uses no provider discovery for its
own bootstrap.

| SLF4J destination | Binding on the runtime classpath | Explicit SLF4J provider class |
| --- | --- | --- |
| JUL | `org.slf4j:slf4j-jdk14` | `org.slf4j.jul.JULServiceProvider` |
| Logback | `ch.qos.logback:logback-classic` | `ch.qos.logback.classic.spi.LogbackServiceProvider` |
| Log4j 2 | `org.apache.logging.log4j:log4j-slf4j2-impl` | `org.apache.logging.slf4j.SLF4JServiceProvider` |

Add an adapter when the application needs to enrich provider-native entries, including ones from third-party
libraries, with DiagLog metadata. Use Gradle `implementation` or Maven's default compile scope in the startup
module that calls the wrapper. Declare the provider API directly if startup imports it. The adapters are
independent of each other and of the runtime implementation JAR.

| Adapter under `com.2pi-expressions` | Source | Build and dependency declarations |
| --- | --- | --- |
| `diaglog-provider-jul` | [JulDiagLog.java](../../provider-jul/src/main/java/com/twopiexpressions/diaglog/jul/JulDiagLog.java) | [Gradle](../../provider-jul/build.gradle.kts) |
| `diaglog-provider-logback` | [LogbackDiagLog.java](../../provider-logback/src/main/java/com/twopiexpressions/diaglog/logback/LogbackDiagLog.java) | [Gradle](../../provider-logback/build.gradle.kts) |
| `diaglog-provider-log4j2` | [Log4jDiagLog.java](../../provider-log4j2/src/main/java/com/twopiexpressions/diaglog/log4j2/Log4jDiagLog.java) | [Gradle](../../provider-log4j2/build.gradle.kts) |
| `diaglog-provider-jcl` | [Commons Logging setup](../../provider-jcl/README.md) | [Gradle](../../provider-jcl/build.gradle.kts) |
| `diaglog-provider-tinylog` | [TinyLog setup](../../provider-tinylog/README.md) | [Gradle](../../provider-tinylog/build.gradle.kts) |
| `diaglog-provider-slf4j` | [SLF4J destination](../../provider-slf4j/README.md) | [Gradle](../../provider-slf4j/build.gradle.kts) |

## Verify the published libraries

The [runnable example's Gradle build](../../build.gradle.kts) exercises these API and runtime scopes with local
projects. `./gradlew verifyProviderPublications` checks the generated Maven and Gradle metadata for the API, runtime,
and each optional adapter. The build's `@PackageAccess` checks use the Humanizer annotations from the
source checkout during compilation.

JSpecify, Error Prone annotations, SpotBugs annotations, and SpotBugs’ JSR-305 dependency carry information
for compilation and analysis. Maven’s `compile` scope also includes them on the runtime classpath.
Gradle module metadata exposes them through the compile variant.
[Provider layout and capture](provider-layouts.md)
