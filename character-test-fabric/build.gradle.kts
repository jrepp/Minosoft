/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */
plugins { id("fabric-loom") version "1.17.17" }
group = "de.bixilon.minosoft"
version = "0.1.0"
base { archivesName.set("minosoft-character-test-fabric-1.20.4") }
loom { accessWidenerPath.set(file("src/main/resources/character-test.accesswidener")) }
repositories { mavenCentral(); maven("https://maven.fabricmc.net/") }
dependencies {
    minecraft("com.mojang:minecraft:1.20.4")
    mappings("net.fabricmc:yarn:1.20.4+build.3:v2")
    modImplementation("net.fabricmc:fabric-loader:0.15.11")
    modImplementation("net.fabricmc.fabric-api:fabric-api:0.97.3+1.20.4")
    testImplementation(platform("org.junit:junit-bom:5.14.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
tasks.test {
    useJUnitPlatform()
    val catalog = providers.environmentVariable("MINOSOFT_CHARACTER_CATALOG")
    inputs.property("characterCatalog", catalog.orElse(""))
    if (catalog.isPresent) inputs.dir(catalog)
}
