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
    val wire: NeoForgeWire,
    val artifacts: Map<String, Artifact>,
) {
    V20_4("1.20.4", "20.4.253", "2", NeoForge20Wire, mapOf(
        "mekanism" to Artifact("10.5.20", NeoForgePackPreflight.ARTIFACT_SHA256),
        "mekanismgenerators" to Artifact("10.5.20", NeoForgePackPreflight.GENERATORS_SHA256),
        "immersiveengineering" to Artifact("11.7.0-184", NeoForgePackPreflight.IMMERSIVE_SHA256),
    )),
    V21_1("1.21.1", "21.1.200", "4", NeoForge21Wire, mapOf(
        "mekanism" to Artifact("10.7.20", "b0d02064d44af822a25df3c95a9bef976ce31594f1cbc030e8e923dbaf544af0"),
    )),
    ;

    data class Artifact(val version: String, val sha256: String)

    companion object {
        fun of(minecraft: String, loader: String): NeoForgeRelease = requireNotNull(entries.find { it.minecraft == minecraft && it.loader == loader }) {
            "Unsupported NeoForge environment: Minecraft $minecraft with NeoForge $loader."
        }
    }
}
