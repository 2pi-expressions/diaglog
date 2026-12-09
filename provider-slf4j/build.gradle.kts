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
    api("org.slf4j:slf4j-api:2.0.20")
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
dependencies {
    // The delivery tests write through a real SLF4J binding and inspect what its appender receives.
    add("providerTestImplementation", "ch.qos.logback:logback-classic:1.6.8")
}
