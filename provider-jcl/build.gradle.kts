// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

import com.twopiexpressions.humanizer.java.gradle.TwoPiHumanizerExtension

plugins {
    id("com.2pi-expressions.humanizer.java")
    id("com.2pi-expressions.java-quality")
    `maven-publish`
}

extensions.configure<TwoPiHumanizerExtension> {
    configFile.set(rootProject.layout.projectDirectory.file("../java-quality-gates/config/humanizer.yml"))
}

dependencies {
    api(project(":diaglog-api"))
    api("commons-logging:commons-logging:1.3.5")
}

dependencyLocking {
    lockAllConfigurations()
}

publishing {
    publications.create<MavenPublication>("library") {
        from(components["java"])
        versionMapping {
            usage("java-api") { fromResolutionOf("compileClasspath") }
            usage("java-runtime") { fromResolutionOf("runtimeClasspath") }
        }
    }
}

apply(from = rootProject.file("provider-qualification.gradle.kts"))

testing.suites.named<JvmTestSuite>("providerTest") {
    sources.java.srcDir(rootProject.file("provider-jul/src/providerTest/java"))
    sources.java.exclude("**/JulProviderTest.java")
    dependencies {
        implementation(project(":diaglog-provider-jul"))
        runtimeOnly("org.slf4j:slf4j-jdk14:2.0.20")
    }
}
