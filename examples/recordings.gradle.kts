// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.process.ExecOperations
import java.nio.charset.StandardCharsets
import javax.inject.Inject

// Keep provider implementations in separate JVMs, with the same CLI distribution inspecting each recording.
abstract class ExampleExecution @Inject constructor(val java: ExecOperations)

data class ExampleRecording(
    val directory: String,
    val main: String,
    val dependencies: List<String>,
    val commands: List<List<String>>,
    val properties: Map<String, String> = emptyMap(),
    val jvmOptions: List<String> = emptyList(),
    val bindings: List<String> = emptyList()
)

val inspection = ":inspection"
val facade = ":diaglog-provider-slf4j"
val recordingExamples = listOf(
    ExampleRecording(
        "checkout-jsonl", "CheckoutExample", listOf(inspection),
        listOf(
            listOf("query", "--block-min-level", "error", "--full-context", "--format", "markdown",
                "--out", "output/failure.md", "log/checkout.jsonl"),
            listOf("query", "--block-activation", "any", "--full-context", "--format", "markdown",
                "--out-dir", "output/activated", "log/checkout.jsonl")
        )
    ),
    ExampleRecording(
        "compact-import", "CompactImportExample", listOf(inspection),
        listOf(
            listOf("query", "--context", "file=north.csv", "--full-context", "--format", "markdown",
                "--out", "output/north.md", "log/context-first.log"),
            listOf("profile", "--format", "tsv", "--out", "output/profile.tsv", "log/message-first.log")
        )
    ),
    ExampleRecording(
        "jul-console", "JulConsoleExample", listOf(":diaglog-provider-jul"),
        listOf(
            listOf("reorder", "--input-format", "jul", "--out", "output/ordered.jsonl", "log/jul.log"),
            listOf("query", "--input-format", "jul", "--min-level", "warn", "--format", "markdown",
                "--out", "output/warnings.md", "log/jul.log")
        )
    ),
    ExampleRecording(
        "logback-layout", "LogbackExample", listOf(facade,
            "ch.qos.logback:logback-classic:1.6.8", "org.slf4j:slf4j-api:2.0.20"),
        listOf(
            listOf("query", "--input-format", "logback", "--min-level", "warn", "--format", "markdown",
                "--out", "output/warnings.md", "log/logback.log"),
            listOf("query", "--input-layout", "delivery:iso occurrence:iso level logger message", "--input-separator",
                "pipe", "--min-level", "warn", "--format", "markdown", "--out", "output/two-clocks.md",
                "log/two-clocks.log")
        ),
        mapOf("slf4j.provider" to "ch.qos.logback.classic.spi.LogbackServiceProvider",
            "logback.configurationFile" to file("examples/logback-layout/src/logback.xml").absolutePath)
    ),
    ExampleRecording(
        "log4j2-layout", "Log4j2Example", listOf(facade),
        listOf(
            listOf("reorder", "--input-format", "log4j2", "--format", "markdown",
                "--out", "output/provider-level.md", "log/log4j2.log"),
            listOf("query", "--input-format", "log4j2", "--min-level", "fatal", "--format", "markdown",
                "--out", "output/fatal.md", "log/original-level.log")
        ),
        mapOf("slf4j.provider" to "org.apache.logging.slf4j.SLF4JServiceProvider",
            "log4j2.configurationFile" to file("examples/log4j2-layout/src/log4j2.xml").absolutePath),
        bindings = listOf("org.apache.logging.log4j:log4j-core:2.26.1",
            "org.apache.logging.log4j:log4j-slf4j2-impl:2.26.1")
    ),
    ExampleRecording(
        "quiet-siblings", "QuietSiblingsExample", listOf(inspection),
        listOf(
            listOf("query", "--message", "heap sampled", "--full-context", "--format", "markdown",
                "--out", "output/heap.md", "log/siblings.log"),
            listOf("query", "--block-activation", "automatic", "--full-context", "--format", "markdown",
                "--out", "output/failure.md", "log/siblings.log")
        ),
        jvmOptions = listOf("-Xms32m", "-Xmx32m", "-XX:+UseSerialGC")
    )
)

val exampleSources = extensions.getByType<SourceSetContainer>()
val exampleJava = extensions.getByType<JavaToolchainService>().launcherFor {
    languageVersion.set(JavaLanguageVersion.of(25))
}
val exampleExecution = objects.newInstance(ExampleExecution::class.java).java
val cliLibraries = project(":cli").layout.buildDirectory.dir("install/diaglog/lib")
val scratch = layout.buildDirectory.dir("example-recordings")

val recordings = recordingExamples.associate { example ->
    val name = example.directory.split('-').joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
    val source = exampleSources.create("recorded${name}Example") {
        java.setSrcDirs(listOf("examples/${example.directory}/src"))
    }
    dependencies {
        add(source.implementationConfigurationName, dependencyFactory.createProjectDependency(":diaglog-api"))
        add(source.runtimeOnlyConfigurationName, dependencyFactory.createProjectDependency(":diaglog-runtime"))
        add(source.compileOnlyConfigurationName, "org.jspecify:jspecify:1.0.0")
        for (dependency in example.dependencies) {
            if (dependency.startsWith(":")) {
                add(source.implementationConfigurationName, dependencyFactory.createProjectDependency(dependency))
            } else {
                add(source.implementationConfigurationName, dependency)
            }
        }
        example.bindings.forEach { add(source.runtimeOnlyConfigurationName, it) }
    }
    tasks.named<JavaCompile>(source.compileJavaTaskName) {
        options.release.set(17)
    }
    val destination = scratch.map { it.dir(example.directory) }
    val capture = tasks.register("record${name}Example") {
        group = "application"
        description = "Runs the ${example.directory} application and CLI recipes into build/example-recordings."
        dependsOn(source.classesTaskName, ":cli:installDist")
        inputs.files(source.runtimeClasspath, cliLibraries)
        inputs.files(fileTree("examples/${example.directory}/src"))
        inputs.property("commands", example.commands.flatten())
        inputs.property("properties", example.properties)
        inputs.property("jvmOptions", example.jvmOptions)
        outputs.dir(destination)
        val libraries = files(cliLibraries.map { it.asFileTree })
        doLast {
            val work = destination.get().asFile.canonicalFile
            delete(work)
            val log = work.resolve("log").apply { mkdirs() }
            val out = work.resolve("output").apply { mkdirs() }
            exampleExecution.javaexec {
                executable = exampleJava.get().executablePath.asFile.absolutePath
                classpath = source.runtimeClasspath
                mainClass.set("example.diaglog.${example.main}")
                workingDir(work)
                systemProperties(example.properties)
                jvmArgs(example.jvmOptions)
                args(log.absolutePath)
            }
            require(log.walkTopDown().any { it.isFile }) { "${example.directory} did not write a recording" }
            for (command in example.commands) {
                exampleExecution.javaexec {
                    executable = exampleJava.get().executablePath.asFile.absolutePath
                    classpath = libraries
                    mainClass.set("com.twopiexpressions.diaglog.cli.DiagLogCli")
                    workingDir(work)
                    args(command)
                }
            }
            val sourcePrefix = work.absolutePath + File.separator
            val jsonPrefix = groovy.json.JsonOutput.toJson(sourcePrefix).removeSurrounding("\"")
            out.walkTopDown().filter { it.isFile }.forEach { result ->
                val normalized = result.readText(StandardCharsets.UTF_8)
                    .replace(jsonPrefix, "").replace(sourcePrefix, "")
                    .replace("log\\\\", "log/").replace("log\\", "log/")
                result.writeText(normalized, StandardCharsets.UTF_8)
            }
        }
    }
    example.directory to capture
}

val generateExampleRecordings = tasks.register("generateExampleRecordings") {
    group = "application"
    description = "Runs every example and retains the recordings and CLI exports under build/example-recordings."
    dependsOn(recordings.values)
}

fun File.snapshotFiles(): Map<String, File> = listOf("log", "output").flatMap { name ->
    resolve(name).walkTopDown().filter { it.isFile }.toList()
}.associateBy { it.relativeTo(this).invariantSeparatorsPath }

fun comparableRecording(example: String, path: String, file: File): String {
    val lf = file.readText(StandardCharsets.UTF_8).replace("\r\n", "\n")
    return when {
        example == "checkout-jsonl" && path.endsWith(".jsonl") -> lf.replace(
            Regex("""("threadId":)\d+(,"threadName":"main")"""), "$1<main thread id>$2"
        )
        example == "checkout-jsonl" && path.endsWith(".md") -> lf.replace(
            Regex("""(?m)^(- Thread: `)\d+( main`)$"""), "$1<main thread id>$2"
        )
        example == "quiet-siblings" -> lf.replace(
            Regex("""("(?:heapUsedBytes|heapLimitBytes)":|`(?:heapUsedBytes|heapLimitBytes)`: `)\d+"""),
            "$1<live heap value>",
        )
        example == "logback-layout" && path == "log/two-clocks.log" -> lf.replace(
            Regex("""(?m)^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z(?= \| )"""), "<delivery clock>"
        )
        example == "logback-layout" && path == "output/two-clocks.md" -> lf.replace(
            Regex("""(?m)^(- Delivery time: `)[0-9T:Z.\-]+(`)$"""), "$1<delivery clock>$2"
        )
        else -> lf
    }
}

val verifyExampleRecordings = tasks.register("verifyExampleRecordings") {
    group = "verification"
    description = "Compares real recordings and CLI exports with the reviewed example snapshots."
    dependsOn(generateExampleRecordings)
    inputs.dir(scratch)
    inputs.files(fileTree("examples") { include("*/log/**", "*/output/**") })
    doLast {
        val differences = buildList {
            for (name in recordings.keys) {
                val generated = scratch.get().asFile.resolve(name).snapshotFiles()
                val committed = file("examples/$name").snapshotFiles()
                for (path in (generated.keys + committed.keys).sorted()) {
                    val actual = generated[path]
                    val expected = committed[path]
                    if (actual == null || expected == null
                        || comparableRecording(name, path, actual) != comparableRecording(name, path, expected)
                    ) {
                        add("examples/$name/$path")
                    }
                }
            }
        }
        require(differences.isEmpty()) {
            "Example recordings differ. Review build/example-recordings and run refreshExampleRecordings when intended:\n" +
                differences.joinToString("\n")
        }
    }
}

tasks.register("refreshExampleRecordings") {
    group = "documentation"
    description = "Copies newly recorded example logs and CLI exports into their reviewable repository locations."
    dependsOn(generateExampleRecordings)
    doLast {
        for (name in recordings.keys) {
            for ((path, generated) in scratch.get().asFile.resolve(name).snapshotFiles()) {
                val destination = file("examples/$name/$path")
                destination.parentFile.mkdirs()
                generated.copyTo(destination, overwrite = true)
            }
        }
    }
}

tasks.named("check") { dependsOn(verifyExampleRecordings) }
