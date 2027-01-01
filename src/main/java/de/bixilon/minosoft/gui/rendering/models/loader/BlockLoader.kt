/*
 * Minosoft
 * Copyright (C) 2020-2026 Moritz Zwerger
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

package de.bixilon.minosoft.gui.rendering.models.loader

import de.bixilon.minosoft.gui.rendering.models.loader.ModelLoader.Companion.model
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.collections.iterator.AsyncIteration.async
import de.bixilon.kutil.collections.map.LockMap
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.audit.ContentAssetAudit
import de.bixilon.minosoft.assets.minecraft.MinecraftPackFormat
import de.bixilon.minosoft.data.registries.blocks.types.Block
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.datafixer.rls.PreFlatteningModelFixer
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelPrototype
import de.bixilon.minosoft.gui.rendering.models.block.state.DirectBlockModel
import de.bixilon.minosoft.gui.rendering.models.loader.ModelFixer.fixPrefix
import de.bixilon.minosoft.gui.rendering.models.loader.ModelLoader.Companion.model
import de.bixilon.minosoft.gui.rendering.models.loader.legacy.CustomModel
import de.bixilon.minosoft.util.KUtil.toResourceLocation
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType

class BlockLoader(private val loader: ModelLoader) {
    private val cache: MutableMap<ResourceLocation, BlockModel> = LockMap(HashMap(loader.context.session.registries.block.size))
    val assets = loader.context.session.assets
    val version = loader.context.session.version

    private class Resolution { val path=hashSetOf<ResourceLocation>();var depth=0;var nodes=0 }
    private val resolving=ThreadLocal<Resolution>()

    private fun <T> bounded(action: (Resolution)->T): T {
        val previous=resolving.get();val state=previous ?: Resolution().also(resolving::set)
        require(state.depth<32 && ++state.nodes<=4096) { "Model parent/component graph exceeds its budget." }
        state.depth++
        try { return action(state) } finally { state.depth--;if(previous==null) resolving.remove() }
    }

    fun loadBlock(name: ResourceLocation): BlockModel? = loadFile(name.blockModel(),name)
    fun loadReference(name: ResourceLocation): BlockModel? = loadFile(name.model(),name)

    private fun loadFile(file: ResourceLocation,name: ResourceLocation): BlockModel? = bounded { resolution ->
        cache[file]?.let { return@bounded it }
        require(resolution.path.add(file)) { "Cyclic block model parent/component graph: $file" }
        try {
            val raw=assets.getOrNull(file)?.let(ModelData::read)
            if(raw==null) {
                loader.context.contentAssetAudit.missing(ContentAssetAudit.Kind.MODEL,file,name)
                Log.log(LogMessageType.LOADING,LogLevels.WARN) { "Can not find block model $name" }
                return@bounded null
            }
            val model=loadInline(raw,file)
            cache[file]=model
            model
        } finally { resolution.path.remove(file) }
    }

    fun loadInline(raw: JsonObject, resource: ResourceLocation): BlockModel = bounded {
        val data=BlockModelContributions.normalize({ version.name },assets,resource,raw)
        val parent=data["parent"]?.toString()?.toResourceLocation()?.let { loadReference(it) }
        BlockModel.deserialize(parent,data) { child -> loadInline(child,resource) }
    }

    fun loadState(block: Block, file: ResourceLocation): BlockModelPrototype? {
        val raw = assets.getOrNull(file)?.let(ModelData::read)
        if (raw == null) {
            loader.context.contentAssetAudit.missing(ContentAssetAudit.Kind.BLOCKSTATE, file, block.identifier)
            return null
        }

        val model = DirectBlockModel.deserialize(this, block, raw) ?: return null
        return BlockModelContributions.prepare(loader.context, block, model).load(loader.context.textures)
    }

    fun loadState(block: Block): BlockModelPrototype? {
        if (block is CustomModel) {
            return block.loadModel(this, version) // TODO: assets version
        }
        return loadState(block, block.identifier.blockState())
    }

    fun load(latch: AbstractLatch?) {
        loader.context.session.registries.block.async(priority = ThreadPool.Priorities.HIGH) {
            if (it.model != null) return@async // model already set
            val prototype: BlockModelPrototype
            try {
                prototype = loadState(it) ?: return@async
            } catch (error: Exception) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not load block model for block $it: $error" }
                Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { error }
                return@async
            }

            it.model = prototype
        }
    }

    fun bake(latch: AbstractLatch?) {
        val context = loader.context
        loader.context.session.registries.block.async(priority = ThreadPool.Priorities.HIGH) {
            val prototype = it.model.nullCast<BlockModelPrototype>() ?: return@async
            it.model = null

            prototype.bake(context, it)
        }
    }

    fun cleanup() {
        this::cache.forceSet(null)
    }

    fun fixTexturePath(name: ResourceLocation): ResourceLocation {
        return ResourceLocation(name.namespace, name.path.fixPrefix(loader.packFormat, MinecraftPackFormat.FLATTENING, "blocks/", "block/"))
    }

    private fun ResourceLocation.blockModel(): ResourceLocation {
        return this.prefix("block/").model()
    }


    companion object {

        fun ResourceLocation.blockState(): ResourceLocation {
            return ResourceLocation(this.namespace, "blockstates/" + this.path + ".json")
        }
    }
}
