/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** What is the same for all supported releases of Mekanism: models, block data, tool modes and machine screens. */
internal class MekanismSupport(private val scope: ModRegistrationScope, private val owner: String, private val target: NeoForgePackPreflight.Target) {
    private val generators = "mekanismgenerators" in target.catalog.mods
    private val fuels = generators && target.release == NeoForgeRelease.V21_1

    /** Data maps that the server should send */
    val knownDataMaps: Set<ResourceLocation> = if (fuels) setOf(Mekanism21Fuels.MAP) else emptySet()
    private val security = scope.own(MekanismSecurityConfigurations())
    private val cubeTiers = scope.own(MekanismEnergyCubeConfigurations())
    private val chemicalTiers = scope.own(MekanismChemicalTankConfigurations())
    private val fluidTiers = scope.own(MekanismFluidTankConfigurations())
    private val wind = scope.own(MekanismWindConfigurations())
    private val bio = scope.own(MekanismBioGeneratorConfigurations())
    private val gas = scope.own(MekanismGasGeneratorConfigurations())
    private val heat = scope.own(MekanismHeatConfigurations())
    private val solar = scope.own(MekanismGeneratorConfigurations())

    /** Before the content is registered */
    fun registerModels() {
        val robitSkins = scope.own(MekanismRobitSkins.prepare(target.sources.single { it.artifact.mods.single().id == "mekanism" }.path))
        scope.own(robitSkins.register(owner))
        scope.own(MekanismRobitModels.register(owner, robitSkins))
        scope.own(MekanismQIOModels.register(owner))
        scope.own(NeoForgeObjModels.register(owner))
        scope.own(MekanismTransmitterModels.register(owner))
        scope.own(MekanismTransmitterStates.register(owner))
        scope.own(NeoForgeElementLighting.register(owner))
        scope.own(NeoForgeCompositeModels.register(owner))
        // Pinned Meka-Tool declarations use enum-style names rather than the source loader's serialized hand names.
        scope.own(NeoForgeItemViews.register(owner, setOf(ResourceLocation.of("mekanism:models/item/meka_tool.json"))))
        scope.own(NeoForgeFluidContainerModels.register(owner) { fluid ->
            if (fluid.substringBefore(':') in target.catalog.mods) MekanismFluidMaterials.all[fluid] ?: ImmersiveEngineeringFluidMaterials.all[fluid] else null
        })
    }

    /** After the content is registered */
    fun registerBlocks() {
        scope.own(MekanismEnergyCubeModels.register(owner, cubeTiers::capacityOrNull))
        scope.own(MekanismGearModels.register(owner))
        scope.own(MekanismGlassGearModels.register(owner))
        scope.own(MekanismDisassemblerModels.register(owner))
        scope.own(MekanismEnergyCubeWorldModels.register(owner))
        scope.own(MekanismProcessorBlockEntity.register(owner))
        scope.own(MekanismBoundingBlockEntity.register(owner))
        scope.own(MekanismCableModels.register(owner))
        if (generators) scope.own(MekanismWindWorldModels.register(owner))
        scope.own(MekanismTileUpdates.register(owner))
        scope.own(MekanismFluidTankModels.register(owner, fluidTiers::capacityOrNull))
        scope.own(MekanismFluidTankWorldModels.register(owner))
        if (generators) scope.own(MekanismWindItemModels.register(owner, solar::windAllowed))
    }

    fun accept(session: PlaySession, config: NeoForgeConfigPayload) {
        security.accept(session, config)
        if (generators) {
            solar.accept(session, config)
            heat.accept(session, config)
            gas.accept(session, config)
            bio.accept(session, config)
            wind.accept(session, config)
        }
        chemicalTiers.accept(session, config)
        fluidTiers.accept(session, config)
        cubeTiers.accept(session, config)
    }

    /** After the handshake is registered */
    fun registerControls(handshake: NeoForgeHandshake): NeoForgeMachineAdapter {
        if (fuels) scope.own(Mekanism21Fuels.register(owner, gas::accept))
        for (tool in MekanismItemModes.of(target.release)) scope.own(tool.register(owner) { session ->
            handshake.snapshot(session)?.let { it.negotiated && it.mappedStates > 0 && it.failure == null } == true
        })
        val limits = NeoForgeMachineAdapter.GeneratorLimits(solar::solarCapacity, heat::limits, solar::advancedSolarCapacity, bio::limits, gas::limits, wind::limits)
        val machines = NeoForgeMachineAdapter(target.catalog, limits, security::enabled)
        scope.own(machines.register(owner, cubeTiers::tier, fluidTiers::capacity, chemicalTiers::capacity))
        return machines
    }
}
