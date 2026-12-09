// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

import com.twopiexpressions.humanizer.java.gradle.TwoPiHumanizerExtension
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.javadoc.Javadoc
import org.gradle.external.javadoc.StandardJavadocDocletOptions

plugins {
    `java-library`
    id("com.2pi-expressions.humanizer.java")
    id("com.2pi-expressions.java-quality")
}

repositories {
    mavenCentral()
}

dependencies {
    api(project(":diaglog-api"))
    testRuntimeOnly(project(":diaglog-runtime"))
    // javac reads the wire annotations on the exported normalized event type.
    api("com.fasterxml.jackson.core:jackson-annotations:2.21")
    implementation(platform("com.fasterxml.jackson:jackson-bom:2.21.8"))
    implementation("com.fasterxml.jackson.core:jackson-databind")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310")
    implementation("com.fasterxml.jackson.dataformat:jackson-dataformat-yaml")
    implementation("com.fasterxml.jackson.module:jackson-module-parameter-names")
}

extensions.configure<TwoPiHumanizerExtension> {
    configFile.set(rootProject.layout.projectDirectory.file("../java-quality-gates/config/humanizer.yml"))
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
    withSourcesJar()
    withJavadocJar()
}

val toolVersion = version.toString()
val writeToolVersion = tasks.register<WriteProperties>("writeToolVersion") {
    destinationFile.set(layout.buildDirectory.file("generated/tool-version/version.properties"))
    property("version", toolVersion)
}

tasks.processResources {
    from(writeToolVersion) {
        into("com/twopiexpressions/diaglog/inspection")
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-parameters", "-Xlint:all", "-Werror"))
}

tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).apply {
        encoding = "UTF-8"
        charSet = "UTF-8"
        addBooleanOption("Xdoclint:all", true)
        addBooleanOption("Werror", true)
        quiet()
    }
    isFailOnError = true
}

tasks.test {
    useJUnitPlatform()
}

tasks.register<JavaExec>("runNativeInspectionExample") {
    group = "application"
    description = "Writes the tutorial recording under the inspection module's build directory."
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.twopiexpressions.diaglog.inspection.NativeInspectionExample")
    val recording = layout.buildDirectory.file("events.jsonl")
    args(recording.get().asFile.absolutePath)
    outputs.file(recording)
}

tasks.register<JavaExec>("runScopeProfilingExample") {
    group = "application"
    description = "Writes both compact scope profiling examples and prints the live report."
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("example.diaglog.ScopeProfilingExample")
    val ordinary = layout.buildDirectory.file("scope-profile.log")
    val measured = layout.buildDirectory.file("scope-profile-measured.log")
    args(ordinary.get().asFile.absolutePath, measured.get().asFile.absolutePath)
    outputs.files(ordinary, measured)
}
