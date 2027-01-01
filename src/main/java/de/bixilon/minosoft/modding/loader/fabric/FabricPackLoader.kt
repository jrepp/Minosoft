/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.assets.model.texture.entity.EntityTextureRuntimeEnvironment
import de.bixilon.minosoft.debug.ClientDebugChannel
import de.bixilon.minosoft.modding.api.ModPackInventory
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.modding.runtime.lifecycle.ModActivationSlot
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import java.nio.file.Path

data class FabricPackActivation(
    val report: FabricPackReport,
    val scope: FabricRegistrationScope,
) : ContributionPublication.Boundary {
    override fun close() = FabricPackLoader.deactivate(this)
}

object FabricPackLoader {
    private val activations = ModActivationSlot<FabricRegistrationScope, FabricPackActivation>(::FabricRegistrationScope)

    fun activate(root: Path): FabricPackActivation = activations.activate { scope ->
        val preflightStarted = System.nanoTime()
        val report = FabricPackPreflight.inspect(root)
        FabricModDiagnostics.begin(report, System.nanoTime() - preflightStarted)
        report.log()
        require(report.launchable) { "Fabric pack ${report.pack.id} is blocked: ${report.mods.flatMap { it.blockers }.distinct()}" }
        if (report.pack.id == "content_forge_e2") ContentForgeCompatibilityAdapter.verifyActivation(report)

        scope.own(AutoCloseable {
            FabricModDiagnostics.packDeactivated()
            Log.log(LogMessageType.MOD_LOADING, LogLevels.INFO) {
                "FABRIC_PACK_INACTIVE pack=${report.pack.id} mods=${report.mods.joinToString { it.metadata.id }}"
            }
        })
        scope.own(
            EntityTextureRuntimeEnvironment.installLoadedMods(
                report.activatableMods.flatMap { probe -> listOf(probe.metadata) + probe.nestedMods }
                    .map(FabricMetadata::id),
            ),
        )
        for (probe in report.activatableMods) {
            val adapter = requireNotNull(probe.adapter) { "No direct Fabric activation path exists for ${probe.metadata.id}." }
            FabricModDiagnostics.activationStarted(probe)
            val started = System.nanoTime()
            try {
                adapter.activate(probe, scope)
                scope.own(ClientDebugChannel.register(FabricDiagnosticDebugProvider(probe.metadata.id, probe.metadata.version)))
                FabricModDiagnostics.activationCompleted(probe, System.nanoTime() - started)
            } catch (error: Throwable) {
                FabricModDiagnostics.activationFailed(probe, System.nanoTime() - started, error)
                throw error
            }
        }
        scope.own(ModPackInventory.register(FabricPackInventory.snapshot(report)))
        FabricPackActivation(report, scope).also {
            FabricModDiagnostics.packActivated()
            Log.log(LogMessageType.MOD_LOADING, LogLevels.INFO) {
                "FABRIC_PACK_ACTIVE pack=${report.pack.id} mode=${report.activation.name.lowercase()} mods=${report.activatableMods.joinToString { probe -> probe.metadata.id }} blocked=${report.blockedMods.joinToString { probe -> probe.metadata.id }}"
            }
        }
    }.value

    fun deactivate() = activations.closeCurrent()

    internal fun deactivate(expected: FabricPackActivation) {
        val owned = activations.current() ?: return
        if (owned.value === expected) owned.close()
    }

    fun current(): FabricPackActivation? = activations.current()?.value
}
