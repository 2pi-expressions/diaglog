// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

import com.twopiexpressions.humanizer.java.gradle.TwoPiHumanizerExtension
import groovy.json.JsonSlurper
import org.cyclonedx.gradle.CyclonedxAggregateTask
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.tasks.javadoc.Javadoc
import org.gradle.external.javadoc.StandardJavadocDocletOptions
import org.gradle.plugins.signing.SigningExtension
import org.gradle.testing.jacoco.plugins.JacocoPluginExtension
import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile

plugins {
    id("com.2pi-expressions.gradle.build-identity")
    `java-library`
    id("com.2pi-expressions.humanizer.java")
    id("com.2pi-expressions.java-quality")
    id("com.2pi-expressions.java-supply-chain") apply false
}

group = "com.2pi-expressions"
apply(plugin = "com.2pi-expressions.java-supply-chain")

tasks.named<CyclonedxAggregateTask>("cyclonedxBom") {
    // The aggregate describes the complete DiagLog distribution. Giving it a
    // distinct identity prevents its metadata component from colliding with
    // the root library when a tool module depends on that library.
    componentName.set("diaglog-distribution")
}

// Build tooling, tests, and GraalVM use the JDK 25 toolchain.
val userJavaRelease = 17
allprojects {
    pluginManager.withPlugin("java") {
        tasks.named<JavaCompile>("compileJava") {
            options.release.set(userJavaRelease)
        }
        // Use the same doclet for local checks, staging, and tagged CI.
        val releaseJavadoc = extensions.getByType<JavaToolchainService>().javadocToolFor {
            languageVersion.set(JavaLanguageVersion.of(25))
            vendor.set(JvmVendorSpec.ADOPTIUM)
        }
        tasks.withType<Javadoc>().configureEach {
            javadocTool.set(releaseJavadoc)
            (options as StandardJavadocDocletOptions).addBooleanOption("-no-fonts", true)
        }
    }
}

subprojects {
    group = rootProject.group
    version = rootProject.version
}

val mavenStaging = layout.buildDirectory.dir("maven-staging")
allprojects {
    tasks.withType<Jar>().configureEach {
        from(rootProject.files("LICENSE", "NOTICE")) {
            into("META-INF")
        }
    }
    pluginManager.withPlugin("maven-publish") {
        val key = providers.environmentVariable("SIGNING_KEY")
        if (key.isPresent) {
            pluginManager.apply("signing")
            extensions.configure<SigningExtension> {
                isRequired = true
                useInMemoryPgpKeys(key.get(), providers.environmentVariable("SIGNING_PASSWORD").orElse("").get())
                sign(extensions.getByType<PublishingExtension>().publications)
            }
        }
        extensions.configure<PublishingExtension> {
            repositories.maven {
                name = "staging"
                url = mavenStaging.get().asFile.toURI()
            }
            publications.withType<MavenPublication>().configureEach {
                pom {
                    licenses {
                        license {
                            name.set("Apache License 2.0")
                            url.set("https://www.apache.org/licenses/LICENSE-2.0")
                            distribution.set("repo")
                        }
                    }
                }
            }
        }
    }
}

extensions.configure<TwoPiHumanizerExtension> {
    configFile.set(layout.projectDirectory.file("../java-quality-gates/config/humanizer.yml"))
}

// DiagLog runs every Humanizer feature at its own default. The shared settings turn overload checks off for the
// other consumers, so this build turns them back on in every Java project.
allprojects {
    plugins.withId("com.2pi-expressions.humanizer.java") {
        extensions.configure<TwoPiHumanizerExtension> {
            setting("check-overloads", "on")
            // One Humanizer pass covers both Java 17 production sources and Java 25 test sources.
            sourceLevel.set(25)
        }
    }
}

repositories {
    mavenCentral()
}

dependencyLocking {
    lockAllConfigurations()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
    withSourcesJar()
    withJavadocJar()
}

val examplesSourceSet = sourceSets.create("examples")
tasks.named<JavaCompile>(examplesSourceSet.compileJavaTaskName) {
    options.release.set(userJavaRelease)
}

dependencies {
    add(examplesSourceSet.implementationConfigurationName, project(":diaglog-api"))
    add(examplesSourceSet.implementationConfigurationName, project(":diaglog-provider-slf4j"))
    add(examplesSourceSet.compileOnlyConfigurationName, libs.jspecify)
    add(examplesSourceSet.runtimeOnlyConfigurationName, project(":diaglog-runtime"))
    add(examplesSourceSet.runtimeOnlyConfigurationName, "org.slf4j:slf4j-simple:2.0.20")
}

val tutorialOutput = layout.buildDirectory.file("reports/examples/tutorial.log")
val runDiagLogExample = tasks.register<JavaExec>("runDiagLogExample") {
    group = "application"
    description = "Runs the compiled DiagLog failure-activation example."
    classpath = examplesSourceSet.runtimeClasspath
    mainClass.set("com.twopiexpressions.diaglog.examples.DiagLoggingExample")
    enableAssertions = true
    outputs.file(tutorialOutput)
    val recording = ByteArrayOutputStream()
    errorOutput = recording
    doLast {
        val output = recording.toString(StandardCharsets.UTF_8)
        tutorialOutput.get().asFile.apply {
            parentFile.mkdirs()
            writeText(output)
        }
        logger.lifecycle("Tutorial captured its expected example failure in ${tutorialOutput.get().asFile.name}.")
        val opening = output.indexOf("scope opened: transaction")
        val retained = output.indexOf("loading entity state")
        val failure = output.indexOf("scope failed: transaction")
        require(opening >= 0 && retained > opening && failure > retained) {
            "Tutorial must preserve scope and retained entries before the application failure."
        }
        require("example persistence failure" in output && "checked queued work" in output
            && "[redacted]" in output && "temporary-credential" !in output) {
            "Tutorial must record the expected failure and safe structured context."
        }
    }
    systemProperty("slf4j.provider", "org.slf4j.simple.SimpleServiceProvider")
    systemProperty("org.slf4j.simpleLogger.defaultLogLevel", "trace")
    systemProperty("org.slf4j.simpleLogger.showDateTime", "true")
    systemProperty("org.slf4j.simpleLogger.dateTimeFormat", "yyyy-MM-dd'T'HH:mm:ss.SSSXXX")
}

extensions.getByType<JacocoPluginExtension>().applyTo(runDiagLogExample.get())

val sqlExamples = sourceSets.create("sqlExamples")
tasks.named<JavaCompile>(sqlExamples.compileJavaTaskName) {
    options.release.set(userJavaRelease)
}
dependencies {
    add(sqlExamples.compileOnlyConfigurationName, libs.jspecify)
    add(sqlExamples.compileOnlyConfigurationName, libs.spotbugs.annotations)
    add(sqlExamples.runtimeOnlyConfigurationName, "org.duckdb:duckdb_jdbc:2.0.1.0")
}
val verifySqlExamples = tasks.register<JavaExec>("verifySqlExamples") {
    group = "verification"
    classpath = sqlExamples.runtimeClasspath
    mainClass.set("example.diaglog.DuckDbExamples")
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    inputs.files(fileTree("docs/examples"))
}
val verifyAttributionAndRetentionExamples = tasks.register<JavaExec>("verifyAttributionAndRetentionExamples") {
    group = "verification"
    classpath = examplesSourceSet.runtimeClasspath
    mainClass.set("com.twopiexpressions.diaglog.examples.VerifyDocumentationExamples")
    enableAssertions = true
}
extensions.getByType<JacocoPluginExtension>().applyTo(verifyAttributionAndRetentionExamples.get())
tasks.named("check") { dependsOn(verifySqlExamples) }

val runtimeExampleClass = "example.diaglog.NativeRuntimeExample"
val verifyRuntimeExample = tasks.register<JavaExec>("verifyRuntimeExample") {
    group = "verification"
    description = "Executes the public runtime example and its behavioral assertions on the JVM."
    classpath = examplesSourceSet.runtimeClasspath
    mainClass.set(runtimeExampleClass)
}
extensions.getByType<JacocoPluginExtension>().applyTo(verifyRuntimeExample.get())

val nativeRuntimeDirectory = layout.buildDirectory.dir("native/runtime-contract")
val graalvm = javaToolchains.launcherFor {
    languageVersion.set(JavaLanguageVersion.of(25))
    nativeImageCapable.set(true)
}
val runtimeNativeOptions = listOf("--exact-reachability-metadata", "-Os")
val compileNativeRuntime = tasks.register<Exec>("compileNativeRuntime") {
    group = "verification"
    description = "Builds a standalone consumer of the packaged logging API and runtime."
    inputs.files(examplesSourceSet.runtimeClasspath)
    inputs.property("nativeOptions", runtimeNativeOptions)
    inputs.property("graalvmVersion", graalvm.map { it.metadata.jvmVersion })
    outputs.dir(nativeRuntimeDirectory)
    doFirst {
        val directory = nativeRuntimeDirectory.get().asFile.apply { mkdirs() }
        val windows = System.getProperty("os.name").startsWith("Windows")
        val executableName = if (windows) "native-image.cmd" else "native-image"
        executable = graalvm.get().metadata.installationPath.file("bin/$executableName").asFile.path
        workingDir(directory)
        args(runtimeNativeOptions)
        args("-cp", examplesSourceSet.runtimeClasspath.asPath,
            "-o", "diaglog-runtime-check", runtimeExampleClass)
    }
}
tasks.register<Exec>("nativeRuntimeTest") {
    group = "verification"
    description = "Runs the native consumer with strict reachability diagnostics."
    dependsOn(compileNativeRuntime)
    doFirst {
        val windows = System.getProperty("os.name").startsWith("Windows")
        val file = if (windows) "diaglog-runtime-check.exe" else "diaglog-runtime-check"
        executable = nativeRuntimeDirectory.get().file(file).asFile.path
        args("-XX:MissingRegistrationReportingMode=Exit")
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

val verifyDocumentationSnippets = tasks.register("verifyDocumentationSnippets") {
    group = "verification"
    description = "Verifies visible documentation snippets against executable example source regions."
    val documentation = fileTree("docs") { include("**/*.md") }
    val examples = files(
        fileTree("examples") { include("*/src/**/*.java") },
        fileTree("src/examples/java") { include("**/*.java") },
        fileTree("inspection/src/test/java") { include("**/NativeInspectionExample.java", "**/ScopeProfilingExample.java") },
        fileTree("docs/examples") { include("*.sql") }
    )
    inputs.files(documentation)
    inputs.files(examples)

    doLast {
        val marker = Regex("""<!--\s*snippet:\s*path=(\S+)\s+region=([A-Za-z0-9_.-]+)\s*-->""")
        var verified = 0
        documentation.files.sortedBy { it.path }.forEach { documentationFile ->
            val lines = documentationFile.readLines(StandardCharsets.UTF_8)
            lines.forEachIndexed { index, line ->
                val match = marker.matchEntire(line.trim()) ?: return@forEachIndexed
                val source = projectDir.resolve(match.groupValues[1]).canonicalFile
                require(source.toPath().startsWith(projectDir.canonicalFile.toPath()) && source.isFile) {
                    "invalid documentation snippet source $source"
                }
                val sourceLines = source.readLines(StandardCharsets.UTF_8)
                val commentPrefix = if (source.extension == "sql") "--" else "//"
                val start = sourceLines.indexOfFirst {
                    it.trim() == "$commentPrefix @start region=\"${match.groupValues[2]}\""
                }
                require(start >= 0) { "missing snippet region '${match.groupValues[2]}' in $source" }
                val end = (start + 1 until sourceLines.size).firstOrNull {
                    sourceLines[it].trim() == "$commentPrefix @end"
                } ?: error("unterminated snippet region '${match.groupValues[2]}' in $source")
                require(index + 1 < lines.size && lines[index + 1].trim().startsWith("```")) {
                    "snippet marker must be followed by a fenced block"
                }
                val fenceEnd = (index + 2 until lines.size).firstOrNull { lines[it].trim() == "```" }
                    ?: error("unterminated documentation snippet fence")
                val displayed = lines.subList(index + 2, fenceEnd).joinToString("\n")
                val expected = sourceLines.subList(start + 1, end).joinToString("\n")
                require(displayed == expected) {
                    "documentation snippet '${match.groupValues[2]}' differs from $source"
                }
                verified++
            }
        }
        require(verified > 0) { "no mechanically linked documentation snippet was found" }
    }
}

val verifyAgentSkillReferences = tasks.register("verifyAgentSkillReferences") {
    group = "verification"
    description = "Checks that the installed agent skills can read their packaged references."
    val plugin = layout.projectDirectory.dir("plugins/diaglog")
    val documents = fileTree(plugin) {
        include("README.md", "skills/**/*.md", "commands/*.md")
    }
    inputs.files(documents)
    doLast {
        val packageRoot = plugin.asFile.canonicalFile.toPath()
        val markdownLink = Regex("""\]\(([^\s)]+)\)""")
        for (document in documents) {
            for (link in markdownLink.findAll(document.readText(StandardCharsets.UTF_8))) {
                val target = link.groupValues[1].substringBefore('#')
                if (target.isEmpty()) continue
                require(!target.contains("://") && !File(target).isAbsolute) {
                    "${document.name} must link to a packaged reference: $target"
                }
                val resolved = document.parentFile.resolve(target).canonicalFile
                require(resolved.toPath().startsWith(packageRoot) && resolved.exists()) {
                    "${document.name} links to a missing or external reference: $target"
                }
            }
        }
    }
}

tasks.named("check") {
    dependsOn(runDiagLogExample, verifyRuntimeExample, verifyAttributionAndRetentionExamples)
    dependsOn(verifyDocumentationSnippets, verifyAgentSkillReferences)
}

val providerModules = listOf("jul", "logback", "log4j2", "jcl", "tinylog", "slf4j").map { project(":diaglog-provider-$it") }
val publishedLibraries = listOf(project(":diaglog-api"), project(":diaglog-runtime")) + providerModules
tasks.register("stageMavenPublications") {
    group = "publishing"
    description = "Stages the DiagLog libraries, sources and JavaDoc in build/maven-staging."
    dependsOn(publishedLibraries.map { "${it.path}:publishLibraryPublicationToStagingRepository" })
}
val includeDesktopCoverage = providers.gradleProperty("diaglog.desktopCoverage").map(String::toBoolean).orElse(false)
val externalCoverage = providers.gradleProperty("diaglog.additionalCoverage")
    .map { it.split(File.pathSeparator).filter(String::isNotBlank).map(rootProject::file) }
    .orElse(emptyList())
val instrumentedExamples = listOf(runDiagLogExample, verifyRuntimeExample, verifyAttributionAndRetentionExamples)
val jacocoCombinedCoverage = tasks.register<JacocoReport>("jacocoCombinedCoverage") {
    group = "verification"
    description = "Measures JVM coverage from unit, component, provider contract and launcher tests, examples and selected optional runs."
    dependsOn(instrumentedExamples)
    executionData(*instrumentedExamples.map { it.get() }.toTypedArray())
    for (module in listOf(rootProject) + subprojects.filter { it.name != "performance" }) {
        val suites = module.tasks.withType<Test>().matching { suite ->
            suite.name in setOf("test", "providerTest") || suite.name == "desktopTest" && includeDesktopCoverage.get()
        }
        dependsOn(suites)
        executionData.from(providers.provider {
            suites.mapNotNull { it.extensions.findByType<JacocoTaskExtension>()?.destinationFile }
        })
        classDirectories.from(module.layout.buildDirectory.dir("classes/java/main"))
        sourceDirectories.from(module.file("src/main/java"))
    }
    reports.xml.required.set(true)
}
tasks.named("check") {
    dependsOn(jacocoCombinedCoverage)
}

val additionalCoverage = externalCoverage.get().isNotEmpty()
val coverageAreas = linkedMapOf(
    "API and runtime" to "",
    "JUL provider" to "/jul",
    "Logback provider" to "/logback",
    "Log4j 2 provider" to "/log4j2",
    "Apache Commons Logging provider" to "/jcl",
    "TinyLog provider" to "/tinylog",
    "SLF4J provider" to "/slf4j",
    "Inspection" to "/inspection",
    "CLI" to "/cli",
    "Desktop viewer" to "/viewer"
)
extra["coverageReviewTask"] = jacocoCombinedCoverage.name
extra["coverageReviewAdditionalEvidence"] = includeDesktopCoverage.get()
extra["coverageReviewGroups"] = coverageAreas.mapValues { (_, suffix) -> setOf("com/twopiexpressions/diaglog$suffix") }
extra["coverageReviewImportedRecordings"] = externalCoverage
extra["coverageReviewSuites"] = linkedMapOf(
    "Unit tests" to listOf("local API, runtime, inspection and launcher behavior in the module `test` tasks"),
    "Component tests" to listOf("headless runtime, inspection, CLI and viewer paths in the module `test` tasks"),
    "Provider contract tests" to providerModules.map { "`${it.path}:providerTest`" },
    "Executable examples" to instrumentedExamples.map { "`:${it.name}`" },
    "System/end-to-end tests" to buildList {
        add("CLI launcher exit statuses and streams in separate JVMs (`:cli:processTest`)")
        if (includeDesktopCoverage.get()) add("JavaFX desktop interaction (`:viewer:desktopTest`)")
    }
)
extra["coverageReviewExclusions"] = buildList {
    if (!includeDesktopCoverage.get()) add("JavaFX desktop interaction, available with `-Pdiaglog.desktopCoverage=true`.")
    if (!additionalCoverage) add("Additional component and system test recordings.")
    add("Standalone DuckDB examples (`:verifySqlExamples`), native executable tests and performance benchmarks.")
}
val coverageLedger = layout.projectDirectory.file("docs/contributors/coverage-gaps.md")
extra["coverageReviewLedger"] = coverageLedger
apply(from = file("../gradle-java-conventions/coverage-review.gradle.kts"))

val verifyProviderPublications = tasks.register("verifyProviderPublications") {
    group = "verification"
    description = "Checks published dependency isolation, Java release and JavaDoc classifiers."
    val compileDependencies = mapOf(
        ":diaglog-api" to emptySet(),
        ":diaglog-runtime" to emptySet(),
        ":diaglog-provider-jul" to setOf("com.2pi-expressions:diaglog-api"),
        ":diaglog-provider-logback" to setOf("com.2pi-expressions:diaglog-api", "ch.qos.logback:logback-classic"),
        ":diaglog-provider-log4j2" to setOf("com.2pi-expressions:diaglog-api", "org.apache.logging.log4j:log4j-core"),
        ":diaglog-provider-jcl" to setOf("com.2pi-expressions:diaglog-api", "commons-logging:commons-logging"),
        ":diaglog-provider-tinylog" to setOf("com.2pi-expressions:diaglog-api", "org.tinylog:tinylog-impl"),
        ":diaglog-provider-slf4j" to setOf("com.2pi-expressions:diaglog-api", "org.slf4j:slf4j-api")
    )
    val runtimeDependencies = compileDependencies + mapOf(
        ":diaglog-runtime" to setOf("com.2pi-expressions:diaglog-api")
    )
    val contractAnnotations = setOf(
        "com.google.errorprone:error_prone_annotations", "org.jspecify:jspecify",
        "com.github.spotbugs:spotbugs-annotations"
    )
    val poms = compileDependencies.keys.associateWith { project(it).layout.buildDirectory.file("publications/library/pom-default.xml") }
    val moduleMetadata = compileDependencies.keys.associateWith {
        project(it).layout.buildDirectory.file("publications/library/module.json")
    }
    for (projectPath in compileDependencies.keys) {
        dependsOn("$projectPath:generatePomFileForLibraryPublication", "$projectPath:generateMetadataFileForLibraryPublication")
    }
    val providerGroups = setOf("ch.qos.logback", "org.apache.logging.log4j", "commons-logging", "org.tinylog", "org.slf4j")
    // The API, the runtime and the JUL module must reach no logging library at all; Logback brings SLF4J with it.
    val requiredProviderGroups = mapOf(
        ":diaglog-provider-logback" to setOf("ch.qos.logback", "org.slf4j"),
        ":diaglog-provider-log4j2" to setOf("org.apache.logging.log4j"),
        ":diaglog-provider-jcl" to setOf("commons-logging"),
        ":diaglog-provider-tinylog" to setOf("org.tinylog"),
        ":diaglog-provider-slf4j" to setOf("org.slf4j")
    )
    val runtimeGraphs = compileDependencies.keys.associateWith {
        project(it).configurations.getByName("runtimeClasspath").incoming.resolutionResult.rootComponent
    }
    val consumerCompile = configurations.getByName(examplesSourceSet.compileClasspathConfigurationName)
    val consumerRuntime = configurations.getByName(examplesSourceSet.runtimeClasspathConfigurationName)
    val providerProjects = providerModules.map { it.path }.toSet()
    val toolRuntime = listOf(":inspection", ":cli", ":viewer").associateWith {
        project(it).configurations.getByName("runtimeClasspath")
    }
    val javadocArchives = publishedLibraries.associate { library ->
        library.path to library.tasks.named<Jar>("javadocJar").flatMap { it.archiveFile }
    }
    inputs.files(poms.values, moduleMetadata.values, javadocArchives.values)
    doLast {
        val dependency = Regex(
            """(?s)<dependency>\s*<groupId>([^<]+)</groupId>\s*<artifactId>([^<]+)</artifactId>[^<]*(?:<(?!/dependency>)[^<]*)*?<scope>([^<]+)</scope>"""
        )
        for ((module, pom) in poms) {
            val publishedCompile = compileDependencies.getValue(module) + contractAnnotations
            val publishedRuntime = runtimeDependencies.getValue(module)
            val contents = pom.get().asFile.readText()
            val scopes = dependency.findAll(contents).associate { "${it.groupValues[1]}:${it.groupValues[2]}" to it.groupValues[3] }
            val expectedScopes = (publishedRuntime - publishedCompile).associateWith { "runtime" } +
                publishedCompile.associateWith { "compile" }
            require(scopes == expectedScopes) { "Unexpected POM dependency scopes for $module: $scopes" }

            val metadata = JsonSlurper().parse(moduleMetadata.getValue(module).get().asFile) as Map<*, *>
            val variants = (metadata["variants"] as List<*>).filterIsInstance<Map<*, *>>()
            fun dependenciesFor(name: String): Set<String> {
                val variant = variants.single { it["name"] == name }
                val attributes = variant["attributes"] as Map<*, *>
                require(attributes["org.gradle.jvm.version"] == userJavaRelease) {
                    "$module $name must advertise Java $userJavaRelease"
                }
                return (variant["dependencies"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()
                    .map { "${it["group"]}:${it["module"]}" }.toSet()
            }
            require(dependenciesFor("apiElements") == publishedCompile) {
                "Unexpected published compile dependencies for $module"
            }
            require(dependenciesFor("runtimeElements") == publishedRuntime) {
                "Unexpected published runtime dependencies for $module"
            }

            val javadoc = javadocArchives.getValue(module).get().asFile
            val documentation = variants.single { it["name"] == "javadocElements" }
            val files = (documentation["files"] as List<*>).filterIsInstance<Map<*, *>>()
            require(files.single()["name"] == javadoc.name) {
                "$module must publish its versioned JavaDoc classifier"
            }
            ZipFile(javadoc).use { archive ->
                require(archive.getEntry("index.html") != null) { "$module JavaDoc must include a local index" }
            }
        }

        fun projectDependencies(configuration: Configuration): Set<String> =
            configuration.incoming.resolutionResult.allComponents.mapNotNull {
                (it.id as? ProjectComponentIdentifier)?.projectPath
            }.toSet() - ":"

        require(projectDependencies(consumerCompile) == setOf(":diaglog-api", ":diaglog-provider-slf4j")) {
            "The runnable tutorial must compile only against the DiagLog API and the destination it selects"
        }
        require(
            projectDependencies(consumerRuntime) == setOf(":diaglog-api", ":diaglog-runtime", ":diaglog-provider-slf4j")
        ) {
            "The runnable tutorial must discover the separate runtime during execution"
        }
        for ((module, configuration) in toolRuntime) {
            require(projectDependencies(configuration).intersect(providerProjects + ":diaglog-runtime").isEmpty()) {
                "$module picked up a provider adapter or the service runtime"
            }
        }
        for ((module, root) in runtimeGraphs) {
            val actualGroups = mutableSetOf<String>()
            val seen = mutableSetOf<ComponentIdentifier>()
            val pending = ArrayDeque<ResolvedComponentResult>().apply { add(root.get()) }
            while (pending.isNotEmpty()) {
                val component = pending.removeFirst()
                if (!seen.add(component.id)) continue
                val external = component.id as? ModuleComponentIdentifier
                if (external != null && external.group in providerGroups) actualGroups.add(external.group)
                for (dependency in component.dependencies) {
                    require(dependency is ResolvedDependencyResult) { "Unresolved production dependency for $module" }
                    pending.add(dependency.selected)
                }
            }
            require(actualGroups == requiredProviderGroups[module].orEmpty()) {
                "Unexpected provider families in the production runtime graph for $module: $actualGroups"
            }
        }
    }
}
tasks.named("check") {
    dependsOn(verifyProviderPublications)
}

apply(from = "examples/recordings.gradle.kts")

val publicationDescriptions = mapOf(
    ":diaglog-api" to "Java API for operation scopes, diagnostic context, and deferred logging.",
    ":diaglog-runtime" to "Buffers scope history and delivers it when a DiagLog activation occurs.",
    ":diaglog-provider-jul" to "Delivers DiagLog events to java.util.logging.",
    ":diaglog-provider-logback" to "Delivers DiagLog events to Logback.",
    ":diaglog-provider-log4j2" to "Delivers DiagLog events to Log4j 2.",
    ":diaglog-provider-jcl" to "Delivers DiagLog events to Apache Commons Logging.",
    ":diaglog-provider-slf4j" to "Delivers DiagLog events through the application's SLF4J backend.",
    ":diaglog-provider-tinylog" to "Delivers DiagLog events to tinylog."
)

allprojects {
    pluginManager.withPlugin("maven-publish") {
        extensions.configure<PublishingExtension> {
            publications.withType<MavenPublication>().configureEach {
                pom {
                    name.set(artifactId)
                    description.set(publicationDescriptions.getValue(project.path))
                    url.set("https://github.com/2pi-expressions/diaglog")
                    developers {
                        developer {
                            id.set("authors")
                            name.set("The DiagLog Authors")
                        }
                    }
                    scm {
                        url.set("https://github.com/2pi-expressions/diaglog")
                        connection.set("scm:git:https://github.com/2pi-expressions/diaglog.git")
                    }
                }
            }
        }
    }
}
