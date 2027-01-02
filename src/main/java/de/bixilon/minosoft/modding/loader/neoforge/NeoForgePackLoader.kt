/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation

import de.bixilon.minosoft.assets.ExternalAssetProviders
import de.bixilon.minosoft.modding.loader.external.ExternalModAssetsManager
import de.bixilon.minosoft.debug.ClientDebugChannel
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.api.ModAvailability
import de.bixilon.minosoft.modding.api.ModInventoryEntry
import de.bixilon.minosoft.modding.api.ModPackInventory
import de.bixilon.minosoft.modding.api.ModPackInventorySnapshot
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.modding.runtime.lifecycle.ModActivationSlot
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import java.nio.file.Path

/** Exact Mekanism target; arbitrary NeoForge Java bytecode remains unsupported. */
object NeoForgePackLoader {
    const val ARTIFACT_SHA256 = NeoForgePackPreflight.ARTIFACT_SHA256
    const val ADAPTER_ID = "minosoft:mekanism-10.5.20.41-neoforge-20.4.253"

    private val activations = ModActivationSlot<ModRegistrationScope, Unit>(::ModRegistrationScope)

    fun activate(root: Path): ModRegistrationScope {
        val activation = activations.activate { scope ->
            val target = NeoForgePackPreflight.inspect(root)
            if (target.recovery || target.release != NeoForgeRelease.V20_4) { activateGeneric(scope, target); return@activate }
            val packId = target.packId
            val artifact = target.artifact
            val catalog = target.catalog
            val content = target.content
            val immersive = "immersiveengineering" in catalog.mods

            target.loaderAssets?.let { path ->
                scope.own(ExternalAssetProviders.register("$ADAPTER_ID:loader-assets") { NeoForgeLoaderAssets.manager(path) })
            }
            for (source in target.sources) {
                val id = source.artifact.mods.single().id
                scope.own(ExternalAssetProviders.register("$ADAPTER_ID:$id") { ExternalModAssetsManager(source.path) })
            }
            val robitSkins=scope.own(MekanismRobitSkins.prepare(target.sources.single {it.artifact.mods.single().id=="mekanism"}.path))
            scope.own(robitSkins.register(ADAPTER_ID))
            scope.own(MekanismRobitModels.register(ADAPTER_ID,robitSkins))
            scope.own(MekanismQIOModels.register(ADAPTER_ID))
            scope.own(NeoForgeObjModels.register(ADAPTER_ID))
            scope.own(MekanismTransmitterModels.register(ADAPTER_ID))
            scope.own(MekanismTransmitterStates.register(ADAPTER_ID))
            scope.own(NeoForgeElementLighting.register(ADAPTER_ID))
            scope.own(NeoForgeCompositeModels.register(ADAPTER_ID))
            // Pinned Meka-Tool declarations use enum-style names rather than the source loader's serialized hand names.
            scope.own(NeoForgeItemViews.register(ADAPTER_ID,setOf(ResourceLocation.of("mekanism:models/item/meka_tool.json"))))
            scope.own(NeoForgeFluidContainerModels.register(ADAPTER_ID) { fluid ->
                if(fluid.substringBefore(':') in catalog.mods) MekanismFluidMaterials.all[fluid] ?: ImmersiveEngineeringFluidMaterials.all[fluid] else null
            })
            scope.own(ImmersiveEngineeringSideModels.register(ADAPTER_ID))
            scope.own(ImmersiveEngineeringSplitModels.register(ADAPTER_ID))
            if(catalog.mods.containsKey("immersiveengineering")) {
                scope.own(ImmersiveEngineeringSideBlockEntity.register(ADAPTER_ID))
                scope.own(ImmersiveEngineeringFragmentBlockEntity.register(ADAPTER_ID))
            }
            scope.own(SessionContentBridge.register(ADAPTER_ID, content) { it.version.name == "1.20.4" })
            scope.own(MekanismPlacement.register(ADAPTER_ID, catalog))
            scope.own(NeoForgeCommandArguments.register(ADAPTER_ID))
            scope.own(NeoForgeItemIngredients.register(ADAPTER_ID))
            scope.own(MekanismRecipeDecoders(catalog).register(ADAPTER_ID))
            scope.own(MekanismFoodRecipeSync(catalog).register("$ADAPTER_ID:food"))
            val energyConversions = scope.own(MekanismEnergyConversionConfigurations())
            val declarations = if (immersive) NeoForgeRecipeDeclarationSync(catalog).also { sync ->
                scope.own(sync.register("$ADAPTER_ID:immersive"))
                scope.own(ImmersiveEngineeringIngredients.register("$ADAPTER_ID:immersive"))
                scope.own(ImmersiveEngineeringContainers.register("$ADAPTER_ID:immersive", catalog))
                scope.own(ImmersiveEngineeringRecipeDecoders(catalog, energyConversions) { session ->
                    requireNotNull(sync.declarations(session)) { "The matching reference authority must synchronize IE recipe declarations before recipes." }
                }.register("$ADAPTER_ID:immersive"))
                scope.own(ImmersiveEngineeringStructures(catalog).register("$ADAPTER_ID:immersive"))
            } else null
            val securityConfiguration = scope.own(MekanismSecurityConfigurations())
            val cubeTiers = scope.own(MekanismEnergyCubeConfigurations())
            scope.own(MekanismEnergyCubeModels.register(ADAPTER_ID,cubeTiers::capacityOrNull))
            scope.own(MekanismGearModels.register(ADAPTER_ID))
            scope.own(MekanismGlassGearModels.register(ADAPTER_ID))
            scope.own(MekanismDisassemblerModels.register(ADAPTER_ID))
            scope.own(MekanismEnergyCubeWorldModels.register(ADAPTER_ID))
            scope.own(MekanismProcessorBlockEntity.register(ADAPTER_ID))
            scope.own(MekanismBoundingBlockEntity.register(ADAPTER_ID))
            scope.own(MekanismCableModels.register(ADAPTER_ID))
            if (catalog.mods.containsKey("mekanismgenerators")) scope.own(MekanismWindWorldModels.register(ADAPTER_ID))
            scope.own(MekanismTileUpdates.register(ADAPTER_ID))
            val chemicalTiers = scope.own(MekanismChemicalTankConfigurations())
            val fluidTiers = scope.own(MekanismFluidTankConfigurations())
            scope.own(MekanismFluidTankModels.register(ADAPTER_ID, fluidTiers::capacityOrNull))
            scope.own(MekanismFluidTankWorldModels.register(ADAPTER_ID))
            val windConfigurations = scope.own(MekanismWindConfigurations())
            val bioConfigurations = scope.own(MekanismBioGeneratorConfigurations())
            val gasConfigurations = scope.own(MekanismGasGeneratorConfigurations())
            val heatConfigurations = scope.own(MekanismHeatConfigurations())
            val configurations = scope.own(MekanismGeneratorConfigurations())
            if(catalog.mods.containsKey("mekanismgenerators")) scope.own(MekanismWindItemModels.register(ADAPTER_ID,configurations::windAllowed))
            val handshake = NeoForgeHandshake(catalog, NeoForgeNetworkContract.offer(catalog, referenceDeclarations = declarations != null,referenceFood = true)) { session, config ->
                securityConfiguration.accept(session, config)
                energyConversions.accept(session, config)
                configurations.accept(session, config)
                heatConfigurations.accept(session, config)
                gasConfigurations.accept(session, config)
                bioConfigurations.accept(session, config)
                windConfigurations.accept(session, config)
                chemicalTiers.accept(session, config)
                fluidTiers.accept(session, config)
                cubeTiers.accept(session, config)
            }
            scope.own(handshake.register(ADAPTER_ID))
            for (tool in MekanismItemModes.ALL) scope.own(tool.register(ADAPTER_ID) { session ->
                handshake.snapshot(session)?.let { it.negotiated && it.mappedStates>0 && it.failure==null }==true
            })
            val machines = NeoForgeMachineAdapter(catalog, NeoForgeMachineAdapter.GeneratorLimits(configurations::solarCapacity, heatConfigurations::limits, configurations::advancedSolarCapacity, bioConfigurations::limits, gasConfigurations::limits, windConfigurations::limits), securityConfiguration::enabled)
            scope.own(machines.register(ADAPTER_ID, cubeTiers::tier, fluidTiers::capacity, chemicalTiers::capacity))
            scope.own(ClientDebugChannel.register(NeoForgeDiagnosticDebugProvider(packId, catalog.fingerprint, handshake, machines)))
            scope.own(ModPackInventory.register(ModPackInventorySnapshot(
                packId, if (immersive) "Mekanism and Immersive Engineering reference pack" else "Mekanism reference pack", "NeoForge", catalog.fingerprint,
                target.sources.map { source -> NeoForgePackInventory.entry(source.artifact.mods.single()) },
            )))
            Log.log(LogMessageType.MOD_LOADING, LogLevels.INFO) {
                "NEOFORGE_PACK_ACTIVE pack=$packId adapter=$ADAPTER_ID status=partial blocks=${content.blocks.size} items=${content.items.size} artifact=${artifact.sha256} registry=${catalog.fingerprint}"
            }
        }
        return ModRegistrationScope().apply { own(activation) }
    }

    /** Generic activation for servers hosting our own recovery packs: registers
     *  the exported registry content + jar assets and completes the FML join
     *  with the framework-only contract. No upstream bytecode executes. */
    private fun activateGeneric(scope: ModRegistrationScope, target: NeoForgePackPreflight.Target): ModRegistrationScope {
        val owner = "minosoft:${if (target.recovery) "recovery" else "generic"}-neoforge-${target.release.loader}"
        val catalog = target.catalog
        target.loaderAssets?.let { path ->
            scope.own(ExternalAssetProviders.register("$owner:loader-assets") { NeoForgeLoaderAssets.manager(path) })
        }
        for (source in target.sources) {
            val id = source.artifact.mods.single().id
            scope.own(ExternalAssetProviders.register("$owner:$id") { ExternalModAssetsManager(source.path) })
        }
        if (target.release == NeoForgeRelease.V20_4) scope.own(NeoForgeElementLighting.register(owner))
        scope.own(SessionContentBridge.register(owner, target.content) { it.version.name == target.release.minecraft })
        val handshake = NeoForgeHandshake(catalog, target.channels ?: NeoForgeNetworkContract.offer(catalog), target.release.wire)
        scope.own(handshake.register(owner))
        scope.own(NeoForgeCommandArguments.register(owner))
        val firstSource = target.sources.first()
        val first = firstSource.artifact.mods.single()
        scope.own(ClientDebugChannel.register(NeoForgeDiagnosticDebugProvider(target.packId, catalog.fingerprint, handshake, null,
            modId = first.id, version = first.version, release = null, adapterId = owner, artifactSha = firstSource.artifact.sha256)))
        return scope
    }
}
