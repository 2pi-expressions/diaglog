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
    api("org.tinylog:tinylog-impl:2.7.0")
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
