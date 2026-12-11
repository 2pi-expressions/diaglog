# DiagLog for Java

[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)
[![Build checks](https://github.com/2pi-expressions/diaglog/actions/workflows/check.yml/badge.svg)](https://github.com/2pi-expressions/diaglog/actions/workflows/check.yml)
[![Maven Central](https://img.shields.io/maven-central/v/com.2pi-expressions/diaglog-api)](https://central.sonatype.com/artifact/com.2pi-expressions/diaglog-api)
[![GitHub Releases](https://img.shields.io/github/v/release/2pi-expressions/diaglog?sort=date&include_prereleases&label=GitHub%20Releases)](https://github.com/2pi-expressions/diaglog/releases)

The most useful clues to a production failure often occur in the seconds before it happens. Ordinary log
levels can hide those clues, and enabling debug logs afterward can mean waiting for an incident that is
hard to reproduce. DiagLog gives each job, request, transaction, or other operation a short history of its
own. A successful operation can discard its debug detail. A failing operation can deliver that history
with the error so you can investigate the first occurrence.

Named fields such as a job ID carry into nested work. DiagLog records the original event order alongside
the scope and context, so a person or coding agent can put delayed entries back in sequence and trace an
explanation to the original file and line. Giving AI agents enough evidence to investigate a failure as it
happens is a new use for DiagLog, and it revived the idea of sharing the library. [Why DiagLog exists](docs/users/why.md)

DiagLog aims to make this practical in production:

- **Performance.** Keep the normal logging path lightweight. Deferred message suppliers run when a record
  is delivered. Your existing logging destination still handles writing and rotation.
- **Memory.** Bound retained history by count and age, with limits for ordinary entries and scope structure.
  The retention policy can activate delivery or leave gap evidence when buffered detail is dropped.
- **Security and privacy.** Decide which values the application records and where the records go. Supply
  redacted or omitted representations for secrets, and capture small snapshots when logging mutable
  objects. The application and logging destination control access to recordings and exports.
- **Production profiling.** Measure time in the operations that matter using the scopes already present in
  diagnostic logging. Analyze existing boundary records offline or enable lightweight live measurements.
  [Scope profiling](docs/users/scope-profiling.md)

[Measured runtime results](docs/contributors/runtime-qualification-results.md) ·
[Learn the concepts and add logging](docs/users/tutorial.md) ·
[Query a sample recording](docs/users/tutorial/inspection.md) ·
[Set up an AI coding agent](docs/users/agent-plugin.md)

## Adding DiagLog

Use Java 17 or newer and choose one version for both API and runtime artifacts. The API goes on the compile
classpath and the implementation on the runtime classpath. [Dependency and provider guide](docs/users/java-dependencies.md)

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

## Inspect a recording

Pick a CLI or viewer download from **Assets** on the [Releases page](https://github.com/2pi-expressions/diaglog/releases).
Match the operating system and CPU in the filename, such as `linux-x86_64`, `macos-arm64` or
`windows-x86_64`. The standalone CLI runs without a Java installation, and the portable viewer bundles
its Java runtime. The cross-platform JVM CLI runs on Java 17 or newer. See [installing the tools](docs/users/distributions.md).

Download the [compact import log](examples/compact-import/log/message-first.log) to try a query.

```sh
diaglog query --context file=north.csv --full-context --format markdown message-first.log
```

For scope-aware recordings, the CLI restores original event order and exports matching operations in one file or one file per
operation. The desktop viewer uses the same queries and gives you a scope tree, an event timeline, and event
details. [CLI](cli/README.md) · [CLI options](docs/users/cli-options.md) · [Desktop viewer](viewer/README.md)

Search ordinary JUL, Logback, Log4j 2, or Spring Boot text when you need delivery-time, level, logger, and
message evidence. Use a scope-aware layout for complete blocks, inherited context, and timing by scope.
[Supported input formats](inspection/README.md#supported-inputs) · [Configuration](docs/users/configuration.md)

The runnable examples pair application source with its original logs and CLI exports. They cover
provider layouts, call sites, scope timing, activation and heap use after discarding successful history.
[Runnable examples](examples/README.md)

## Use DiagLog with a coding agent

Add this repository as a plugin marketplace and install `diaglog` to get skills for Java logging and
troubleshooting original recordings. [Client setup](docs/users/agent-plugin.md) ·
[Plugin package](plugins/diaglog/README.md)

## Contribute

Follow the [contributor guide](docs/contributors/contributor-guide.md) for sibling checkouts, JavaDoc, local
checks, and native builds. [Documentation index](docs/README.md) · [License](LICENSE) · [Attribution](NOTICE)

## Behind the project

[How DiagLog came to be](docs/provenance.md)

[Build and release](docs/contributors/releasing.md)
