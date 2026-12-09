# Contributing to DiagLog

## Source setup

Install Eclipse Temurin 25 and use the checked-in Gradle wrapper. The Javadoc
tasks select that vendor. The libraries and JVM tools compile with `--release 17`,
so the same class files run on Java 17 and newer JVMs. The profiling and retention code uses Java 17 APIs
directly. If a future feature needs a newer JDK API, a multi-release JAR can provide the implementation
in `META-INF/versions/<release>/` through normal class loading. Qualify the base classes on Java 17 and
each version-specific implementation on the matching JVM and Native Image build.
[JAR specification](https://docs.oracle.com/en/java/javase/17/docs/specs/jar/jar.html#multi-release-jar-files) ·
[GraalVM reachability metadata](https://www.graalvm.org/jdk25/reference-manual/native-image/metadata/)

Put the required checkouts in one parent directory under these names.

```text
workspace/
    diaglog/
    gradle-build-identity/
    gradle-java-conventions/
    java-quality-gates/
    code-humanizer-java/
```

Check out the sibling repositories listed in [build-inputs.json](../../build-inputs.json).
[Gradle Build Identity](https://github.com/2pi-expressions/gradle-build-identity) · [Gradle Java Conventions](https://github.com/2pi-expressions/gradle-java-conventions) · [Java Quality Gates](https://github.com/2pi-expressions/java-quality-gates) · [Code Humanizer for Java](https://github.com/2pi-expressions/code-humanizer-java)

Run Gradle from the diaglog checkout.
From the DiagLog project root, install the tools and build the Java API reference.

```sh
./gradlew :cli:installDist :viewer:installDist :diaglog-api:javadoc
```

Open `api/build/docs/javadoc/index.html` for individual Java API contracts. See the
[tutorial](../users/tutorial.md#run-the-source-examples) for the built-in examples.

Stage the Maven publications for a separate consumer or release review with
`./gradlew stageMavenPublications verifyProviderPublications`. The file repository is
`build/maven-staging/`. The API and providers include their generated JavaDoc JARs.
The runtime's JavaDoc JAR contains its packaging reference. Inspect the artifact by its exact
version and classifier. [Java artifact reference](../../plugins/diaglog/skills/diaglog-java/references/java-reference.md)

## Checks

Run `./gradlew humanizerCheck check` from the DiagLog project root. The build compiles
the complete tutorial example and verifies that its visible Markdown extract exactly matches the source region.

The same check compiles the runnable application examples, records their output, and runs the built CLI
to compare fresh exports with the reviewed files. To run that comparison by itself, use
`./gradlew verifyExampleRecordings`. [Example projects and refresh workflow](../../examples/README.md)

Start with a test around `DiagSink` when changing which records are published. Drive a scope through the case you
want to change and check the emitted records, including the position of the scope markers. If your change affects
what a reader sees, exercise the command or viewer with a native recording from the tutorial as well.

Run `./gradlew :cli:nativeCompile :cli:nativeTest` to check the standalone CLI with GraalVM and UPX.
Run `./gradlew :viewer:desktopTest` with a desktop display and smoke-test the platform's JavaFX ZIP
on Java 17.

Unit tests use a small in-memory `DiagSink`; do not add a mocking framework or concrete production provider.
Test selection and lifecycle behavior independently from a provider's rendering. Any change to buffering must cover
lazy evaluation, sequence order, structural dependencies, bounded overflow and request/scope lifetime.

The shared standard PMD profile uses `CommentDefaultAccessModifier` with comments disabled as an escape hatch. Every
package-access declaration must carry `@PackageAccess`; the source-intent annotations artifact defines the marker. New analyzer findings require review.
The existing analyzer baselines identify assessed findings individually.

The public API is a reusable artifact surface. Additive convenience must not obscure whether an action activates,
flushes, clears, resets, changes context or closes a block. Keep `Throwable` separate and preserve SLF4J provider
replaceability.
