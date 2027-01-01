/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block

import de.bixilon.kutil.json.JsonObject
import de.bixilon.minosoft.assets.AssetsManager
import de.bixilon.minosoft.data.registries.blocks.types.Block
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback
import de.bixilon.minosoft.gui.rendering.models.block.state.DirectBlockModel

/** Source-owned normalization before shared texture preparation and state-model baking. */
object BlockModelContributions {
    private data class Key(val normalization: Boolean,val id: ResourceLocation,val document: Boolean = false)
    private class Entry(val owner: String,
        val callback: QuiescentCallback<(RenderContext, Block, DirectBlockModel) -> DirectBlockModel?>? = null,
        val normalizer: QuiescentCallback<(String,AssetsManager,ResourceLocation,JsonObject)->JsonObject>? = null,
        val documentId: ResourceLocation? = null,
        val documentNormalizer: QuiescentCallback<(() -> String,AssetsManager,ResourceLocation,JsonObject)->JsonObject>? = null) {
        fun close() { callback?.close();normalizer?.close();documentNormalizer?.close() }
    }
    private val documentRegistrations = Any()
    private val publication = ContributionPublication.shared
    private val entries = publication.registry("block-models", Key::class.java, Entry::class.java, 4096) {
        IllegalArgumentException("Duplicate block model contribution: $it")
    }

    fun register(owner: String, id: ResourceLocation, prepare: (RenderContext, Block, DirectBlockModel) -> DirectBlockModel?): AutoCloseable {
        require(owner.isNotBlank() && owner.length <= 256)
        val entry = Entry(owner, QuiescentCallback(prepare))
        return entries.register(Key(false,id), entry, entry::close)
    }

    /** Owned frontend normalization shares model publication and asset-stack lookup with ordinary contributions. */
    fun registerNormalizer(owner: String,format: ResourceLocation,
        normalize: (String,AssetsManager,ResourceLocation,JsonObject)->JsonObject): AutoCloseable {
        require(owner.isNotBlank() && owner.length<=256)
        val entry=Entry(owner,normalizer=QuiescentCallback(normalize))
        return entries.register(Key(true,format),entry,entry::close)
    }

    /** Owned source documents normalize before both ordinary model parsing and custom loader dispatch. */
    fun registerDocumentNormalizer(owner: String,id: ResourceLocation,
        normalize: (() -> String,AssetsManager,ResourceLocation,JsonObject)->JsonObject): AutoCloseable {
        require(owner.isNotBlank() && owner.length <= 256)
        return synchronized(documentRegistrations) {
            require(entries.values().count { it.documentId != null } < 32) { "Too many model document normalizers" }
            val entry = Entry(owner,documentNormalizer = QuiescentCallback(normalize),documentId = id)
            entries.register(Key(true,id,true),entry,entry::close)
        }
    }

    fun normalize(version: String,assets: AssetsManager,resource: ResourceLocation,data: JsonObject): JsonObject = normalize({ version },assets,resource,data)

    fun normalize(version: ()->String,assets: AssetsManager,resource: ResourceLocation,data: JsonObject): JsonObject {
        val view = publication.view()
        val documents = entries.values(view).filter { it.documentId != null }
        require(documents.size <= 32) { "Too many model document normalizers" }
        var normalized = data
        for(entry in documents.sortedBy { it.documentId.toString() }) {
            normalized = entry.documentNormalizer?.invoke { it(version,assets,resource,normalized) } ?: normalized
        }
        val format=normalized["loader"] as? String ?: return normalized
        if(format.length>256 || !format.matches(Regex("[a-z0-9_.-]+:[a-z0-9/._-]+"))) return normalized
        val entry=entries.get(Key(true,ResourceLocation.of(format)),view) ?: return normalized
        return entry.normalizer?.invoke { it(version(),assets,resource,normalized) } ?: normalized
    }

    fun contains(id: ResourceLocation): Boolean = contains(id, publication.view())
    fun contains(id: ResourceLocation, view: ContributionPublication.View): Boolean = entries.get(Key(false,id), view) != null

    fun prepare(context: RenderContext, block: Block, model: DirectBlockModel): DirectBlockModel {
        val entry = entries.get(Key(false,block.identifier)) ?: return model
        return entry.callback?.invoke { it(context, block, model) } ?: model
    }
}
