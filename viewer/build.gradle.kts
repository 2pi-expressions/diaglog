// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

import com.twopiexpressions.humanizer.java.gradle.TwoPiHumanizerExtension
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.jvm.application.scripts.JavaAppStartScriptGenerationDetails
import org.gradle.jvm.application.scripts.ScriptGenerator
import org.gradle.jvm.application.scripts.TemplateBasedScriptGenerator
import org.gradle.jvm.application.tasks.CreateStartScripts

plugins {
    id("com.2pi-expressions.java-native-cli")
    id("com.2pi-expressions.humanizer.java")
    id("com.2pi-expressions.java-quality")
}

repositories {
    mavenCentral()
}

val javaFxVersion = "21.0.13.1"
val javaFxNotices = layout.projectDirectory.dir("licenses/openjfx-$javaFxVersion")
require(javaFxNotices.file("SOURCE.md").asFile.isFile) {
    "Include the upstream notices for OpenJFX $javaFxVersion in ${javaFxNotices.asFile}."
}
val platform = providers.gradleProperty("diaglog.javafxPlatform").orElse(
    providers.systemProperty("os.name").zip(providers.systemProperty("os.arch")) { os, arch ->
        val arm64 = arch == "aarch64" || arch == "arm64"
        val x64 = arch == "amd64" || arch == "x86_64"
        when {
            os.startsWith("Linux") && arm64 -> "linux-aarch64"
            os.startsWith("Linux") && x64 -> "linux"
            os.startsWith("Mac") && arm64 -> "mac-aarch64"
            os.startsWith("Mac") && x64 -> "mac"
            os.startsWith("Windows") && x64 -> "win"
            else -> throw GradleException("No packaged JavaFX runtime for $os ($arch).")
        }
    }
).map { classifier ->
    require(classifier in setOf("linux", "linux-aarch64", "mac", "mac-aarch64", "win")) {
        "Unknown DiagLog JavaFX platform: $classifier"
    }
    classifier
}

dependencies {
    for (module in listOf("base", "graphics", "controls")) {
        implementation(platform.map { "org.openjfx:javafx-$module:$javaFxVersion:$it" }) {
            isTransitive = false
        }
    }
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
    mainClass = "com.twopiexpressions.diaglog.viewer.DiagLogViewer"
    applicationName = "diaglog-viewer"
}

distributions.main {
    contents.from(rootProject.files("LICENSE", "NOTICE"))
    contents.from(javaFxNotices) { into("licenses/openjfx") }
}

tasks.named<Zip>("distZip") {
    archiveClassifier.set(platform)
}

tasks.named<Tar>("distTar") {
    archiveClassifier.set(platform)
}

tasks.withType<CreateStartScripts>().configureEach {
    optsEnvironmentVar = "DIAGLOG_VIEWER_OPTS"
    defaultJvmOpts = listOf("--add-modules=javafx.controls", "--enable-native-access=javafx.graphics")
    unixStartScriptGenerator = withJavaFxModulePath(unixStartScriptGenerator)
    windowsStartScriptGenerator = withJavaFxModulePath(windowsStartScriptGenerator)
}

// Use the stock Gradle launchers with JavaFX on the module path and the application on the classpath.
fun withJavaFxModulePath(generator: ScriptGenerator): ScriptGenerator {
    val templateGenerator = generator as TemplateBasedScriptGenerator
    val template = templateGenerator.template.asString()
    val condition = "mainClassName.startsWith('--module ')"
    require(condition in template) { "The Gradle start-script template must support a module path." }
    templateGenerator.template = resources.text.fromString(template.replace(condition, "modulePath"))
    return ScriptGenerator { details, writer ->
        val (modular, ordinary) = details.classpath.partition { it.substringAfterLast('/').startsWith("javafx-") }
        templateGenerator.generateScript(object : JavaAppStartScriptGenerationDetails by details {
            override fun getClasspath(): List<String> = ordinary
            override fun getModulePath(): List<String> = modular
        }, writer)
    }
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

testing.suites.register<JvmTestSuite>("desktopTest") {
    useJUnitJupiter(libs.versions.junit.get())
    dependencies {
        implementation(project())
        implementation(libs.picocli)
        implementation("org.jspecify:jspecify:1.0.0")
    }
    targets.configureEach {
        testTask.configure {
            javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
            systemProperty(
                "diaglog.desktop.recording",
                rootProject.file("docs/examples/query-events.jsonl").absolutePath
            )
        }
    }
}

// The interaction suite directly exercises JavaFX controls as well as the launcher.
configurations.named("desktopTestImplementation") {
    extendsFrom(configurations.implementation.get())
}
