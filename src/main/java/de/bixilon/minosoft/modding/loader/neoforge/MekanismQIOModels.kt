/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject
import de.bixilon.minosoft.assets.AssetsManager
import de.bixilon.minosoft.data.registries.blocks.properties.BlockProperty
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelPrototype
import de.bixilon.minosoft.gui.rendering.models.block.state.DirectBlockModel
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.BlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SingleBlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SelectedBlockStateApply
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import java.util.WeakHashMap
import java.util.IdentityHashMap

/** Data-based source declarations and QIO visual tags become native whole-model alternatives and material palettes. */
class MekanismQIOModels private constructor() {
    data class Definition(val noData: ResourceLocation,val emitting: ResourceLocation)
    private val documents=WeakHashMap<AssetsManager,MutableMap<ResourceLocation,Definition>>()
    private val palettes=WeakHashMap<PlaySession,List<Int>>()
    private fun palette(session: PlaySession)=synchronized(palettes){palettes[session] ?: MekanismPrimaryColors.defaults}
    private fun register(owner: String): AutoCloseable {
        val scope=ModRegistrationScope()
        try {
            scope.own(AutoCloseable {synchronized(documents){documents.clear()};synchronized(palettes){palettes.clear()}})
            scope.own(BlockModelContributions.registerDocumentNormalizer(owner,ResourceLocation.of("minosoft:qio-data-models")) {version,assets,resource,data ->
                if(data["loader"]!=FORMAT.toString()) {synchronized(documents){documents[assets]?.remove(resource)};data}
                else {
                    NeoForgeRelease.requireSupported(version());val definition=definition(data)
                    synchronized(documents){val map=documents.getOrPut(assets){linkedMapOf()};require(resource in map || map.size<64);map[resource]=definition}
                    data.filterKeys {it !in setOf("loader","no_data","emitting")}+mapOf("parent" to definition.noData.toString())
                }
            })
            for(id in BLOCKS) {
                scope.own(ContentBlockEntities.register(owner,id) {session,position,state ->MekanismQIOBlockEntity(session,position,state){palette(session)}})
                scope.own(BlockModelContributions.register(owner,id) {context,block,original ->
                    val selectedColors=MekanismPrimaryColors.load(context.session.assets);synchronized(palettes){palettes[context.session]=selectedColors}
                    val declarations=synchronized(documents){documents[context.session.assets]?.toMap().orEmpty()}
                    val available=block.states.take(4097).toList();require(available.size<=4096)
                    val cache=IdentityHashMap<BlockStateApply,BlockStateApply>()
                    fun at(position: de.bixilon.minosoft.data.world.positions.BlockPosition)=context.session.world.chunks[position.chunkPosition]?.getBlockEntity(position.inChunkPosition) as? MekanismQIOBlockEntity
                    val states=available.associate {state ->state.properties to original.choose(state.properties)?.let {source ->cache.getOrPut(source) {
                        val declaration=if(source !is SingleBlockStateApply)null else declarations.entries.firstOrNull { (resource,_) ->
                            val model=ResourceLocation.of("${resource.namespace}:"+resource.path.removePrefix("models/").removeSuffix(".json"))
                            context.models.block.loadBlock(model)===source.model
                        }?.value
                        val alternatives=if(declaration==null)listOf(source) else {
                            require(source is SingleBlockStateApply)
                            listOf(declaration.noData,declaration.emitting).map {name ->source.copy(model=requireNotNull(context.models.block.loadBlock(name)))}
                        }
                        val dynamic=alternatives.size>1
                        SelectedBlockStateApply(alternatives,{entity ->if(dynamic && (entity as? MekanismQIOBlockEntity)?.visuals()?.emitting==true)1 else 0},
                            {position ->if(dynamic && at(position)?.visuals()?.emitting==true)1 else 0})
                    }}}
                    object : DirectBlockModel {
                        override fun choose(properties: Map<BlockProperty<*>,Any>,unconditional: Boolean)=states[properties]
                        override fun load(textures: TextureManager): BlockModelPrototype {cache.values.forEach {it.load(textures)};return BlockModelPrototype(this)}
                    }
                })
            }
            return scope
        } catch(failure: Throwable){try{scope.close()}catch(cleanup:Throwable){failure.addSuppressed(cleanup)};throw failure}
    }
    companion object {
        val FORMAT=ResourceLocation.of("mekanism:data_based")
        val BLOCKS=listOf("qio_drive_array","qio_dashboard","qio_importer","qio_exporter","qio_redstone_adapter").map {ResourceLocation.of("mekanism:$it")}
        fun register(owner: String)=MekanismQIOModels().register(owner)
        fun definition(data: JsonObject): Definition {
            require(data.size<=32 && data["loader"]==FORMAT.toString() && data.keys.all {it in setOf("loader","no_data","emitting","parent","display","textures","gui_light","ambientocclusion","credit","render_type")})
            return Definition(MekanismRobitSkins.id(data["no_data"]),MekanismRobitSkins.id(data["emitting"]))
        }
    }
}
