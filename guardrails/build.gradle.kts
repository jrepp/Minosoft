/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

plugins {
    java
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.14.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

/** Runs the same structural rules as the pre-commit hook against the working tree. */
val verifyGuardrails = tasks.register<JavaExec>("verifyGuardrails") {
    group = "verification"
    description = "Checks structural and architectural guardrails against the accepted-debt baseline."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("de.bixilon.minosoft.guardrails.Guardrails")
    workingDir = rootDir
}

tasks.check {
    dependsOn(verifyGuardrails)
}
