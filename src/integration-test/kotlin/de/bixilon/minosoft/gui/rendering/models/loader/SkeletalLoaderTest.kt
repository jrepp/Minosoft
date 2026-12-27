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

import de.bixilon.minosoft.test.ITUtil.skipWithout
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import de.bixilon.kutil.stream.InputStreamUtil.readAll
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.assets.model.generation.ContentFidelityLoader
import de.bixilon.minosoft.assets.model.texture.entity.EntityTextureBlinkState
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentParsers
import de.bixilon.minosoft.assets.model.skeletal.cem.CEM_PARSER_REGISTRATION
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalRenderLayerBlend
import de.bixilon.minosoft.assets.model.skeletal.gecko.GECKO_PARSER_REGISTRATION
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibArmorModelRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibBlockEntityModelRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityModelRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityTextureDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityTextureRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityTextureSelector
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibItemModelRegistry
import de.bixilon.minosoft.assets.model.skeletal.SkeletalModelTarget
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerBlend
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerRegistry
import de.bixilon.minosoft.assets.session.SessionDataPackManager
import de.bixilon.minosoft.data.registries.identified.Namespaces.minosoft
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.entities.EntityTestUtil.createEntity
import de.bixilon.minosoft.data.entities.entities.animal.Pig
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.framebuffer.FramebufferManager
import de.bixilon.minosoft.gui.rendering.framebuffer.world.MainWorldTarget
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.FallbackLivingEntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.player.PlayerRenderer
import de.bixilon.minosoft.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalTransform
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.inspectDrawPasses
import de.bixilon.minosoft.gui.rendering.skeletal.model.SkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.model.textures.SkeletalTextureMap
import de.bixilon.minosoft.gui.rendering.system.dummy.DummyRenderSystem
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTexture
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTextureManager
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTextureLoader
import de.bixilon.minosoft.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import de.bixilon.minosoft.gui.rendering.renderer.renderer.RendererManager
import de.bixilon.minosoft.gui.rendering.entities.EntityRendererTestUtil
import de.bixilon.minosoft.gui.rendering.entities.renderer.EntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.SkeletalFeature
import de.bixilon.minosoft.gui.rendering.entities.visibility.EntityLayer
import de.bixilon.minosoft.gui.rendering.skeletal.SkeletalManager
import de.bixilon.minosoft.modding.loader.fabric.FabricMetadata
import de.bixilon.minosoft.modding.loader.fabric.FabricModProbe
import de.bixilon.minosoft.modding.loader.fabric.FabricRegistrationScope
import de.bixilon.minosoft.modding.loader.fabric.NaturalistCompatibilityAdapter
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationState
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil
import de.bixilon.minosoft.test.ITUtil.allocate
import de.bixilon.minosoft.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.math.cos

@Test(groups = ["skeletal"])
class SkeletalLoaderTest {
    private val dummyModel = minosoft("model/dummy").sModel()

    fun `Gecko base mesh retains and disposes paired local geometry`() {
        val parser = SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
        val context = createContext(); val session = context.session
        val packs = SessionDataPackManager(); session::dataPacks.forceSet(packs)
        val assets = MemoryAssetsManager()
        val source = ResourceLocation.of("test:geo/zombie.geo.json")
        assets.push(source, requireNotNull(javaClass.getResourceAsStream("/content_fidelity/multi-version/assets/test/geo/zombie.geo.json")).readAll())
        assets.push(ResourceLocation.of("test:textures/__content/geometry.zombie.png"),
            requireNotNull(javaClass.getResourceAsStream("/skins/7af7c07d1ded61b1d3312685b32e4568ffdda762ec8d808895cc329a93d606e0.png")).readAll())
        session.assets.add(assets)
        try {
            session.contentFidelity.reload { ContentFidelityLoader(session.assets, packs).prepare() }
            val loader = ModelLoader(context)
            loader.skeletal.registerContentFidelity()
            loader.skeletal.load(SimpleLatch(0))
            context.textures.static.load(SimpleLatch(0)); context.textures.static.upload(SimpleLatch(0))
            loader.skeletal.bake(SimpleLatch(0))
            val baked = requireNotNull(loader.skeletal[ResourceLocation.of("minosoft:content/test/geo/zombie.geo.json/geometry.zombie.smodel")])
            val local = requireNotNull(baked.geckoLocalPositionMesh)
            assertSame(baked.geckoLocalPositionMeshFor(baked.mesh), local)
            assertTrue(baked.geckoFaceNormalSources.isNotEmpty())
            assertEquals(local.buffer.vertices, baked.mesh.buffer.vertices)
            assertEquals(local.state, de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.PREPARING)
            baked.load()
            val retained = baked.createInstance(context); retained.load()
            loader.skeletal.unload()
            assertEquals(local.state, de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.LOADED)
            retained.unload()
            assertEquals(local.state, de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.UNLOADED)
        } finally { session.contentFidelity.close(); parser.close() }
    }


    private fun createContext(): RenderContext {
        val context = RenderContext::class.java.allocate()
        context::session.forceSet(SessionTestUtil.createSession())
        context::profile.forceSet(context.session.profiles.rendering)
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))

        val manager = MemoryAssetsManager()
        manager.push(dummyModel, SkeletalLoaderTest::class.java.getResourceAsStream("/model/skeletal/dummy.smodel")!!.readAll())
        context.session.assets.add(manager)


        return context
    }

    private fun createLoader(): SkeletalLoader {
        val context = createContext()
        val loader = ModelLoader(context)

        return loader.skeletal
    }

    private fun SkeletalLoader.loadDummyModel() {
        register(dummyModel, override = mapOf(minosoft("dummy_texture") to DummyTexture(), minosoft("second_texture") to DummyTexture()))
        load(SimpleLatch(0))
    }

    private fun SkeletalLoader.getRegisteredModel(name: ResourceLocation): SkeletalModel {
        val map = SkeletalLoader::class.java.getFieldOrNull("registered")!!.get(this).unsafeCast<Map<ResourceLocation, Any>>()
        val registered = map[name] ?: throw IllegalArgumentException("Can not find model!")
        return registered::class.java.getFieldOrNull("model")!!.get(registered).unsafeCast()
    }

    private fun SkeletalLoader.getRegisteredOverride(name: ResourceLocation): SkeletalTextureMap {
        val map = SkeletalLoader::class.java.getFieldOrNull("registered")!!.get(this).unsafeCast<Map<ResourceLocation, Any>>()
        val registered = map[name] ?: throw IllegalArgumentException("Can not find model!")
        return registered::class.java.getFieldOrNull("override")!!.get(registered).unsafeCast()
    }

    fun `load dummy model from file`() {
        val loader = createLoader()
        loader.loadDummyModel()
        val raw = loader.getRegisteredModel(dummyModel)

        assertEquals(raw.elements.size, 1)
        assertEquals(raw.elements["body"]!!.children["head1"]!!.transform, "head")
    }

    fun `fallback living model uses the allocated debug texture`() {
        val context = createContext()
        context.textures.loadDefaultTextures()
        val loader = ModelLoader(context)

        FallbackLivingEntityRenderer.register(loader)

        assertSame(
            loader.skeletal.getRegisteredOverride(FallbackLivingEntityRenderer.MODEL)[PlayerRenderer.SKIN],
            context.textures.debugTexture,
        )
    }

    fun `adapted Gecko route and render layer bake through stable content identity without upstream code`() {
        val parser = SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
        val context = createContext()
        val session = context.session
        val dataPacks = SessionDataPackManager()
        session::dataPacks.forceSet(dataPacks)
        val source = ResourceLocation.of("test:geo/zombie.geo.json")
        val assets = MemoryAssetsManager()
        assets.push(
            source,
            requireNotNull(
                SkeletalLoaderTest::class.java.getResourceAsStream(
                    "/content_fidelity/multi-version/assets/test/geo/zombie.geo.json",
                ),
            ).readAll(),
        )
        val textureBytes = requireNotNull(
            SkeletalLoaderTest::class.java.getResourceAsStream(
                "/skins/7af7c07d1ded61b1d3312685b32e4568ffdda762ec8d808895cc329a93d606e0.png",
            ),
        ).readAll()
        val baseTexture = ResourceLocation.of("test:textures/entity/clockwork_zombie/base.png")
        val variantTexture = ResourceLocation.of("test:textures/entity/clockwork_zombie/variant.png")
        val layerTexture = ResourceLocation.of("test:textures/entity/zombie_glow.png")
        assets.push(ResourceLocation.of("test:textures/__content/geometry.zombie.png"), textureBytes)
        assets.push(baseTexture, textureBytes)
        assets.push(variantTexture, textureBytes)
        assets.push(layerTexture, textureBytes)
        session.assets.add(assets)
        val identity = SkeletalContentIdentity(source, SkeletalContentFormat.GECKOLIB, "geometry.zombie")
        val entity = ResourceLocation.of("test:clockwork_zombie")
        val route = GeckoLibEntityModelRegistry.register("loader-test", entity, identity)
        val blockRoute = GeckoLibBlockEntityModelRegistry.register("loader-test", entity, identity)
        val itemRoute = GeckoLibItemModelRegistry.register("loader-test", entity, identity)
        val armorRoute = GeckoLibArmorModelRegistry.register("loader-test", entity, identity)
        val textureResolver = GeckoLibEntityTextureRegistry.register(
            "loader-test",
            identity,
            GeckoLibEntityTextureDefinition(
                baseTexture,
                setOf(baseTexture, variantTexture),
                GeckoLibEntityTextureSelector { state ->
                    if (state.int(19) == 2) variantTexture else baseTexture
                },
            ),
        )
        val renderLayer = GeckoLibRenderLayerRegistry.register(
            "loader-test",
            identity,
            listOf(
                GeckoLibRenderLayerDefinition(
                    name = "glow",
                    texture = layerTexture,
                    blend = GeckoLibRenderLayerBlend.ADDITIVE,
                    fullBright = true,
                ),
            ),
        )
        try {
            session.contentFidelity.reload {
                ContentFidelityLoader(session.assets, dataPacks).prepare()
            }
            val loader = ModelLoader(context)
            loader.skeletal.registerContentFidelity()

            assertEquals(
                loader.skeletal.contentModel(entity),
                ResourceLocation.of("minosoft:content/test/geo/zombie.geo.json/geometry.zombie.smodel"),
            )
            assertEquals(
                loader.skeletal.contentModel(SkeletalModelTarget.BLOCK_ENTITY, entity),
                ResourceLocation.of("minosoft:content/test/geo/zombie.geo.json/geometry.zombie.smodel"),
            )
            assertEquals(
                loader.skeletal.contentModel(SkeletalModelTarget.ITEM, entity),
                ResourceLocation.of("minosoft:content/test/geo/zombie.geo.json/geometry.zombie.smodel"),
            )
            assertEquals(
                loader.skeletal.contentModel(SkeletalModelTarget.ARMOR, entity),
                ResourceLocation.of("minosoft:content/test/geo/zombie.geo.json/geometry.zombie.smodel"),
            )
            loader.skeletal.load(SimpleLatch(0))
            context.textures.static.load(SimpleLatch(0))
            context.textures.static.upload(SimpleLatch(0))
            loader.skeletal.bake(SimpleLatch(0))
            val baked = requireNotNull(
                loader.skeletal[ResourceLocation.of("minosoft:content/test/geo/zombie.geo.json/geometry.zombie.smodel")],
            )
            assertTrue(baked.preview.quads.isNotEmpty())
            assertSame(loader.skeletal.previewModel(entity), baked)
            assertTrue(loader.skeletal.previewTextures(entity, baked).isNotEmpty())
            assertEquals(baked.entityTextureBase, baseTexture)
            assertNotNull(baked.geckoEntityTextureRegistrationId)
            assertEquals(
                baked.entityTextureLayers.getValue(baseTexture).meshes.keys,
                setOf(baseTexture, variantTexture),
            )
            val textureLayer = baked.entityTextureLayers.getValue(baseTexture)
            assertEquals(textureLayer.geckoFaceNormalSources.keys, textureLayer.meshes.keys)
            assertEquals(textureLayer.geckoLocalPositionMeshes.keys, textureLayer.meshes.keys)
            assertTrue(baked.geckoFaceNormalSources.isEmpty(), "The base mesh excludes the independently selectable material")
            assertSame(baked.geckoNormalSourcesFor(baked.mesh), baked.geckoFaceNormalSources)
            for ((textureName, mesh) in textureLayer.meshes) {
                val sources = requireNotNull(baked.geckoNormalSourcesFor(mesh))
                assertSame(sources, textureLayer.geckoFaceNormalSources.getValue(textureName))
                assertTrue(sources.isNotEmpty())
                assertEquals(sources.size * 4, (mesh.buffer as DummyVertexBuffer).vertices)
                assertEquals(sources.map { it.firstVertex }, sources.indices.map { it * 4 })
                assertEquals(textureLayer.geckoLocalPositionMeshes.getValue(textureName).buffer.vertices, mesh.buffer.vertices)
                assertSame(baked.geckoLocalPositionMeshFor(mesh), textureLayer.geckoLocalPositionMeshes.getValue(textureName))
            }
            assertEquals(textureLayer.geckoFaceNormalSources.getValue(baseTexture), textureLayer.geckoFaceNormalSources.getValue(variantTexture))
            val retainedGlow = baked.renderLayers.getValue("glow")
            assertSame(baked.geckoNormalSourcesFor(retainedGlow.mesh), retainedGlow.geckoFaceNormalSources)
            assertTrue(retainedGlow.geckoFaceNormalSources.isNotEmpty())
            val localGlow = requireNotNull(retainedGlow.geckoLocalPositionMesh)
            assertSame(baked.geckoLocalPositionMeshFor(retainedGlow.mesh), localGlow)
            assertEquals(localGlow.buffer.vertices, retainedGlow.mesh.buffer.vertices)
            assertEquals(retainedGlow.geckoFaceNormalSources.size * 4, (retainedGlow.mesh.buffer as DummyVertexBuffer).vertices)
            assertEquals(retainedGlow.geckoFaceNormalSources, textureLayer.geckoFaceNormalSources.getValue(baseTexture))
            val selectedEntity = requireNotNull(createEntity(session, Pig))
            selectedEntity.data[19] = 2
            assertEquals(
                loader.skeletal.entityTextures(selectedEntity, baked).getValue(baseTexture).base,
                variantTexture,
            )
            val passes = baked.inspectDrawPasses(loader.skeletal.entityTextures(selectedEntity, baked))
            assertEquals(passes.baseVertices, 0)
            assertEquals(passes.selectedTexturePasses, 1)
            assertTrue(passes.selectedTextureVertices > 0)
            assertEquals(passes.geometryPasses, 1)
            assertEquals(passes.emissivePasses, 0)
            assertEquals(passes.geckoLayerCandidates, 1)
            assertEquals(baked.renderLayers.getValue("glow").blend, SkeletalRenderLayerBlend.ADDITIVE)
            assertEquals(baked.renderLayers.getValue("glow").fullBright, true)

            route.close()
            assertEquals(loader.skeletal.contentModel(entity), null)
            blockRoute.close()
            assertEquals(loader.skeletal.contentModel(SkeletalModelTarget.BLOCK_ENTITY, entity), null)
            loader.skeletal.unload()
            assertEquals(localGlow.state, de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.UNLOADED)
            assertTrue(textureLayer.geckoLocalPositionMeshes.values.all { it.state == de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.UNLOADED })
        } finally {
            renderLayer.close()
            textureResolver.close()
            armorRoute.close()
            itemRoute.close()
            blockRoute.close()
            route.close()
            session.contentFidelity.close()
            parser.close()
        }
    }

    fun `Gecko automatic glow textures are baked and reloaded transactionally`() {
        fun png(markedX: Int?): ByteArray {
            val image = java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            for (y in 0..1) for (x in 0..1) image.setRGB(x, y, if (markedX == null) 0xff336699.toInt() else if (x == markedX && y == 0) 0xffffffff.toInt() else 0)
            return java.io.ByteArrayOutputStream().also { check(javax.imageio.ImageIO.write(image, "png", it)) }.toByteArray()
        }
        val parser = SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
        val context = createContext()
        val session = context.session
        val dataPacks = SessionDataPackManager()
        session::dataPacks.forceSet(dataPacks)
        context::thread.forceSet(Thread.currentThread())
        val framebuffer = FramebufferManager::class.java.allocate()
        framebuffer::main.forceSet(MainWorldTarget::class.java.allocate())
        context::framebuffer.forceSet(framebuffer)
        context::renderer.forceSet(RendererManager(context))
        val modelLoader = ModelLoader(context)
        context::models.forceSet(modelLoader)
        val source = ResourceLocation.of("test:geo/zombie.geo.json")
        val base = ResourceLocation.of("test:textures/entity/glow_test.png")
        val mask = ResourceLocation.of("test:textures/entity/glow_test_glowmask.png")
        val baseDerived = ResourceLocation.of("test:__minosoft_gecko_glow/textures/entity/glow_test_base.png")
        val glowDerived = ResourceLocation.of("test:__minosoft_gecko_glow/textures/entity/glow_test_glow.png")
        val assets = MemoryAssetsManager()
        assets.push(source, requireNotNull(javaClass.getResourceAsStream("/content_fidelity/multi-version/assets/test/geo/zombie.geo.json")).readAll())
        assets.push(ResourceLocation.of("test:textures/__content/geometry.zombie.png"), png(null))
        assets.push(base, png(null)); assets.push(mask, png(0))
        session.assets.add(assets)
        val identity = SkeletalContentIdentity(source, SkeletalContentFormat.GECKOLIB, "geometry.zombie")
        val entity = ResourceLocation.of("test:glow_zombie")
        val route = GeckoLibEntityModelRegistry.register("glow-loader-test", entity, identity)
        val texture = GeckoLibEntityTextureRegistry.register("glow-loader-test", identity, GeckoLibEntityTextureDefinition(base, setOf(base)))
        val layer = GeckoLibRenderLayerRegistry.register("glow-loader-test", identity, listOf(
            GeckoLibRenderLayerDefinition("auto", base, GeckoLibRenderLayerBlend.TRANSLUCENT, fullBright = true, autoGlowMask = true),
        ))
        try {
            session.contentFidelity.reload { ContentFidelityLoader(session.assets, dataPacks).prepare() }
            modelLoader.skeletal.registerContentFidelity()
            modelLoader.skeletal.load(SimpleLatch(0))
            context.textures.static.load(SimpleLatch(0)); context.textures.static.upload(SimpleLatch(0))
            modelLoader.skeletal.bake(SimpleLatch(0)); modelLoader.skeletal.upload()
            val name = requireNotNull(modelLoader.skeletal.contentModel(entity))
            val first = requireNotNull(modelLoader.skeletal[name])
            assertTrue(first.renderLayers.getValue("auto").autoGlowMask)
            val initialBase = requireNotNull(context.textures.static[baseDerived])
            val initialGlow = requireNotNull(context.textures.static[glowDerived])
            assertEquals(initialBase.data.buffer.getA(0, 0), 0)
            assertEquals(initialGlow.data.buffer.getA(0, 0), 255)
            assertEquals(initialGlow.data.buffer.getA(1, 0), 0)
            assertSame(first.entityTextureLayers.getValue(base).previewTextures.getValue(base), initialBase)
            val baseLayer = first.entityTextureLayers.getValue(base)
            val unsplitKey = requireNotNull(baseLayer.autoGlowFallbacks[base])
            assertEquals(baseLayer.textureForDraw(base, true), base)
            assertEquals(baseLayer.textureForDraw(base, false), unsplitKey)
            assertSame(baseLayer.previewTextures[unsplitKey], context.textures.static[base])
            assertTrue(modelLoader.skeletal.previewTextures(entity, first).values.any { it === context.textures.static[base] })
            assets.push(mask, png(1))
            assertThrows(ContentReloadRejectedException::class.java) { modelLoader.skeletal.reloadContentFidelityForAcceptance(ContentReloadRejectionPoint.AFTER_PUBLICATION) }
            assertSame(context.textures.static[baseDerived], initialBase)
            assertSame(context.textures.static[glowDerived], initialGlow)
            modelLoader.skeletal.reloadContentFidelity()
            val refreshedBase = requireNotNull(context.textures.static[baseDerived])
            val refreshedGlow = requireNotNull(context.textures.static[glowDerived])
            assertNotSame(refreshedBase, initialBase); assertNotSame(refreshedGlow, initialGlow)
            assertEquals(refreshedBase.data.buffer.getA(0, 0), 255)
            assertEquals(refreshedBase.data.buffer.getA(1, 0), 0)
            assertEquals(refreshedGlow.data.buffer.getA(0, 0), 0)
            assertEquals(refreshedGlow.data.buffer.getA(1, 0), 255)
            val second = requireNotNull(modelLoader.skeletal[name])
            assets.push(mask, png(-1))
            assertThrows(IllegalArgumentException::class.java) { modelLoader.skeletal.reloadContentFidelity() }
            assertSame(modelLoader.skeletal[name], second)
            assertSame(context.textures.static[baseDerived], refreshedBase)
            assertSame(context.textures.static[glowDerived], refreshedGlow)
            val retained = second.createInstance(context)
            try {
                assertNotNull(retained.geckoAnimation.renderLayer("auto"))
                val secondLayer = second.entityTextureLayers.getValue(base)
                assertEquals(secondLayer.textureForDraw(base, retained.geckoAnimation.renderLayer("auto") != null), base)
                layer.close()
                assertEquals(retained.geckoAnimation.renderLayer("auto"), null)
                assertEquals(secondLayer.textureForDraw(base, retained.geckoAnimation.renderLayer("auto") != null), secondLayer.autoGlowFallbacks[base])
            } finally { retained.drop() }
            modelLoader.skeletal.unload()
        } finally {
            layer.close(); texture.close(); route.close(); session.contentFidelity.close(); parser.close()
        }
    }

    fun `Naturalist alligator automatic glow route bakes upstream texture outputs`() {
        skipWithout("gecko.naturalistAlligatorGlowOutput")
        val root = java.nio.file.Path.of(requireNotNull(System.getProperty("gecko.naturalistAlligatorGeometry")))
        val reference = java.nio.file.Path.of(requireNotNull(System.getProperty("gecko.naturalistAlligatorGlowOutput")))
        val manifest = de.bixilon.minosoft.util.json.Jackson.MAPPER.readTree(root.resolve("manifest.json").toFile())
        fun input(name: String): ByteArray {
            val bytes = java.nio.file.Files.readAllBytes(root.resolve(name))
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            check(manifest["files"][name].asText() == hash) { "Snapshot hash mismatch: $name" }
            return bytes
        }
        val parser = SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
        val context = createContext()
        val session = context.session
        val dataPacks = SessionDataPackManager(); session::dataPacks.forceSet(dataPacks)
        val source = ResourceLocation.of("naturalist:geo/entity/alligator.geo.json")
        val base = ResourceLocation.of("naturalist:textures/entity/alligator/alligator.png")
        val mask = ResourceLocation.of("naturalist:textures/entity/alligator/alligator_glowmask.png")
        val baseDerived = ResourceLocation.of("naturalist:__minosoft_gecko_glow/textures/entity/alligator/alligator_base.png")
        val glowDerived = ResourceLocation.of("naturalist:__minosoft_gecko_glow/textures/entity/alligator/alligator_glow.png")
        val assets = MemoryAssetsManager()
        assets.push(source, input("fixture.geo.json")); assets.push(base, input("textures/texture-01.png")); assets.push(mask, input("glowmask.png"))
        assets.push(ResourceLocation.of("naturalist:animations/alligator.rp_anim.json"), input("fixture.animation.json"))
        session.assets.add(assets)
        val identity = SkeletalContentIdentity(source, SkeletalContentFormat.GECKOLIB, "geometry.sf_nba.alligator")
        val entity = ResourceLocation.of("naturalist:alligator")
        val route = GeckoLibEntityModelRegistry.register("alligator-glow-acceptance", entity, identity)
        val texture = GeckoLibEntityTextureRegistry.register("alligator-glow-acceptance", identity, GeckoLibEntityTextureDefinition(base, setOf(base)))
        val layer = GeckoLibRenderLayerRegistry.register("alligator-glow-acceptance", identity, listOf(
            GeckoLibRenderLayerDefinition("auto", base, GeckoLibRenderLayerBlend.TRANSLUCENT, fullBright = true, autoGlowMask = true),
        ))
        try {
            session.contentFidelity.reload { ContentFidelityLoader(session.assets, dataPacks).prepare() }
            val loader = ModelLoader(context)
            loader.skeletal.registerContentFidelity(); loader.skeletal.load(SimpleLatch(0))
            context.textures.static.load(SimpleLatch(0)); context.textures.static.upload(SimpleLatch(0))
            loader.skeletal.bake(SimpleLatch(0))
            val model = requireNotNull(loader.skeletal[requireNotNull(loader.skeletal.contentModel(entity))])
            assertTrue(model.renderLayers.getValue("auto").autoGlowMask)
            for ((resource, expectedName) in listOf(baseDerived to "upstream-base.png", glowDerived to "upstream-glow.png")) {
                val actual = requireNotNull(context.textures.static[resource]).data.buffer
                val expected = requireNotNull(javax.imageio.ImageIO.read(reference.resolve(expectedName).toFile()))
                assertEquals(actual.size.x, expected.width); assertEquals(actual.size.y, expected.height)
                for (y in 0 until expected.height) for (x in 0 until expected.width) {
                    val value = (actual.getA(x, y) shl 24) or (actual.getR(x, y) shl 16) or (actual.getG(x, y) shl 8) or actual.getB(x, y)
                    assertEquals(value, expected.getRGB(x, y), "$resource pixel $x,$y")
                }
            }
            assertSame(model.entityTextureLayers.getValue(base).previewTextures.getValue(base), context.textures.static[baseDerived])
            assertTrue(loader.skeletal.previewTextures(entity, model).values.any { it === context.textures.static[base] }, "Preview must retain the unsplit base when it does not draw the glow layer")
            loader.skeletal.unload()
        } finally {
            layer.close(); texture.close(); route.close(); session.contentFidelity.close(); parser.close()
        }
    }

    fun `Naturalist firefly route bakes and switches retained layers`() {
        skipWithout("gecko.naturalistGeometry")
        val root = java.nio.file.Path.of(requireNotNull(System.getProperty("gecko.naturalistGeometry")))
        val manifest = de.bixilon.minosoft.util.json.Jackson.MAPPER.readTree(root.resolve("manifest.json").toFile())
        fun input(name: String): ByteArray {
            val bytes = java.nio.file.Files.readAllBytes(root.resolve(name))
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            check(manifest["files"][name].asText() == hash) { "Snapshot hash mismatch: $name" }
            return bytes
        }
        val parser = SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
        val context = createContext()
        val session = context.session
        val dataPacks = SessionDataPackManager(); session::dataPacks.forceSet(dataPacks)
        val assets = MemoryAssetsManager()
        assets.push(ResourceLocation.of("naturalist:geo/entity/firefly.geo.json"), input("fixture.geo.json"))
        assets.push(ResourceLocation.of("naturalist:animations/firefly.rp_anim.json"), input("fixture.animation.json"))
        assets.push(ResourceLocation.of("naturalist:textures/entity/firefly/firefly.png"), input("textures/texture-01.png"))
        val glow = ResourceLocation.of("naturalist:textures/entity/firefly/glow.png")
        val glowBytes = input("glow.png"); assets.push(glow, glowBytes)
        session.assets.add(assets)
        val metadata = FabricMetadata(
            id = "naturalist", version = "5.0.0-pre.4", name = "Naturalist", environment = "*",
            entrypoints = setOf("main", "client"), dependencies = emptyMap(), provides = emptySet(), mixins = 2,
            accessWidener = null, nestedJarPaths = listOf("META-INF/jars/midnightlib-1.5.3-fabric.jar", "META-INF/jars/cloth-config-fabric-13.0.138-fabric.jar"),
            source = root.toString(),
        )
        val scope = FabricRegistrationScope()
        try {
            NaturalistCompatibilityAdapter.activate(FabricModProbe(metadata, emptySet(), NaturalistCompatibilityAdapter), scope)
            session.contentFidelity.reload { ContentFidelityLoader(session.assets, dataPacks).prepare() }
            val loader = ModelLoader(context)
            loader.skeletal.registerContentFidelity(); loader.skeletal.load(SimpleLatch(0))
            context.textures.static.load(SimpleLatch(0)); context.textures.static.upload(SimpleLatch(0))
            loader.skeletal.bake(SimpleLatch(0))
            val entity = ResourceLocation.of("naturalist:firefly")
            val model = requireNotNull(loader.skeletal[requireNotNull(loader.skeletal.contentModel(entity))])
            assertEquals(model.renderLayers.keys, setOf("glow_unlit", "glow_lit"))
            assertEquals(model.renderLayers.getValue("glow_unlit").blend, SkeletalRenderLayerBlend.CUTOUT_NO_CULL)
            assertEquals(model.renderLayers.getValue("glow_lit").blend, SkeletalRenderLayerBlend.EYES)
            val expected = requireNotNull(javax.imageio.ImageIO.read(glowBytes.inputStream()))
            val actual = requireNotNull(context.textures.static[glow]).data.buffer
            assertEquals(actual.size.x, expected.width); assertEquals(actual.size.y, expected.height)
            for (y in 0 until expected.height) for (x in 0 until expected.width) {
                val pixel = (actual.getA(x, y) shl 24) or (actual.getR(x, y) shl 16) or (actual.getG(x, y) shl 8) or actual.getB(x, y)
                assertEquals(pixel, expected.getRGB(x, y), "Firefly glow pixel $x,$y")
            }
            val retained = model.createInstance(context)
            var testSkeletalManager: SkeletalManager? = null
            try {
                for (ticks in listOf(-1, 0, 1, 40)) {
                    val state = GeckoLibAnimationState(0f, data = retained.geckoAnimation.resolveTrackedData { index -> if (index == 17) ticks else null })
                    retained.geckoAnimation.updateState(state)
                    assertEquals(retained.geckoAnimation.renderLayer("glow_unlit") != null, ticks <= 0)
                    assertEquals(retained.geckoAnimation.renderLayer("glow_lit") != null, ticks > 0)
                }
                context::models.forceSet(loader)
                val entities = EntityRendererTestUtil.create()
                context::camera.forceSet(entities.context.camera)
                context::light.forceSet(entities.context.light)
                val skeletalManager = SkeletalManager(context)
                testSkeletalManager = skeletalManager
                context::skeletal.forceSet(skeletalManager)
                context::thread.forceSet(Thread.currentThread())
                entities::context.forceSet(context)
                val proxy = with(EntityRendererTestUtil) { entities.createEntity(Pig) }
                val renderer = object : EntityRenderer<Pig>(entities, proxy) {}
                val feature = SkeletalFeature(renderer, retained)
                assertTrue(EntityLayer.Translucent in feature.additionalLayers)
                model.load()
                feature.prepare()
                val unlitBuffer = model.renderLayers.getValue("glow_unlit").mesh.buffer as DummyVertexBuffer
                val litBuffer = model.renderLayers.getValue("glow_lit").mesh.buffer as DummyVertexBuffer
                val baseBuffer = model.entityTextureLayers.values.single().meshes.values.single().buffer as DummyVertexBuffer
                for (ticks in listOf(0, 1, 0)) {
                    proxy.data[17] = ticks
                    feature.update(kotlin.time.Duration.ZERO)
                    assertEquals(retained.geckoAnimation.renderLayer("glow_unlit") != null, ticks <= 0)
                    assertEquals(retained.geckoAnimation.renderLayer("glow_lit") != null, ticks > 0)
                    val unlitBefore = unlitBuffer.drawCount
                    val litBefore = litBuffer.drawCount
                    val baseBefore = baseBuffer.drawCount
                    feature.drawLayer(EntityLayer.Opaque)
                    assertFalse(skeletalManager.shader.eyesFog, "Opaque and cutout draws must reset eyes fog")
                    assertEquals(baseBuffer.drawCount - baseBefore, 1)
                    assertEquals(unlitBuffer.drawCount - unlitBefore, if (ticks <= 0) 1 else 0)
                    assertEquals(litBuffer.drawCount - litBefore, 0)
                    feature.drawLayer(EntityLayer.Translucent)
                    assertEquals(skeletalManager.shader.eyesFog, ticks > 0, "Eyes fog follows the selected firefly layer")
                    assertEquals(baseBuffer.drawCount - baseBefore, 1)
                    assertEquals(unlitBuffer.drawCount - unlitBefore, if (ticks <= 0) 1 else 0)
                    assertEquals(litBuffer.drawCount - litBefore, if (ticks > 0) 1 else 0)
                }
                scope.close()
                assertEquals(retained.geckoAnimation.renderLayer("glow_unlit"), null)
                assertEquals(retained.geckoAnimation.renderLayer("glow_lit"), null)
            } finally {
                if (retained.state == de.bixilon.minosoft.gui.rendering.skeletal.baked.SkeletalModelStates.LOADED) retained.unload() else retained.drop()
                testSkeletalManager?.let { org.lwjgl.system.MemoryUtil.memFree(it.buffer.data) }
            }
            loader.skeletal.unload()
        } finally { scope.close(); session.contentFidelity.close(); parser.close() }
    }

    fun `bake dummy model`() {
        val loader = createLoader()
        loader.loadDummyModel()
        loader.bake(SimpleLatch(0))
        val baked = loader[dummyModel]!!

        assertTrue(baked.preview.quads.isNotEmpty())
        assertEquals(baked.transform.children, mapOf("body" to BakedSkeletalTransform(1, Vec3f(0.0f, 0.5f, 0.0f), mapOf("head" to BakedSkeletalTransform(2, Vec3f(0.0f, 1.0f, 0.0f), emptyMap())))))
    }

    fun `content reload swaps uploaded models adds textures and rejects missing assets`() {
        val parser = SkeletalContentParsers.register(CEM_PARSER_REGISTRATION)
        val context = createContext()
        val session = context.session
        val dataPacks = SessionDataPackManager()
        session::dataPacks.forceSet(dataPacks)
        context::thread.forceSet(Thread.currentThread())
        val framebuffer = FramebufferManager::class.java.allocate()
        framebuffer::main.forceSet(MainWorldTarget::class.java.allocate())
        context::framebuffer.forceSet(framebuffer)
        context::renderer.forceSet(RendererManager(context))
        val modelLoader = ModelLoader(context)
        context::models.forceSet(modelLoader)
        val source = ResourceLocation.of("test:optifine/cem/zombie.jem")
        val texture = ResourceLocation.of("test:textures/__content/zombie.png")
        val assets = MemoryAssetsManager()
        session.assets.add(assets)
        val textureBytes = SkeletalLoaderTest::class.java.getResourceAsStream(
            "/skins/7af7c07d1ded61b1d3312685b32e4568ffdda762ec8d808895cc329a93d606e0.png",
        )!!.readAll()
        assets.push(texture, textureBytes)
        assets.push(source, cem(4))

        try {
            session.contentFidelity.reload {
                ContentFidelityLoader(session.assets, dataPacks).prepare()
            }
            modelLoader.skeletal.registerContentFidelity()
            val entity = session.contentFidelity.lease()!!.use { lease ->
                val content = lease.value.skeletal.values.flatten().single()
                ResourceLocation(content.source.namespace, content.source.path.substringAfterLast('/').substringBeforeLast('.'))
            }
            val modelName = requireNotNull(modelLoader.skeletal.contentModel(entity))
            modelLoader.skeletal.load(SimpleLatch(0))
            context.textures.static.load(SimpleLatch(0))
            context.textures.static.upload(SimpleLatch(0))
            modelLoader.skeletal.bake(SimpleLatch(0))
            modelLoader.skeletal.upload()
            val staticTextures =
                context.textures.static as de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyStaticTextureArray
            assertEquals(staticTextures.liveTextureSlots, 1)
            assertEquals(staticTextures.managedTextureSlots, 1)

            val first = modelLoader.skeletal[modelName]!!
            val retained = first.createInstance(context)
            retained.load()
            assertCemAbsolutePartRead(retained)

            assets.push(source, cem(6))
            assertThrows(ContentReloadRejectedException::class.java) {
                modelLoader.skeletal.reloadContentFidelityForAcceptance(ContentReloadRejectionPoint.AFTER_UPLOAD)
            }
            assertEquals(session.contentFidelity.generationId, 1L)
            assertSame(modelLoader.skeletal[modelName], first)
            assertEquals(staticTextures.liveUpdateResources, 0)
            assertEquals(staticTextures.rolledBackUpdates, 1)

            assertThrows(ContentReloadRejectedException::class.java) {
                modelLoader.skeletal.reloadContentFidelityForAcceptance(ContentReloadRejectionPoint.AFTER_PUBLICATION)
            }
            assertEquals(session.contentFidelity.generationId, 1L)
            assertSame(modelLoader.skeletal[modelName], first)
            assertEquals(modelLoader.skeletal.contentModel(entity), modelName)
            assertEquals(staticTextures.liveUpdateResources, 0)
            assertEquals(staticTextures.rolledBackUpdates, 2)

            assertEquals(modelLoader.skeletal.reloadContentFidelity(), 3L)
            val second = modelLoader.skeletal[modelName]!!
            assertNotSame(second, first)
            assertEquals(modelLoader.skeletal.contentModel(entity), modelName)
            assertThrows(IllegalStateException::class.java) { first.createInstance(context) }
            assertEquals(staticTextures.liveTextureSlots, 2)
            second.createInstance(context).also {
                assertCemAbsolutePartRead(it)
                it.drop()
            }

            val newTexture = ResourceLocation.of("test:textures/entity/new.png")
            assets.push(source, cem(8, texture = "textures/entity/new.png"))
            assertThrows(IllegalArgumentException::class.java) {
                modelLoader.skeletal.reloadContentFidelity()
            }
            assertEquals(session.contentFidelity.generationId, 3L)
            assertSame(modelLoader.skeletal[modelName], second)

            assets.push(
                newTexture,
                SkeletalLoaderTest::class.java.getResourceAsStream(
                    "/skins/7af7c07d1ded61b1d3312685b32e4568ffdda762ec8d808895cc329a93d606e0.png",
                )!!.readAll(),
            )
            assertEquals(modelLoader.skeletal.reloadContentFidelity(), 4L)
            val third = modelLoader.skeletal[modelName]!!
            assertNotSame(third, second)
            assertNotNull(context.textures.static[newTexture])

            retained.unload()
            context.textures.static.beginUpdate().close()
            assertEquals(staticTextures.liveTextureSlots, 1)
            assertEquals(staticTextures.managedTextureSlots, 1)
            modelLoader.skeletal.unload()
            session.contentFidelity.close()
            context.textures.static.beginUpdate().close()
            assertEquals(staticTextures.liveTextureSlots, 0)
            assertEquals(staticTextures.managedTextureSlots, 0)
        } finally {
            session.contentFidelity.close()
            parser.close()
        }
    }

    fun `static texture update rolls published names back and commits replacements`() {
        val context = createContext()
        val array = context.textures.static
        val dummy = array as de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyStaticTextureArray
        val originalName = ResourceLocation.of("test:textures/original.png")
        val addedName = ResourceLocation.of("test:textures/added.png")
        val original = array.create(originalName, loader = DummyTextureLoader)
        array.load(SimpleLatch(0))
        array.upload(SimpleLatch(0))
        val originalGeneration = array.retainGeneration(listOf(original))

        array.beginUpdate().use { update ->
            val replacement = update.resolve(originalName, loader = DummyTextureLoader)
            update.resolve(addedName, loader = DummyTextureLoader)
            update.upload()
            update.publish()
            assertSame(array[originalName], replacement)
            assertEquals(array[addedName] != null, true)
        }
        assertSame(array[originalName], original)
        assertEquals(array[addedName], null)
        assertEquals(dummy.liveUpdateResources, 0)
        assertEquals(dummy.rolledBackUpdates, 1)

        lateinit var generation: AutoCloseable
        val replacement = array.beginUpdate().let { update ->
            val candidate = update.resolve(originalName, loader = DummyTextureLoader)
            update.resolve(addedName, loader = DummyTextureLoader)
            update.upload()
            update.publish()
            generation = update.complete()
            candidate
        }
        assertSame(array[originalName], replacement)
        assertEquals(array[addedName] != null, true)
        assertEquals(dummy.liveUpdateResources, 0)
        assertEquals(dummy.completedUpdates, 1)
        originalGeneration.close()
        generation.close()
        array.beginUpdate().close()
        assertEquals(array[originalName], null)
        assertEquals(array[addedName], null)
        assertEquals(dummy.managedTextureSlots, 0)
    }

    fun `repeated static texture generations keep transaction and slot counts bounded`() {
        val context = createContext()
        val array = context.textures.static
        val dummy = array as de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyStaticTextureArray
        val name = ResourceLocation.of("test:textures/reloaded.png")
        array.load(SimpleLatch(0))
        array.upload(SimpleLatch(0))

        var previous: AutoCloseable? = null
        repeat(32) {
            val current = array.beginUpdate().let { update ->
                update.resolve(name, loader = DummyTextureLoader)
                update.upload()
                update.publish()
                update.complete()
            }
            previous?.close()
            previous = current

            assertEquals(0, dummy.liveUpdateResources)
            assertEquals(1, dummy.liveTextureSlots)
            assertTrue(dummy.managedTextureSlots <= 2)
            assertTrue(dummy.freeTextureSlots <= 1)
        }

        previous?.close()
        array.beginUpdate().close()
        assertEquals(0, dummy.liveTextureSlots)
        assertEquals(0, dummy.freeTextureSlots)
        assertEquals(0, dummy.managedTextureSlots)
        assertEquals(32, dummy.completedUpdates)
    }

    fun `native skeletal feature materials select independent ETF layers`() {
        val context = createContext()
        val session = context.session
        session::dataPacks.forceSet(SessionDataPackManager())
        val modelLoader = ModelLoader(context)
        context::models.forceSet(modelLoader)
        context::thread.forceSet(Thread.currentThread())
        val framebuffer = FramebufferManager::class.java.allocate()
        framebuffer::main.forceSet(MainWorldTarget::class.java.allocate())
        context::framebuffer.forceSet(framebuffer)
        context::renderer.forceSet(RendererManager(context))
        val assets = MemoryAssetsManager()
        session.assets.add(assets)
        val png = SkeletalLoaderTest::class.java.getResourceAsStream(
            "/skins/7af7c07d1ded61b1d3312685b32e4568ffdda762ec8d808895cc329a93d606e0.png",
        )!!.readAll()
        val pig = ResourceLocation.of("minecraft:textures/entity/pig/pig.png")
        val pigEmissive = ResourceLocation.of("minecraft:textures/entity/pig/pig_e.png")
        val saddle = ResourceLocation.of("minecraft:textures/entity/pig/pig_saddle.png")
        val saddleEmissive = ResourceLocation.of("minecraft:textures/entity/pig/pig_saddle_e.png")
        val saddledModel = minecraft("entities/pig/saddled").sModel()
        listOf(pig, pigEmissive, saddle, saddleEmissive).forEach { assets.push(it, png) }
        assets.push(
            saddledModel,
            SkeletalLoaderTest::class.java.getResourceAsStream("/assets/minecraft/models/entities/pig/saddled.smodel")!!.readAll(),
        )

        session.contentFidelity.reload {
            ContentFidelityLoader(session.assets).prepare()
        }
        try {
            modelLoader.skeletal.registerContentFidelity()
            modelLoader.skeletal.register(saddledModel)
            modelLoader.skeletal.load(SimpleLatch(0))
            context.textures.static.load(SimpleLatch(0))
            context.textures.static.upload(SimpleLatch(0))
            modelLoader.skeletal.bake(SimpleLatch(0))
            modelLoader.skeletal.upload()

            val baked = modelLoader.skeletal[saddledModel]!!
            assertTrue(baked.preview.quads.isNotEmpty())
            assertEquals(baked.entityTextureBase, null)
            assertEquals(baked.entityTextureLayers.keys, setOf(pig, saddle))
            assertEquals(baked.entityTextureLayers.getValue(pig).meshes.keys, setOf(pig, pigEmissive))
            assertEquals(baked.entityTextureLayers.getValue(saddle).meshes.keys, setOf(saddle, saddleEmissive))
            assertNotNull(baked.contentLease)

            val retained = baked.createInstance(context)
            retained.load()
            val pigBlink = ResourceLocation.of("minecraft:textures/entity/pig/pig_blink.png")
            val pigBlinkEmissive = ResourceLocation.of("minecraft:textures/entity/pig/pig_blink_e.png")
            val pigBlink2 = ResourceLocation.of("minecraft:textures/entity/pig/pig_blink2.png")
            val pigBlink2Emissive = ResourceLocation.of("minecraft:textures/entity/pig/pig_blink2_e.png")
            listOf(pigBlink, pigBlinkEmissive, pigBlink2, pigBlink2Emissive).forEach { assets.push(it, png) }
            assertEquals(modelLoader.skeletal.reloadContentFidelity(), 2L)
            val reloaded = modelLoader.skeletal[saddledModel]!!
            assertNotSame(reloaded, baked)
            assertEquals(
                reloaded.entityTextureLayers.getValue(pig).meshes.keys,
                setOf(pig, pigEmissive, pigBlink, pigBlinkEmissive, pigBlink2, pigBlink2Emissive),
            )
            assertEquals(reloaded.entityTextureLayers.getValue(saddle).meshes.keys, setOf(saddle, saddleEmissive))

            val entity = requireNotNull(createEntity(session, Pig))
            entity.startInit()
            val half = modelLoader.skeletal.entityTextures(entity, reloaded, tick = 0L)
            assertEquals(half.getValue(pig).blinkState, EntityTextureBlinkState.HALF)
            assertEquals(half.getValue(pig).base, pigBlink2)
            assertEquals(half.getValue(pig).emissive, pigBlink2Emissive)
            assertEquals(half.getValue(saddle).base, saddle)
            assertEquals(half.getValue(saddle).emissive, saddleEmissive)
            reloaded.inspectDrawPasses(half).let { passes ->
                assertEquals(passes.baseVertices, 0)
                assertEquals(passes.selectedTexturePasses, 2)
                assertTrue(passes.selectedTextureVertices > 0)
                assertEquals(passes.emissivePasses, 2)
                assertTrue(passes.emissiveVertices > 0)
                assertEquals(passes.geometryPasses, 2)
                assertEquals(passes.knownDrawPasses, 4)
            }

            val closed = modelLoader.skeletal.entityTextures(entity, reloaded, tick = 1L)
            assertEquals(closed.getValue(pig).blinkState, EntityTextureBlinkState.CLOSED)
            assertEquals(closed.getValue(pig).base, pigBlink)
            assertEquals(closed.getValue(pig).emissive, pigBlinkEmissive)

            val open = modelLoader.skeletal.entityTextures(entity, reloaded, tick = 3L)
            assertEquals(open.getValue(pig).blinkState, EntityTextureBlinkState.OPEN)
            assertEquals(open.getValue(pig).base, pig)
            assertEquals(open.getValue(pig).emissive, pigEmissive)

            assertThrows(IllegalStateException::class.java) { baked.createInstance(context) }
            retained.unload()
            modelLoader.skeletal.unload()
        } finally {
            session.contentFidelity.close()
        }
    }

    private fun cem(size: Int, texture: String? = null): String {
        val rootTexture = texture?.let { ",\"texture\":\"$it\"" }.orEmpty()
        return """{"textureSize":[64,64]$rootTexture,"models":[{"id":"body","part":"body","translate":[4,0,0],"boxes":[{"coordinates":[0,0,0,$size,$size,$size],"textureOffset":[0,0]}],"animations":[{"this.ry":"this.tx / 16"}]}]}"""
    }

    private fun assertCemAbsolutePartRead(instance: de.bixilon.minosoft.gui.rendering.skeletal.instance.SkeletalInstance) {
        instance.transform.reset()
        instance.cemExpression.draw()
        assertEquals(
            instance.transform["body"]!!.matrix[0, 0],
            cos(0.25f),
            0.0001f,
        )
    }
}
