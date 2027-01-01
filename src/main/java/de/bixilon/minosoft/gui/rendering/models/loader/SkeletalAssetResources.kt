/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.models.loader

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.skeletal.model.SkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader
import de.bixilon.minosoft.gui.rendering.system.base.texture.texture.Texture
import de.bixilon.minosoft.assets.util.InputStreamUtil.readJson
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentParsers

/** Loads initial skeletal source textures and resolves conventional entity assets. */
internal class SkeletalAssetResources(
    private val context: RenderContext,
    private val retain: (Texture, Boolean) -> Unit,
) {
    fun initialContentTexture(resource: ResourceLocation): Texture {
        val existing = context.textures.static[resource]
        val texture = context.textures.static.create(resource)
        retain(texture, existing == null)
        return texture
    }

    fun animationRuntimeFactory(identity: SkeletalContentIdentity?) =
        identity?.format?.let(SkeletalContentParsers::animationRuntimeFactory)

    fun hasGlowMask(resource: ResourceLocation): Boolean =
        resource.path.endsWith(".png") && GeckoGlowTextureLoader.maskLocation(resource) in context.session.assets

    fun glowTextureName(resource: ResourceLocation, component: GeckoGlowTextureLoader.Component) =
        ResourceLocation(resource.namespace, "__minosoft_gecko_glow/${resource.path.removeSuffix(".png")}_${component.name.lowercase()}.png")

    fun glowUnsplitName(resource: ResourceLocation) =
        ResourceLocation(resource.namespace, "__minosoft_gecko_glow/${resource.path.removeSuffix(".png")}_unsplit.png")

    fun initialGlowTexture(resource: ResourceLocation, component: GeckoGlowTextureLoader.Component): Texture {
        val name = glowTextureName(resource, component)
        val existing = context.textures.static[name]
        val source = GeckoGlowTextureLoader(resource, component)
        source.load(context.session.assets)
        val texture = context.textures.static.create(name, loader = source)
        retain(texture, existing == null)
        return texture
    }

    fun findContentTexture(source: ResourceLocation, entity: ResourceLocation): ResourceLocation? {
        val candidate = ContentSkeletalModelNames.texture(source)?.takeIf { it in context.session.assets }
        // An unqualified geo file can also be an ordinary entity with the same name.
        if (candidate != null && '/' in source.path.removePrefix("geo/")) return candidate
        return findEntityTexture(entity) ?: candidate
    }

    private fun findEntityTexture(entity: ResourceLocation): ResourceLocation? {
        val candidates = listOf(
            ResourceLocation(entity.namespace, "textures/entity/${entity.path}/${entity.path}.png"),
            ResourceLocation(entity.namespace, "textures/entity/${entity.path}.png"),
        )
        return candidates.firstOrNull { it in context.session.assets }
            ?: context.session.assets.list("textures/entity/${entity.path}/")
                .asSequence()
                .filter { it.namespace == entity.namespace && it.path.endsWith(".png", ignoreCase = true) }
                .sortedWith(compareBy(ResourceLocation::path))
                .firstOrNull()
    }

    fun findNativeEntityModel(entity: ResourceLocation): SkeletalModel? {
        val path = entity.path.substringAfterLast('/')
        val candidates = listOf(
            ResourceLocation(entity.namespace, "models/entities/${entity.path}/$path.smodel"),
            ResourceLocation(entity.namespace, "models/entities/${entity.path}.smodel"),
        )
        return candidates.firstNotNullOfOrNull { context.session.assets.getOrNull(it)?.readJson() }
    }

    fun previewModel(
        entity: ResourceLocation,
        routed: ResourceLocation?,
        baked: Map<ResourceLocation, BakedSkeletalModel>,
    ): BakedSkeletalModel? {
        routed?.let(baked::get)?.let { return it }
        val path = entity.path.substringAfterLast('/')
        val candidates = listOf(
            ResourceLocation(entity.namespace, "models/entities/${entity.path}/$path.smodel"),
            ResourceLocation(entity.namespace, "models/entities/${entity.path}.smodel"),
        )
        return candidates.firstNotNullOfOrNull(baked::get)
    }
}

internal object SkeletalPreviewTextureMap {
    fun build(
        model: BakedSkeletalModel,
        selectedByBase: Map<ResourceLocation, ResourceLocation>,
    ): Map<ResourceLocation, ShaderTexture> = buildMap {
        for ((base, layer) in model.entityTextureLayers) {
            val selected = selectedByBase[base] ?: base
            val texture = layer.previewTextures[layer.textureForDraw(selected, autoGlowActive = false)]
                ?: layer.previewTextures[layer.textureForDraw(base, autoGlowActive = false)]
                ?: layer.previewTextures.values.firstOrNull()
                ?: continue
            for (material in layer.materials) put(material, texture)
        }
    }
}
