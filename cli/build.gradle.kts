// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets.UTF_8
import com.twopiexpressions.humanizer.java.gradle.TwoPiHumanizerExtension
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.jvm.application.tasks.CreateStartScripts
import org.gradle.testing.jacoco.plugins.JacocoPluginExtension
import org.gradle.testing.jacoco.tasks.JacocoReport

plugins {
    id("com.2pi-expressions.java-native-cli")
    id("com.2pi-expressions.humanizer.java")
    id("com.2pi-expressions.java-quality")
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(project(":inspection"))
    implementation(project(":diaglog-api"))
    implementation(libs.picocli)
    annotationProcessor(libs.picocli.codegen)
}

extensions.configure<TwoPiHumanizerExtension> {
    configFile.set(rootProject.layout.projectDirectory.file("../java-quality-gates/config/humanizer.yml"))
}

java.toolchain.languageVersion = JavaLanguageVersion.of(25)

application {
    mainClass = "com.twopiexpressions.diaglog.cli.DiagLogCli"
    applicationName = "diaglog"
}

graalvmNative.binaries.configureEach {
    buildArgs.add("-march=compatibility")
}

tasks.withType<CreateStartScripts>().configureEach {
    optsEnvironmentVar = "DIAGLOG_OPTS"
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    // Picocli's code generator intentionally claims only its own compile-time annotations. JSpecify and source
    // policy annotations need no processor, so javac's generic "unclaimed annotation" warning is not actionable.
    options.compilerArgs.addAll(listOf("-parameters", "-Xlint:all", "-Xlint:-processing", "-Werror"))
}

tasks.test {
    useJUnitPlatform()
}

tasks.processTestResources {
    from(rootProject.layout.projectDirectory.file("docs/examples/query-events.jsonl"))
}


// System.exit belongs to the installed command boundary, so run it in separate instrumented JVMs.
fun launcherTest(
    name: String, status: Int, arguments: List<String>, expectedOutput: String, expectedError: String = ""
) = tasks.register<JavaExec>(name) {
    group = "verification"
    description = "Checks the DiagLog launcher status and output for ${arguments.ifEmpty { listOf("(no arguments)") }}."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set(application.mainClass)
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
    args(arguments)
    isIgnoreExitValue = true
    val output = ByteArrayOutputStream()
    val error = ByteArrayOutputStream()
    standardOutput = output
    errorOutput = error
    doLast {
        val stdout = output.toString(UTF_8)
        val stderr = error.toString(UTF_8)
        val expectedExit = executionResult.get().exitValue == status
        val expectedStdout = if (expectedOutput.isEmpty()) stdout.isEmpty() else stdout.contains(expectedOutput)
        val expectedStderr = if (expectedError.isEmpty()) stderr.isEmpty() else stderr.contains(expectedError)
        require(expectedExit && expectedStdout && expectedStderr) {
            "Expected launcher status $status, stdout containing '$expectedOutput', and stderr '$expectedError'. " +
                "Actual status ${executionResult.get().exitValue}.\nstdout: $stdout\nstderr: $stderr"
        }
    }
}.also {
    extensions.getByType<JacocoPluginExtension>().applyTo(it.get())
}

val launcherHelp = launcherTest("launcherHelp", 0, listOf("--help"), "Usage: diaglog")
val launcherUsage = launcherTest("launcherUsage", 2, emptyList(), "Usage: diaglog")
val launcherFailure = launcherTest(
    "launcherFailure", 3,
    listOf("reorder", layout.buildDirectory.file("missing-launcher-input.jsonl").get().asFile.absolutePath),
    "", "input does not exist"
)
val launcherTests = listOf(launcherHelp, launcherUsage, launcherFailure)
val processTest = tasks.register("processTest") {
    group = "verification"
    description = "Runs inspection commands across the JVM process boundary."
    dependsOn(launcherTests)
}
tasks.named("check") { dependsOn(processTest) }
rootProject.tasks.named<JacocoReport>("jacocoCombinedCoverage") {
    dependsOn(processTest)
    executionData(*launcherTests.map { it.get() }.toTypedArray())
}
