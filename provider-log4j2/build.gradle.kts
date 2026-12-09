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

dependencies {
    api("org.apache.logging.log4j:log4j-core:2.26.1")
}

apply(from = rootProject.file("provider-qualification.gradle.kts"))
dependencies {
    add("providerTestRuntimeOnly", "org.apache.logging.log4j:log4j-slf4j2-impl:2.26.1")
}
