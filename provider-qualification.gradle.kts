// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.plugins.jvm.JvmTestSuite
import org.gradle.testing.base.TestingExtension
import org.gradle.testing.jacoco.tasks.JacocoReport

val providerTest = extensions.getByType<TestingExtension>().suites.register<JvmTestSuite>("providerTest") {
    val java = project.extensions.getByType<JavaPluginExtension>()
    useJUnitJupiter("6.1.3")
    sources.java.srcDirs(
        rootProject.file("src/providerSupport/java"),
        rootProject.file("src/providerContract/java")
    )
    dependencies {
        implementation(project())
        implementation(project(":diaglog-api"))
        runtimeOnly(project(":diaglog-runtime"))
        // The shared contract delivers DiagLog's records through SLF4J into the provider under test.
        implementation(project(":diaglog-provider-slf4j"))
        implementation("org.slf4j:slf4j-api:2.0.20")
        implementation("org.jspecify:jspecify:1.0.0")
        compileOnly("com.github.spotbugs:spotbugs-annotations:4.10.5")
    }
    targets.configureEach {
        testTask.configure {
            javaLauncher.set(project.extensions.getByType<JavaToolchainService>().launcherFor(java.toolchain))
            maxHeapSize = "128m"
        }
    }
}
tasks.named("check") {
    dependsOn(providerTest)
}
val providerCoverage = tasks.register<JacocoReport>("jacocoProviderReport") {
    description = "Measures coverage from this provider's isolated contract tests."
    dependsOn(providerTest)
    executionData(tasks.named<Test>("providerTest").get())
    sourceSets(extensionsForSourceSets().getByName("main"))
    reports.xml.required.set(true)
}
extra["coverageReviewTask"] = providerCoverage.name
extra["coverageReviewGaps"] = false
extra["coverageReviewSuites"] = mapOf("Provider contract tests" to listOf("`$path:providerTest` in an isolated JVM"))
extra["coverageReviewExclusions"] = listOf("Other providers, general JVM tests, executable examples, desktop and native runs.")
apply(from = rootProject.file("../gradle-java-conventions/coverage-review.gradle.kts"))

fun extensionsForSourceSets() = project.extensions.getByType<SourceSetContainer>()
