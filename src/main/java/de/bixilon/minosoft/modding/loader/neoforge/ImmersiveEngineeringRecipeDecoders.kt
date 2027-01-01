/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.recipes.ExternalRecipeDecoders
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.processing.RecipeGroup
import java.math.BigDecimal
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** Original 11.7.0-184 descriptions. Activation and local gameplay authority remain separate gates. */
class ImmersiveEngineeringRecipeDecoders @JvmOverloads constructor(private val catalog: RemoteRegistryCatalog,private val joulesPerFlux: BigDecimal?,
    private val declarations: ImmersiveEngineeringRecipeDeclarations? = null,
    private val sessionDeclarations: ((PlaySession)->ImmersiveEngineeringRecipeDeclarations?)? = null,
    private val sessionJoulesPerFlux: ((PlaySession)->BigDecimal)? = null) {
    constructor(catalog: RemoteRegistryCatalog,joulesPerFlux: BigDecimal,declarations: ImmersiveEngineeringCraftingDeclarations?) :
        this(catalog,joulesPerFlux,declarations as ImmersiveEngineeringRecipeDeclarations?)
    constructor(catalog: RemoteRegistryCatalog,configurations: MekanismEnergyConversionConfigurations,
        sessionDeclarations: ((PlaySession)->ImmersiveEngineeringRecipeDeclarations?)? = null) :
        this(catalog,null,null,sessionDeclarations,configurations::joulesPerFlux)
    private val resources=catalog.registries.mapValues { (_,entries) -> entries.entries.associate { it.value to ResourceLocation.of(it.key) } }
    init {
        require(catalog.minecraft=="1.20.4" && catalog.loader=="neoforge" && catalog.loaderVersion=="20.4.253" && catalog.mods["immersiveengineering"]=="11.7.0-184")
        require(joulesPerFlux!=null || sessionJoulesPerFlux!=null) { "A static or synchronized energy conversion is required." }
        if(joulesPerFlux!=null) require(joulesPerFlux.signum()>0 && joulesPerFlux.scale() in 0..8 && joulesPerFlux.precision()<=32)
    }
    fun register(owner: String): AutoCloseable = ExternalRecipeDecoders.registry.registerNamed(owner) { type,id,buffer ->
        val declarations=sessionDeclarations?.invoke(buffer.session) ?: this.declarations
        val restore=declarations?.contains(id,type)==true
        if(type.namespace!="immersiveengineering" && !restore) null else {
            require(buffer.session.version.name=="1.20.4")
            val ids=buffer.session.registries.remoteRegistryIds
            require(ids==null || ids.sourceFingerprint==catalog.fingerprint)
            val rate=sessionJoulesPerFlux?.invoke(buffer.session) ?: requireNotNull(joulesPerFlux)
            val start=buffer.offset
            val recipe=Decoder(ImmersiveEngineeringRecipeWire(buffer,catalog,ids?.resources ?: resources,rate)).decode(type)
            if(restore) {
                if(declarations.requiresWireValidation) {
                    val end=buffer.offset;require(end-start in 0..16*1024*1024)
                    buffer.offset=start
                    declarations.validateWire(requireNotNull(id),type,buffer.readByteArray(end-start))
                }
                declarations.restore(requireNotNull(id),type,recipe)
            } else recipe
        }
    }
    private class Decoder(private val wire: ImmersiveEngineeringRecipeWire) {
        private var nodes=0
        private val processes=ImmersiveEngineeringProcessRecipes(wire)
        private val environment=ImmersiveEngineeringEnvironmentRecipes(wire)
        private val crafting=ImmersiveEngineeringCraftingRecipes(wire)
        fun decode(type: ResourceLocation,depth: Int = 0): Recipe {
            require(depth<=16 && ++nodes<=65_536) { "Nested recipe description exceeds its budget." }
            if(type.namespace=="minecraft") return when(type.path) {
                "crafting_shaped" -> wire.shaped();"crafting_shapeless" -> wire.shapeless()
                else -> throw IllegalArgumentException("Unsupported nested vanilla recipe $type")
            }
            require(type.namespace=="immersiveengineering") { "Unsupported nested recipe namespace: $type" }
            processes.decode(type)?.let { return it }
            environment.decode(type)?.let { return it }
            crafting.decode(type) { decode(it,depth+1) }?.let { return it }
            require(type.path=="generated_list") { "Unsupported IE recipe serializer: $type" }
            val count=wire.count(8192);val childType=wire.registered("minecraft:recipe_serializer")
            require(childType in GENERATORS.values) { "Unsupported generated recipe child serializer: $childType" }
            val children=List(count) { decode(childType,depth+1) };val generator=wire.id()
            require(GENERATORS[generator]==childType) { "Generated recipe identity and serializer disagree." }
            return RecipeGroup(type,generator,children)
        }
        companion object {
            private val GENERATORS=mapOf("arc_recycling_list" to "arc_furnace","mixer_potion_list" to "mixer","potion_bottling_list" to "bottling_machine")
                .mapKeys { ResourceLocation.of("immersiveengineering:${it.key}") }.mapValues { ResourceLocation.of("immersiveengineering:${it.value}") }
        }
    }
}
