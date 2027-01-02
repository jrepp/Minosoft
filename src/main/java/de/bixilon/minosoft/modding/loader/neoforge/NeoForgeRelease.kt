/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

/** A loader version that this client can join, with the exact upstream mods that were checked with it. */
enum class NeoForgeRelease(
    val minecraft: String,
    val loader: String,
    val languageLoader: String,
    /** The jar with the textures and models of the loader itself */
    val assets: Artifact,
    val wire: NeoForgeWire,
    val artifacts: Map<String, Artifact>,
) {
    V20_4("1.20.4", "20.4.253", "2", Artifact("neoforge-20.4.253-universal.jar", "fb939de1e6aa86bba29255a8734380a993e66986bd76aa38a723c0275cb1b975"), NeoForge20Wire, mapOf(
        "mekanism" to Artifact("10.5.20", NeoForgePackPreflight.ARTIFACT_SHA256),
        "mekanismgenerators" to Artifact("10.5.20", NeoForgePackPreflight.GENERATORS_SHA256),
        "immersiveengineering" to Artifact("11.7.0-184", NeoForgePackPreflight.IMMERSIVE_SHA256),
    )),
    V21_1("1.21.1", "21.1.200", "4", Artifact("neoforge-21.1.200-universal.jar", "bad2e2d951a275f1063600b432223d3fb5c18345f6bfde204517b51cb25720da"), NeoForge21Wire, mapOf(
        "mekanism" to Artifact("10.7.20", "b0d02064d44af822a25df3c95a9bef976ce31594f1cbc030e8e923dbaf544af0"),
        "mekanismgenerators" to Artifact("10.7.20", "c9c7700e1ef413bd51748ef418c049133ad8de832e3524e84ca4bb7e077f05d0"),
    )),
    ;

    data class Artifact(val version: String, val sha256: String)

    companion object {
        fun requireSupported(version: String) = require(entries.any { it.minecraft == version }) { "Unsupported protocol for NeoForge mods: $version" }

        fun of(minecraft: String, loader: String): NeoForgeRelease = requireNotNull(entries.find { it.minecraft == minecraft && it.loader == loader }) {
            "Unsupported NeoForge environment: Minecraft $minecraft with NeoForge $loader."
        }
    }
}
