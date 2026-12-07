/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import de.bixilon.kutil.collections.CollectionUtil.synchronizedMapOf
import de.bixilon.kutil.collections.map.SynchronizedMap
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.util.InputStreamUtil.readJson
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.assets.model.generation.ContentGenerationLease
import de.bixilon.minosoft.assets.model.generation.ContentFidelitySnapshot
import de.bixilon.minosoft.assets.model.generation.ContentFidelityLoader
import de.bixilon.minosoft.assets.model.generation.PreparedContent
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibBlockEntityModelRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityTextureRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityTextureState
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityModelRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibModelRouteRegistry
import de.bixilon.minosoft.assets.model.skeletal.SkeletalModelTarget
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerRegistry
import de.bixilon.minosoft.assets.model.texture.entity.EntityTextureContextFactory
import de.bixilon.minosoft.assets.model.texture.entity.EntityTextureBlinkState
import de.bixilon.minosoft.assets.model.texture.entity.EntityTextureMaterialFrame
import de.bixilon.minosoft.data.entities.entities.AgeableMob
import de.bixilon.minosoft.data.entities.entities.Entity
import de.bixilon.minosoft.data.entities.entities.Mob
import de.bixilon.minosoft.data.registries.identified.ResourceLocationUtil.extend
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedEntityTextureLayer
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalRenderLayer
import de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.SkeletalMesh
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.SkeletalMeshBuilder
import de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinder
import de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelComposer
import de.bixilon.minosoft.gui.rendering.skeletal.model.SkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.model.textures.SkeletalTextureMap
import de.bixilon.minosoft.gui.rendering.system.base.texture.texture.Texture
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.system.base.texture.array.StaticTextureArrayUpdate
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.texture
import de.bixilon.minosoft.gui.rendering.chunk.ChunkRenderer
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType

enum class ContentReloadRejectionPoint(val wireName: String) {
    AFTER_UPLOAD("after-upload"),
    AFTER_PUBLICATION("after-publication"),
}

class ContentReloadRejectedException(
    val rejectionPoint: ContentReloadRejectionPoint,
) : IllegalStateException("Content reload rejected at diagnostic checkpoint ${rejectionPoint.wireName}.")

class SkeletalLoader(private val loader: ModelLoader) {
    private val registered: SynchronizedMap<ResourceLocation, RegisteredModel> = synchronizedMapOf()
    private val baked: MutableMap<ResourceLocation, BakedSkeletalModel> = HashMap()
    private val contentByEntity: MutableMap<ResourceLocation, ResourceLocation> = linkedMapOf()
    private val contentByIdentity: MutableMap<SkeletalContentIdentity, ResourceLocation> = linkedMapOf()
    private val contentNames: MutableSet<ResourceLocation> = linkedSetOf()
    private val reloadableEntityModels: MutableMap<ResourceLocation, RegisteredModel> = linkedMapOf()
    private val initialGenerationTextures: MutableSet<Texture> = linkedSetOf()
    private val initialReclaimableTextures: MutableSet<Texture> = linkedSetOf()
    private val assetResources = SkeletalAssetResources(loader.context) { texture, reclaimable ->
        initialGenerationTextures += texture
        if (reclaimable) initialReclaimableTextures += texture
    }
    private var contentLease: ContentGenerationLease<ContentFidelitySnapshot>? = null
    private var loaded = false

    fun load(latch: AbstractLatch?) {
        if (loaded) throw IllegalStateException("Already loaded!")
        val templates: MutableMap<ResourceLocation, SkeletalModel> = HashMap(this.registered.size, 0.1f)

        for ((_, registered) in this.registered) {
            var template = registered.model ?: registered.template?.let(templates::get)
            if (template == null && registered.template != null) {
                template = loader.context.session.assets.getOrNull(registered.template)?.readJson()
                if (template == null) {
                    Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not find skeletal model ${registered.template}" }
                    continue
                }
                templates[registered.template] = template
            }

            val loadedTemplate = template ?: continue
            if (registered.contentFidelity) {
                loadedTemplate.bindLoadedTextures(registered.override.keys, assetResources::initialContentTexture)
            } else {
                loadedTemplate.load(loader.context, registered.override.keys)
            }
            registered.model = loadedTemplate
            discoverEntityTextureVariants(registered, loadedTemplate)
        }
        loaded = true
    }

    fun bake(latch: AbstractLatch?) {
        for ((name, registered) in this.registered) {
            val model = registered.model ?: continue
            val baked = bakeRegisteredModel(registered, model)
            val generationLease = if (registered.contentFidelity || registered.entityTextureLayers.isNotEmpty()) {
                loader.context.session.contentFidelity.lease()
                    ?: throw IllegalStateException("Content-fidelity generation disappeared while baking $name.")
            } else {
                null
            }
            try {
                contentLease?.let {
                    check(generationLease == null || generationLease.generationId == it.generationId) {
                        "Content-fidelity generation changed while baking $name."
                    }
                }
                this.baked[name] = baked.copy(
                    contentLease = generationLease,
                )
                if (registered.contentFidelity) contentNames += name
                if (!registered.contentFidelity && name.path.startsWith("models/entities/")) {
                    reloadableEntityModels[name] = registered
                }
            } catch (throwable: Throwable) {
                try {
                    generationLease?.close()
                } catch (cleanup: Throwable) {
                    throwable.addSuppressed(cleanup)
                }
                throw throwable
            }
        }
        contentLease?.let { lease ->
            if (initialGenerationTextures.isNotEmpty()) {
                val textureLease = loader.context.textures.static.retainGeneration(
                    initialGenerationTextures,
                    initialReclaimableTextures,
                )
                loader.context.session.contentFidelity.attachCleanup(lease.generationId, textureLease)
            }
        }
        initialGenerationTextures.clear()
        initialReclaimableTextures.clear()
        contentLease?.close()
        contentLease = null
    }

    fun upload() {
        for ((_, baked) in this.baked) {
            baked.load()
        }
    }

    fun cleanup() {
        this::registered.forceSet(null)
    }

    operator fun get(name: ResourceLocation): BakedSkeletalModel? {
        return this.baked[name]
    }

    fun register(name: ResourceLocation, template: ResourceLocation = name, override: SkeletalTextureMap = emptyMap(), mesh: SkeletalMeshBuilder = SkeletalMesh) {
        if (loaded) throw IllegalStateException("Already loaded!")
        val previous = this.registered.putIfAbsent(name, RegisteredModel(template, override, mesh))
        if (previous != null) throw IllegalArgumentException("A model with the name $name was already registered!")
    }

    fun register(
        name: ResourceLocation,
        model: SkeletalModel,
        override: SkeletalTextureMap = emptyMap(),
        mesh: SkeletalMeshBuilder = SkeletalMesh,
        contentFidelity: Boolean = false,
    ) {
        if (loaded) throw IllegalStateException("Already loaded!")
        val previous = this.registered.putIfAbsent(name, RegisteredModel(null, override, mesh, model, contentFidelity = contentFidelity))
        if (previous != null) throw IllegalArgumentException("A model with the name $name was already registered!")
    }

    fun registerContentFidelity() {
        check(contentLease == null) { "Content-fidelity models are already registered." }
        val lease = loader.context.session.contentFidelity.lease() ?: return
        contentLease = lease
        try {
            for ((source, contents) in lease.value.skeletal) {
                for (content in contents) {
                    val entity = ContentSkeletalModelNames.entity(content)
                    val binding = SkeletalModelBinder.bind(
                        content,
                        versionId = loader.context.session.version.versionId,
                        entity = entity,
                    )
                    val model = if (content.format == SkeletalContentFormat.OPTIFINE_CEM) {
                        assetResources.findNativeEntityModel(entity)?.let { SkeletalModelComposer.compose(it, binding) } ?: binding.model
                    } else {
                        binding.model
                    }
                    val name = ContentSkeletalModelNames.model(source, content.identifier)
                    val override = model.textures[binding.defaultMaterial]
                        ?.takeIf { it.source == null }
                        ?.let { assetResources.findEntityTexture(ContentSkeletalModelNames.entity(content)) }
                        ?.let { mapOf(binding.defaultMaterial to assetResources.initialContentTexture(it)) }
                        ?: emptyMap()
                    register(name, model, override, contentFidelity = true)
                    discoverGeckoEntityTextures(registered.getValue(name), model, assetResources::initialContentTexture, derivedTexture = assetResources::initialGlowTexture)
                    discoverGeckoRenderLayers(registered.getValue(name), model, assetResources::initialContentTexture, assetResources::initialGlowTexture)
                    model.contentIdentity?.let { identity ->
                        require(contentByIdentity.putIfAbsent(identity, name) == null) {
                            "Duplicate content-fidelity identity $identity."
                        }
                    }
                    if (content.format == SkeletalContentFormat.OPTIFINE_CEM) {
                        contentByEntity[entity] = name
                    }
                }
            }
        } catch (throwable: Throwable) {
            contentLease = null
            try {
                lease.close()
            } catch (cleanup: Throwable) {
                throwable.addSuppressed(cleanup)
            }
            throw throwable
        }
    }

    fun contentModel(entity: ResourceLocation): ResourceLocation? {
        val gecko = GeckoLibEntityModelRegistry.identity(entity)?.let(contentByIdentity::get)
        return gecko ?: contentByEntity[entity]
    }

    fun contentModel(target: SkeletalModelTarget, identifier: ResourceLocation): ResourceLocation? =
        GeckoLibModelRouteRegistry.identity(target, identifier)?.let(contentByIdentity::get)

    fun contentModel(target: de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibModelTarget, identifier: ResourceLocation): ResourceLocation? = GeckoLibModelRouteRegistry.identity(target, identifier)?.let(contentByIdentity::get)

    fun previewModel(entity: ResourceLocation): BakedSkeletalModel? = assetResources.previewModel(entity, contentModel(entity), baked)

    /**
     * Selects the bounded dependent-mod base texture without constructing a
     * preview entity. State-dependent variants use their declared defaults;
     * exact entity-type selectors (for example Naturalist rattlesnakes) still
     * receive the selected catalog identifier.
     */
    fun previewTextures(
        entity: ResourceLocation,
        model: BakedSkeletalModel,
    ): Map<ResourceLocation, ShaderTexture> {
        if (model.entityTextureLayers.isEmpty()) return emptyMap()
        val selectedByBase = linkedMapOf<ResourceLocation, ResourceLocation>()
        val registrationId = model.geckoEntityTextureRegistrationId
        val identity = model.contentIdentity
        if (registrationId != null && identity != null) {
            val fallback = model.entityTextureBase
            if (fallback != null) {
                val selected = GeckoLibEntityTextureRegistry.select(
                    identity,
                    registrationId,
                    GeckoLibEntityTextureState(entity, null, false, false) { null },
                ) ?: fallback
                selectedByBase[fallback] = selected
            }
        }
        return SkeletalPreviewTextureMap.build(model, selectedByBase)
    }

    /**
     * Re-parses, CPU-bakes, uploads, and atomically publishes content-fidelity
     * skeletal models and their static texture-array changes on the render
     * thread.
     */
    fun reloadContentFidelity(): Long = reloadContentFidelity(null)

    /**
     * The rejection point is a bounded acceptance seam. It exercises the real
     * candidate allocation and rollback paths without changing mounted assets.
     */
    fun reloadContentFidelityForAcceptance(rejectAt: ContentReloadRejectionPoint): Long =
        reloadContentFidelity(rejectAt)

    private fun reloadContentFidelity(rejectAt: ContentReloadRejectionPoint?): Long {
        check(loaded) { "Skeletal models are not loaded." }
        check(Thread.currentThread() === loader.context.thread) {
            "Content-fidelity renderer reload must run on the render thread."
        }
        val session = loader.context.session
        val prepared = ContentFidelityLoader(session.assets, session.dataPacks).prepare()
        val textureGeneration = DeferredCloseable()
        val textureUpdate = loader.context.textures.static.beginUpdate()
        val candidate = try {
            prepareContentReload(prepared.value, textureUpdate)
        } catch (error: Throwable) {
            textureUpdate.closeSuppressing(error)
            prepared.cleanup.closeSuppressing(error)
            throw error
        }
        try {
            textureUpdate.upload()
            candidate.upload()
        } catch (error: Throwable) {
            candidate.retireSuppressing(error)
            textureUpdate.closeSuppressing(error)
            prepared.cleanup.closeSuppressing(error)
            throw error
        }

        var handedToStore = false
        return try {
            rejectReloadAt(rejectAt, ContentReloadRejectionPoint.AFTER_UPLOAD)
            session.contentFidelity.reloadLeased(
                prepare = {
                    handedToStore = true
                    PreparedContent(
                        prepared.value,
                        AutoCloseable {
                            var failure: Throwable? = null
                            try {
                                textureGeneration.close()
                            } catch (error: Throwable) {
                                failure = error
                            }
                            try {
                                prepared.cleanup.close()
                            } catch (error: Throwable) {
                                failure?.addSuppressed(error) ?: run { failure = error }
                            }
                            failure?.let { throw it }
                        },
                    )
                },
                commit = { _, acquireLease ->
                    textureGeneration.set(applyContentReload(candidate, textureUpdate, acquireLease, rejectAt))
                },
            )
        } catch (error: Throwable) {
            candidate.retireSuppressing(error)
            textureUpdate.closeSuppressing(error)
            if (!handedToStore) prepared.cleanup.closeSuppressing(error)
            throw error
        }
    }

    fun entityTexture(entity: Entity, model: BakedSkeletalModel, tick: Long = entity.age.toLong()): EntityTextureMaterialFrame? {
        return entityTextures(entity, model, tick).values.singleOrNull()
    }

    fun entityTextures(
        entity: Entity,
        model: BakedSkeletalModel,
        tick: Long = entity.age.toLong(),
    ): Map<ResourceLocation, EntityTextureMaterialFrame> {
        val geckoRegistration = model.geckoEntityTextureRegistrationId
        val identity = model.contentIdentity
        if (geckoRegistration != null && identity != null) {
            val fallback = model.entityTextureBase ?: return emptyMap()
            val selected = GeckoLibEntityTextureRegistry.select(
                identity,
                geckoRegistration,
                GeckoLibEntityTextureState(
                    entity = entity.type.identifier,
                    name = entity.name?.message,
                    baby = (entity as? AgeableMob)?.isBaby ?: false,
                    aggressive = (entity as? Mob)?.isAggressive ?: false,
                    trackedValue = entity.data::raw,
                ),
            ) ?: fallback
            val snapshot = model.contentLease?.value
            val catalog = snapshot?.entityTextureCatalog
            val frame = if (catalog?.get(selected) != null) {
                catalog.select(
                    base = selected,
                    entityKey = EntityTextureContextFactory.key(entity),
                    context = EntityTextureContextFactory.create(
                        entity,
                        catalog.contextKeys(setOf(selected)),
                    ),
                    tick = tick,
                    cache = snapshot.entityTextureCache,
                )
            } else {
                null
            } ?: EntityTextureMaterialFrame(selected, null, EntityTextureBlinkState.OPEN)
            return mapOf(fallback to frame)
        }
        val bases = if (model.entityTextureLayers.isNotEmpty()) {
            model.entityTextureLayers.keys
        } else {
            setOfNotNull(model.entityTextureBase)
        }
        if (bases.isEmpty()) return emptyMap()
        val snapshot = model.contentLease?.value ?: return emptyMap()
        val context = EntityTextureContextFactory.create(
            entity,
            snapshot.entityTextureCatalog.contextKeys(bases),
        )
        val entityKey = EntityTextureContextFactory.key(entity)
        return bases.mapNotNull { base ->
            snapshot.entityTextureCatalog.select(
                base = base,
                entityKey = entityKey,
                context = context,
                tick = tick,
                cache = snapshot.entityTextureCache,
            )?.let { base to it }
        }.toMap()
    }

    private fun discoverEntityTextureVariants(registered: RegisteredModel, model: SkeletalModel) {
        val snapshot = contentLease?.value ?: return
        discoverEntityTextureVariants(registered, model, snapshot) {
            assetResources.initialContentTexture(it)
        }
    }

    private fun discoverGeckoRenderLayers(
        registered: RegisteredModel,
        model: SkeletalModel,
        texture: (ResourceLocation) -> Texture,
        derivedTexture: (ResourceLocation, de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader.Component) -> Texture,
    ) {
        val identity = model.contentIdentity ?: return
        val snapshot = GeckoLibRenderLayerRegistry.snapshot(identity) ?: return
        for (definition in snapshot.definitions) {
            if (definition.autoGlowMask && !assetResources.hasGlowMask(definition.texture)) continue
            registered.renderLayers[definition.name] = RegisteredGeckoLibRenderLayer(
                snapshot.registrationId,
                definition,
                if (definition.autoGlowMask) derivedTexture(definition.texture, de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader.Component.GLOW) else texture(definition.texture),
            )
        }
    }

    private fun discoverGeckoEntityTextures(
        registered: RegisteredModel,
        model: SkeletalModel,
        texture: (ResourceLocation) -> Texture,
        snapshot: ContentFidelitySnapshot? = contentLease?.value,
        derivedTexture: (ResourceLocation, de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader.Component) -> Texture,
    ) {
        val identity = model.contentIdentity ?: return
        val registration = GeckoLibEntityTextureRegistry.snapshot(identity) ?: return
        val glowSources = GeckoLibRenderLayerRegistry.snapshot(identity)?.definitions.orEmpty()
            .filter { it.autoGlowMask && assetResources.hasGlowMask(it.texture) }.mapTo(hashSetOf()) { it.texture }
        val layer = registered.entityTextureLayers.getOrPut(registration.fallback) {
            RegisteredEntityTextureLayer()
        }
        layer.materials += model.textures.keys
        for (base in registration.textures) {
            val variants = snapshot?.entityTextureCatalog?.get(base)?.textures.orEmpty()
            for (variant in variants.ifEmpty { setOf(base) }) {
                if (variant in glowSources) {
                    val fallback = assetResources.glowUnsplitName(variant)
                    layer.textures.putIfAbsent(variant, derivedTexture(variant, de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader.Component.BASE))
                    layer.textures.putIfAbsent(fallback, texture(variant))
                    layer.autoGlowFallbacks[variant] = fallback
                } else {
                    layer.textures.putIfAbsent(variant, texture(variant))
                }
            }
        }
        registered.entityTextureBase = registration.fallback
        registered.geckoEntityTextureRegistrationId = registration.registrationId
    }

    private fun discoverEntityTextureVariants(
        registered: RegisteredModel,
        model: SkeletalModel,
        snapshot: ContentFidelitySnapshot,
        texture: (ResourceLocation) -> Texture,
    ) {
        for ((material, properties) in model.textures) {
            val base = properties.source ?: material.texture()
            val entry = snapshot.entityTextureCatalog[base] ?: continue
            val layer = registered.entityTextureLayers.getOrPut(base) { RegisteredEntityTextureLayer() }
            layer.materials += material
            for (variant in entry.textures) {
                layer.textures.putIfAbsent(variant, texture(variant))
            }
        }
        registered.entityTextureBase = registered.entityTextureLayers.keys.singleOrNull()
    }

    /**
     * Keeps independently selectable ETF materials in separate meshes. This
     * mirrors ETF's render-layer interception without requiring a global
     * texture override for the complete entity model.
     */
    private fun bakeRegisteredModel(registered: RegisteredModel, model: SkeletalModel): BakedSkeletalModel {
        val layerMaterials = registered.entityTextureLayers.values
            .flatMapTo(linkedSetOf()) { it.materials }
        val baked = model.bake(
            registered.override,
            registered.mesh.buildMesh(loader.context),
            excludedMaterials = layerMaterials,
        )
        val layers = linkedMapOf<ResourceLocation, BakedEntityTextureLayer>()
        val geckoLayers = linkedMapOf<String, BakedSkeletalRenderLayer>()
        val created = mutableListOf<de.bixilon.minosoft.gui.rendering.util.mesh.Mesh>()
        var localPositionMesh: de.bixilon.minosoft.gui.rendering.util.mesh.Mesh? = null
        try {
            val gecko = model.contentIdentity?.format == SkeletalContentFormat.GECKOLIB
            if (gecko && baked.geckoFaceNormalSources.isNotEmpty()) {
                val local = model.bake(registered.override, SkeletalMesh(loader.context, geckoLocalPositions = true), excludedMaterials = layerMaterials, buildPreview = false)
                created += local.mesh
                require(local.geckoFaceNormalSources == baked.geckoFaceNormalSources) { "Gecko local-position mesh sources differ from base mesh" }
                localPositionMesh = local.mesh
            }
            for ((base, registration) in registered.entityTextureLayers) {
                val meshes = linkedMapOf<ResourceLocation, de.bixilon.minosoft.gui.rendering.util.mesh.Mesh>()
                val normalSources = linkedMapOf<ResourceLocation, List<de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoMeshFaceNormalSource>>()
                val localMeshes = linkedMapOf<ResourceLocation, de.bixilon.minosoft.gui.rendering.util.mesh.Mesh>()
                for ((textureName, texture) in registration.textures) {
                    val override = registration.materials.associateWith { texture }
                    val variant = model.bake(
                        registered.override + override,
                        registered.mesh.buildMesh(loader.context),
                        includedMaterials = registration.materials,
                        buildPreview = false,
                    )
                    meshes[textureName] = variant.mesh
                    normalSources[textureName] = variant.geckoFaceNormalSources
                    created += variant.mesh
                    if (gecko && variant.geckoFaceNormalSources.isNotEmpty()) {
                        val local = model.bake(registered.override + override, SkeletalMesh(loader.context, geckoLocalPositions = true),
                            includedMaterials = registration.materials, buildPreview = false)
                        created += local.mesh
                        require(local.geckoFaceNormalSources == variant.geckoFaceNormalSources) { "Gecko texture mesh sources differ" }
                        localMeshes[textureName] = local.mesh
                    }
                }
                layers[base] = BakedEntityTextureLayer(
                    registration.materials.toSet(),
                    meshes,
                    registration.textures.toMap(),
                    registration.autoGlowFallbacks.toMap(),
                    normalSources,
                    localMeshes,
                )
            }
            for ((name, registration) in registered.renderLayers) {
                val override = model.textures.keys.associateWith { registration.texture }
                val layer = model.bake(
                    registered.override + override,
                    registered.mesh.buildMesh(loader.context),
                    buildPreview = false,
                )
                created += layer.mesh
                val local = if (gecko && layer.geckoFaceNormalSources.isNotEmpty()) {
                    model.bake(registered.override + override, SkeletalMesh(loader.context, geckoLocalPositions = true), buildPreview = false).also {
                        created += it.mesh
                        require(it.geckoFaceNormalSources == layer.geckoFaceNormalSources) { "Gecko render layer mesh sources differ" }
                    }.mesh
                } else null
                geckoLayers[name] = BakedSkeletalRenderLayer(
                    registrationId = registration.registrationId,
                    blend = registration.definition.blend.toNeutral(),
                    fullBright = registration.definition.fullBright,
                    mesh = layer.mesh,
                    geckoFaceNormalSources = layer.geckoFaceNormalSources,
                    autoGlowMask = registration.definition.autoGlowMask,
                    autoGlowSource = registration.definition.texture.takeIf { registration.definition.autoGlowMask },
                    geckoLocalPositionMesh = local,
                )
            }
        } catch (error: Throwable) {
            baked.retireSuppressing(error)
            for (mesh in created) {
                if (mesh.state != MeshStates.PREPARING) continue
                try {
                    mesh.drop()
                } catch (cleanup: Throwable) {
                    error.addSuppressed(cleanup)
                }
            }
            throw error
        }
        return baked.copy(
            geckoLocalPositionMesh = localPositionMesh, entityTextureBase = registered.entityTextureBase,
            entityTextureLayers = layers, geckoEntityTextureRegistrationId = registered.geckoEntityTextureRegistrationId,
            renderLayers = geckoLayers, animationRuntimeFactory = assetResources.animationRuntimeFactory(model.contentIdentity),
        )
    }

    private fun prepareContentReload(
        snapshot: ContentFidelitySnapshot,
        textureUpdate: StaticTextureArrayUpdate,
    ): ContentReloadCandidate {
        val candidate = linkedMapOf<ResourceLocation, BakedSkeletalModel>()
        val entities = linkedMapOf<ResourceLocation, ResourceLocation>()
        val identities = linkedMapOf<SkeletalContentIdentity, ResourceLocation>()
        val candidateContentNames = linkedSetOf<ResourceLocation>()
        fun candidateTexture(resource: ResourceLocation): Texture {
            val existing = loader.context.textures.static[resource]
            if (resource !in loader.context.session.assets && existing != null) {
                return textureUpdate.retain(existing)
            }
            require(resource in loader.context.session.assets) {
                "Live content-fidelity reload requires texture $resource to exist in the active asset stack."
            }
            return textureUpdate.resolve(resource)
        }
        fun candidateGlowTexture(resource: ResourceLocation, component: de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader.Component): Texture {
            require(resource in loader.context.session.assets && assetResources.hasGlowMask(resource)) { "Missing Gecko glow textures for $resource" }
            val source = de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader(resource, component)
            source.load(loader.context.session.assets) // Reject invalid mask data before Texture's generic debug fallback.
            return textureUpdate.resolve(assetResources.glowTextureName(resource, component), loader = source)
        }

        try {
            for ((source, contents) in snapshot.skeletal) {
                for (content in contents) {
                    val entity = ContentSkeletalModelNames.entity(content)
                    val binding = SkeletalModelBinder.bind(
                        content,
                        versionId = loader.context.session.version.versionId,
                        entity = entity,
                    )
                    val model = if (content.format == SkeletalContentFormat.OPTIFINE_CEM) {
                        assetResources.findNativeEntityModel(entity)?.let { SkeletalModelComposer.compose(it, binding) } ?: binding.model
                    } else {
                        binding.model
                    }
                    val override = model.textures[binding.defaultMaterial]
                        ?.takeIf { it.source == null }
                        ?.let { assetResources.findEntityTexture(entity) }
                        ?.let { mapOf(binding.defaultMaterial to candidateTexture(it)) }
                        ?: emptyMap()
                    val registered = RegisteredModel(
                        template = null,
                        override = override,
                        mesh = SkeletalMesh,
                        model = model,
                        contentFidelity = true,
                    )
                    model.bindLoadedTextures(override.keys, ::candidateTexture)
                    discoverEntityTextureVariants(registered, model, snapshot, ::candidateTexture)
                    discoverGeckoEntityTextures(registered, model, ::candidateTexture, snapshot, ::candidateGlowTexture)
                    discoverGeckoRenderLayers(registered, model, ::candidateTexture, ::candidateGlowTexture)

                    val name = ContentSkeletalModelNames.model(source, content.identifier)
                    require(name !in candidate) { "Duplicate content-fidelity model $name." }
                    val complete = bakeRegisteredModel(registered, model)
                    candidate[name] = complete
                    candidateContentNames += name
                    complete.contentIdentity?.let { identity ->
                        require(identities.putIfAbsent(identity, name) == null) {
                            "Duplicate content-fidelity identity $identity."
                        }
                    }
                    if (content.format == SkeletalContentFormat.OPTIFINE_CEM) {
                        entities[entity] = name
                    }
                }
            }
            for ((name, retained) in reloadableEntityModels) {
                val model = retained.model ?: continue
                val registered = RegisteredModel(
                    template = retained.template,
                    override = retained.override,
                    mesh = retained.mesh,
                    model = model,
                )
                discoverEntityTextureVariants(registered, model, snapshot, ::candidateTexture)
                require(name !in candidate) { "Native and content-fidelity models collide at $name." }
                candidate[name] = bakeRegisteredModel(registered, model)
            }
            return ContentReloadCandidate(candidate, entities, identities, candidateContentNames)
        } catch (error: Throwable) {
            candidate.values.forEach { it.retireSuppressing(error) }
            throw error
        }
    }

    private fun applyContentReload(
        candidate: ContentReloadCandidate,
        textureUpdate: StaticTextureArrayUpdate,
        acquireLease: () -> ContentGenerationLease<ContentFidelitySnapshot>,
        rejectAt: ContentReloadRejectionPoint?,
    ): AutoCloseable {
        try {
            candidate.models.values.forEach { model ->
                check(model.contentLease == null) { "Reload candidate already owns a content lease." }
                model.contentLease = acquireLease()
            }
        } catch (error: Throwable) {
            candidate.retireSuppressing(error)
            throw error
        }

        val previousNames = (contentNames + reloadableEntityModels.keys).toSet()
        val previousModels = previousNames.mapNotNull { name -> baked[name]?.let { name to it } }.toMap()
        val previousEntities = contentByEntity.toMap()
        val previousIdentities = contentByIdentity.toMap()
        try {
            textureUpdate.publish()
            previousNames.forEach(baked::remove)
            baked.putAll(candidate.models)
            contentNames.clear()
            contentNames.addAll(candidate.contentNames)
            contentByEntity.clear()
            contentByEntity.putAll(candidate.entities)
            contentByIdentity.clear()
            contentByIdentity.putAll(candidate.identities)
            rejectReloadAt(rejectAt, ContentReloadRejectionPoint.AFTER_PUBLICATION)
            loader.context.renderer[EntitiesRenderer]?.renderers?.reloadContentModels()
            if (GeckoLibBlockEntityModelRegistry.owners().isNotEmpty()) {
                loader.context.renderer[ChunkRenderer]?.let { chunks ->
                    chunks.unload(chunks.world)
                    chunks.invalidate(chunks.world)
                }
            }
            val textureGeneration = textureUpdate.complete()
            candidate.published = true
            for (previous in previousModels.values) {
                try {
                    previous.retire()
                } catch (error: Throwable) {
                    Log.log(LogMessageType.RENDERING, LogLevels.WARN) {
                        "Content-fidelity model retired with a cleanup failure: $error"
                    }
                }
            }
            return textureGeneration
        } catch (error: Throwable) {
            candidate.models.keys.forEach(baked::remove)
            baked.putAll(previousModels)
            contentNames.clear()
            contentNames.addAll(previousNames)
            contentByEntity.clear()
            contentByEntity.putAll(previousEntities)
            contentByIdentity.clear()
            contentByIdentity.putAll(previousIdentities)
            textureUpdate.closeSuppressing(error)
            candidate.retireSuppressing(error)
            throw error
        }
    }

    private fun rejectReloadAt(
        requested: ContentReloadRejectionPoint?,
        checkpoint: ContentReloadRejectionPoint,
    ) {
        if (requested == checkpoint) throw ContentReloadRejectedException(checkpoint)
    }

    fun unload() {
        var failure: Throwable? = null
        for ((_, baked) in this.baked) {
            try {
                baked.retire()
            } catch (throwable: Throwable) {
                failure?.addSuppressed(throwable) ?: run { failure = throwable }
            }
        }
        try {
            contentLease?.close()
        } catch (throwable: Throwable) {
            failure?.addSuppressed(throwable) ?: run { failure = throwable }
        }
        contentLease = null
        failure?.let { throw it }
    }

    private data class RegisteredModel(
        val template: ResourceLocation?,
        val override: SkeletalTextureMap,
        var mesh: SkeletalMeshBuilder,
        var model: SkeletalModel? = null,
        val contentFidelity: Boolean = false,
        var entityTextureBase: ResourceLocation? = null,
        var geckoEntityTextureRegistrationId: Long? = null,
        val entityTextureLayers: MutableMap<ResourceLocation, RegisteredEntityTextureLayer> = linkedMapOf(),
        val renderLayers: MutableMap<String, RegisteredGeckoLibRenderLayer> = linkedMapOf(),
    )

    private data class RegisteredEntityTextureLayer(
        val materials: MutableSet<ResourceLocation> = linkedSetOf(),
        val textures: MutableMap<ResourceLocation, Texture> = linkedMapOf(),
        val autoGlowFallbacks: MutableMap<ResourceLocation, ResourceLocation> = linkedMapOf(),
    )

    private data class RegisteredGeckoLibRenderLayer(
        val registrationId: Long,
        val definition: GeckoLibRenderLayerDefinition,
        val texture: Texture,
    )

    private inner class ContentReloadCandidate(
        val models: Map<ResourceLocation, BakedSkeletalModel>,
        val entities: Map<ResourceLocation, ResourceLocation>,
        val identities: Map<SkeletalContentIdentity, ResourceLocation>,
        val contentNames: Set<ResourceLocation>,
    ) {
        var published = false

        fun upload() {
            try {
                models.values.forEach(BakedSkeletalModel::load)
            } catch (error: Throwable) {
                retireSuppressing(error)
                throw error
            }
        }

        fun retireSuppressing(error: Throwable) {
            if (published) return
            for (model in models.values) {
                model.retireSuppressing(error)
            }
        }
    }

    private fun BakedSkeletalModel.retireSuppressing(error: Throwable) {
        try {
            retire()
        } catch (cleanup: Throwable) {
            error.addSuppressed(cleanup)
        }
    }

    private fun AutoCloseable.closeSuppressing(error: Throwable) {
        try {
            close()
        } catch (cleanup: Throwable) {
            error.addSuppressed(cleanup)
        }
    }

    private class DeferredCloseable : AutoCloseable {
        private var value: AutoCloseable? = null
        private var closed = false

        @Synchronized
        fun set(value: AutoCloseable) {
            check(this.value == null) { "Deferred cleanup is already assigned." }
            if (closed) {
                value.close()
            } else {
                this.value = value
            }
        }

        @Synchronized
        override fun close() {
            if (closed) return
            closed = true
            value?.close()
            value = null
        }
    }

    companion object {

        fun ResourceLocation.sModel(): ResourceLocation {
            return this.extend(prefix = "models/", suffix = ".smodel")
        }
    }
}

internal object ContentSkeletalModelNames {
    fun model(source: ResourceLocation, identifier: String): ResourceLocation {
        val safeSource = source.path.lowercase().replace(Regex("[^a-z0-9/._-]"), "_")
        val safeIdentifier = identifier.lowercase().replace(Regex("[^a-z0-9/._-]"), "_")
        return ResourceLocation("minosoft", "content/${source.namespace}/$safeSource/$safeIdentifier.smodel")
    }

    fun entity(content: de.bixilon.minosoft.assets.model.skeletal.SkeletalContent): ResourceLocation {
        val file = content.source.path.substringAfterLast('/')
        val path = when {
            file.endsWith(".geo.json", ignoreCase = true) -> file.dropLast(".geo.json".length)
            else -> file.substringBeforeLast('.')
        }
        return ResourceLocation(content.source.namespace, path)
    }
}
