/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.debug.DebugJson
import de.bixilon.minosoft.debug.DebugOperationResult
import de.bixilon.minosoft.debug.ModDebugProvider
import de.bixilon.minosoft.debug.ModDebugRegistrar
import de.bixilon.minosoft.modding.loader.ModOptions
import java.util.concurrent.CompletableFuture

class NeoForgeDiagnosticDebugProvider(
    private val packId: String,
    private val registryFingerprint: String,
    private val handshake: NeoForgeHandshake,
    private val machines: NeoForgeMachineAdapter?,
    private val modId: String = "mekanism",
    private val version: String = "10.5.20",
    private val release: String? = "10.5.20.41",
    private val adapterId: String = NeoForgePackLoader.ADAPTER_ID,
    private val artifactSha: String = NeoForgePackLoader.ARTIFACT_SHA256,
) : ModDebugProvider {
    override fun modId() = modId
    override fun providerVersion() = "neoforge-adapter-v1"

    override fun register(registrar: ModDebugRegistrar) {
        registrar.operation("summary") { _, _ ->
            val result = DebugJson.MAPPER.createObjectNode().put("id", modId).put("version", version)
                .put("release", release).put("pack", packId).put("adapterId", adapterId)
                .put("status", "partial").put("trajectory", ModOptions.trajectory).put("generation", ModOptions.hotReloadGeneration)
                .put("artifactSha256", artifactSha).put("registryFingerprint", registryFingerprint)
            machines?.let { result.set<com.fasterxml.jackson.databind.JsonNode>("machine", DebugJson.MAPPER.valueToTree(it.snapshot())) }
            val sessions = result.putArray("sessions")
            for (snapshot in handshake.snapshot()) sessions.addObject()
                .put("negotiated", snapshot.negotiated).put("mappedStates", snapshot.mappedStates)
                .put("registries", snapshot.registries).put("configs", snapshot.configs)
                .put("securityOwners", snapshot.securityOwners).put("failure", snapshot.failure)
            CompletableFuture.completedFuture(DebugOperationResult.json(result))
        }
    }
}
