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
    implementation(project(":diaglog-api"))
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


// This publication has no public Java types. The shared private-surface JavaDoc gate still checks every member.
tasks.named("javadoc") {
    enabled = false
}
tasks.named<Jar>("javadocJar") {
    from("src/main/javadoc")
}
