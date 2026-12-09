// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

import groovy.json.JsonOutput
import java.security.MessageDigest
import java.util.HexFormat
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import net.ltgt.gradle.errorprone.errorprone
import com.twopiexpressions.humanizer.java.gradle.TwoPiHumanizerExtension

plugins {
    id("com.2pi-expressions.humanizer.java")
    id("com.2pi-expressions.java-quality")
}

extensions.configure<TwoPiHumanizerExtension> {
    configFile.set(rootProject.layout.projectDirectory.file("../java-quality-gates/config/humanizer.yml"))
}

sourceSets.main {
    java.srcDir(rootProject.file("src/providerSupport/java"))
    for (provider in listOf("jul", "logback", "log4j2", "jcl", "tinylog")) {
        java.srcDir(rootProject.file("provider-$provider/src/providerTest/java"))
    }
    java.exclude("**/*ProviderTest.java")
}

dependencies {
    implementation(project(":diaglog-api"))
    runtimeOnly(project(":diaglog-runtime"))
    // Provider benchmarks deliver DiagLog's records through SLF4J into the provider being measured.
    implementation(project(":diaglog-provider-slf4j"))
    implementation("org.openjdk.jmh:jmh-core:1.37")
    // Fixtures for other providers are never loaded by a fork with a different provider.
    compileOnly(project(":diaglog-provider-jul"))
    compileOnly(project(":diaglog-provider-logback"))
    compileOnly(project(":diaglog-provider-log4j2"))
    compileOnly(project(":diaglog-provider-jcl"))
    compileOnly(project(":diaglog-provider-tinylog"))
}

dependencyLocking {
    lockAllConfigurations()
}

val jmhGenerator = configurations.create("jmhGenerator") {
    isCanBeResolved = true
    isCanBeConsumed = false
}
dependencies.add(jmhGenerator.name, "org.openjdk.jmh:jmh-generator-annprocess:1.37")

val generatedHarnessSources = layout.buildDirectory.dir("generated/sources/jmh")
val generatedHarnessResources = layout.buildDirectory.dir("generated/resources/jmh")
val main = sourceSets.main.get()
val generateJmhHarness = tasks.register<JavaCompile>("generateJmhHarness") {
    dependsOn(tasks.named("compileJava"))
    javaCompiler.set(javaToolchains.compilerFor(java.toolchain))
    source(main.allJava)
    classpath = main.compileClasspath
    options.annotationProcessorPath = jmhGenerator
    options.generatedSourceOutputDirectory.set(generatedHarnessSources)
    destinationDirectory.set(generatedHarnessResources)
    options.release.set(17)
    options.compilerArgs.addAll(listOf("-proc:only", "-Xlint:-processing"))
    options.errorprone.enabled.set(false)
}
val compileJmhHarness = tasks.register<JavaCompile>("compileJmhHarness") {
    dependsOn(generateJmhHarness)
    javaCompiler.set(javaToolchains.compilerFor(java.toolchain))
    source(generatedHarnessSources)
    classpath = main.compileClasspath + main.output
    destinationDirectory.set(layout.buildDirectory.dir("classes/jmh"))
    options.release.set(17)
    // Generated JMH harness code is not maintained source. The ordinary check still analyzes main classes.
    options.errorprone.enabled.set(false)
}

val slf4jProviders = mapOf(
    "jul" to "org.slf4j.jul.JULServiceProvider",
    "logback" to "ch.qos.logback.classic.spi.LogbackServiceProvider",
    "log4j2" to "org.apache.logging.slf4j.SLF4JServiceProvider",
    "jcl" to "org.slf4j.jul.JULServiceProvider",
    "tinylog" to "org.slf4j.nop.NOPServiceProvider",
    "core" to "org.slf4j.nop.NOPServiceProvider"
)
val adapters = mapOf(
    "jul" to "org.slf4j:slf4j-jdk14:2.0.20",
    "logback" to null,
    "log4j2" to "org.apache.logging.log4j:log4j-slf4j2-impl:2.26.1",
    "jcl" to "org.slf4j:slf4j-jdk14:2.0.20",
    "tinylog" to "org.slf4j:slf4j-nop:2.0.20"
)

val qualifiedGroups = setOf("org.slf4j", "ch.qos.logback", "org.apache.logging.log4j", "commons-logging", "org.tinylog")
val benchmarkGradleVersion = gradle.gradleVersion
val coreRuntime = configurations.named(main.runtimeClasspathConfigurationName)
for (provider in listOf("core") + adapters.keys) {
    val providerRuntime = configurations.create("${provider}BenchmarkRuntime") {
        isCanBeConsumed = false
        isCanBeResolved = true
        attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
    }
    if (provider in adapters) {
        dependencies.add(providerRuntime.name, dependencies.project(mapOf("path" to ":diaglog-provider-$provider")))
        if (provider == "jcl") {
            dependencies.add(providerRuntime.name, dependencies.project(mapOf("path" to ":diaglog-provider-jul")))
        }
        adapters[provider]?.let { dependencies.add(providerRuntime.name, it) }
    } else {
        dependencies.add(providerRuntime.name, "org.slf4j:slf4j-nop:2.0.20")
    }
    tasks.register<JavaExec>("benchmark${provider.replaceFirstChar(Char::titlecase)}") {
        group = "verification"
        description = "Measures DiagLog with the $provider delivery path in isolated JMH forks."
        javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
        dependsOn(compileJmhHarness)
        classpath = main.runtimeClasspath + providerRuntime + files(
            compileJmhHarness.flatMap { it.destinationDirectory },
            generatedHarnessResources
        )
        mainClass.set("org.openjdk.jmh.Main")
        val label = providers.gradleProperty("diaglog.benchmark.label").orElse("")
        val stem = label.map { if (it.isBlank()) provider else "$provider-$it" }
        val output = layout.buildDirectory.file(stem.map { "reports/benchmarks/$it.json" })
        val provenance = layout.buildDirectory.file(stem.map { "reports/benchmarks/$it.environment.json" })
        val loggingModules = coreRuntime.get().incoming.artifacts.resolvedArtifacts.zip(
            providerRuntime.incoming.artifacts.resolvedArtifacts
        ) { core, adapter ->
            (core + adapter).mapNotNull { it.id.componentIdentifier as? ModuleComponentIdentifier }
                .filter { it.group in qualifiedGroups }
                .map { "${it.group}:${it.module}:${it.version}" }.distinct().sorted()
        }
        val threads = providers.gradleProperty("diaglog.benchmark.threads").orElse("1")
        val forks = providers.gradleProperty("diaglog.benchmark.forks").orElse("2")
        val seconds = providers.gradleProperty("diaglog.benchmark.seconds").orElse("1s")
        val selection = providers.gradleProperty("diaglog.benchmark.include").orElse(
            if (provider == "core") "RuntimeBenchmark" else "ProviderBenchmark"
        )
        doFirst {
            val recording = output.get().asFile
            recording.parentFile.mkdirs()
            // A failed run must not leave a previous environment attached to a partial replacement.
            provenance.get().asFile.delete()
            args(selection.get(), "-t", threads.get(), "-f", forks.get(), "-wi", "3", "-i", "4",
                "-w", seconds.get(), "-r", seconds.get(), "-prof", "gc", "-foe", "true",
                "-rf", "json", "-rff", recording.path,
                "-jvmArgsAppend", "-Xms128m -Xmx128m -Ddiaglog.benchmark.provider=$provider " +
                "-Dslf4j.provider=${slf4jProviders.getValue(provider)}")
        }
        doLast {
            val sha256 = MessageDigest.getInstance("SHA-256").digest(output.get().asFile.readBytes())
            val details = mapOf(
                "recordingSha256" to HexFormat.of().formatHex(sha256),
                "gradle" to benchmarkGradleVersion,
                "loggingModules" to loggingModules.get()
            )
            provenance.get().asFile.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(details)) + "\n")
        }
    }
}

for ((taskName, arguments) in mapOf(
    "boundedRetention" to emptyList(),
    "boundedRetentionWithFlushes" to listOf("flush")
)) {
    tasks.register<JavaExec>(taskName) {
        group = "verification"
        description = "Runs a long-lived mixed-scope request within a 32 MiB heap."
        javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
        classpath = main.runtimeClasspath + configurations.getByName("coreBenchmarkRuntime")
        mainClass.set("com.twopiexpressions.diaglog.qualification.RetentionProbe")
        args(arguments)
        maxHeapSize = "32m"
        doLast { logger.lifecycle("Delivered 1,000,000 scope pairs in one request with a 32 MiB heap.") }
    }
    tasks.named("check") {
        dependsOn(taskName)
    }
}

apply(from = "benchmark-report.gradle.kts")
