/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

plugins {
    id("net.neoforged.gradle.userdev") version "7.1.39"
}

group = "de.bixilon.minosoft"
version = "0.1.0"

base {
    archivesName.set("minosoft-reference-neoforge-1.20.4")
}

repositories {
    mavenCentral()
    maven("https://maven.neoforged.net/releases/")
}

dependencies {
    implementation("net.neoforged:neoforge:20.4.253")
}

val referenceBinaryApi by configurations.creating {
    isCanBeConsumed = false
    extendsFrom(configurations.compileOnly.get())
}
dependencies {
    referenceBinaryApi("net.neoforged:neoforge:20.4.253:universal") { isTransitive = false }
}

// The exporter uses public vanilla methods and NeoForge event APIs only. Compile
// against renamed upstream bytecode plus NeoForge's published binary API; there
// is no reason to decompile/recompile the game to build this reference helper.
// Own Java sources retain the repository's Java 25, lint and warning gates.
afterEvaluate {
    val runtime = extensions.getByType<net.neoforged.gradle.userdev.runtime.extension.UserDevRuntimeExtension>().definitions.values.single()
    val vanilla = runtime.neoFormRuntimeDefinition.getTask("rename").flatMap { it.output }
    sourceSets.main {
        compileClasspath = files(vanilla, runtime.minecraftDependenciesConfiguration, runtime.additionalUserDevDependencies,
            referenceBinaryApi)
        runtimeClasspath = output + compileClasspath
    }
}

// NeoForm describes the upstream game's Java 17 minimum. This repository runs
// every tool on Java 25, including NeoGradle's external transformation tools.
tasks.withType<net.neoforged.gradle.common.runtime.tasks.DefaultExecute>().configureEach {
    javaVersion.set(JavaLanguageVersion.of(25))
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
}
