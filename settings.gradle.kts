// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

pluginManagement {
    val siblings = settingsDir.canonicalFile.parentFile
    includeBuild(siblings.resolve("gradle-build-identity"))
    includeBuild(siblings.resolve("code-humanizer-java")) {
        name = "twopi-code-humanizer-java"
    }
    includeBuild(siblings.resolve("gradle-java-conventions")) {
        name = "twopi-gradle-java-conventions"
    }
    repositories {
        gradlePluginPortal()
    }
    plugins {
        id("net.ltgt.errorprone") version "5.2.0"
    }
}

val siblings = settingsDir.canonicalFile.parentFile

includeBuild(siblings.resolve("code-humanizer-java/annotations")) {
    name = "twopi-code-humanizer-java-annotations"
    dependencySubstitution {
        substitute(module("com.2pi-expressions.humanizer:twopi-humanizer-java-annotations"))
            .using(project(":"))
    }
}

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") {
            from(files(siblings.resolve("gradle-java-conventions/gradle/libs.versions.toml")))
        }
    }
}

rootProject.name = "diaglog"

include("inspection")
include("cli")
include("viewer")
include("diaglog-provider-jul")
project(":diaglog-provider-jul").projectDir = file("provider-jul")
include("diaglog-provider-logback")
project(":diaglog-provider-logback").projectDir = file("provider-logback")
include("diaglog-provider-log4j2")
project(":diaglog-provider-log4j2").projectDir = file("provider-log4j2")
include("performance")
include("diaglog-api")
project(":diaglog-api").projectDir = file("api")
include("diaglog-runtime")
project(":diaglog-runtime").projectDir = file("runtime")

include("diaglog-provider-jcl")
project(":diaglog-provider-jcl").projectDir = file("provider-jcl")

include("diaglog-provider-tinylog")
project(":diaglog-provider-tinylog").projectDir = file("provider-tinylog")

include("diaglog-provider-slf4j")
project(":diaglog-provider-slf4j").projectDir = file("provider-slf4j")
