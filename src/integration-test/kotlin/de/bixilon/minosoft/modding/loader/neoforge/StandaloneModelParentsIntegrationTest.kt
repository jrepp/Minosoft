/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.assets.multi.PriorityAssetsManager
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.loader.ModelData
import de.bixilon.minosoft.gui.rendering.models.raw.light.GUILights
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path
import java.util.zip.ZipFile

/** Exercises real parent resolution without a proprietary base asset archive. */
class StandaloneModelParentsIntegrationTest {
    private fun authoredParents(): MemoryAssetsManager = MemoryAssetsManager().also { assets ->
        for (name in listOf("block/cube_bottom_top", "block/fence_post", "item/generated", "item/handheld")) {
            val path = "models/$name.json"
            val content = requireNotNull(javaClass.getResourceAsStream("/assets/minecraft/$path")).use { it.readBytes().decodeToString() }
            assets.push(ResourceLocation.of("minecraft:$path"), content)
        }
    }

    @Test
    fun `generated builtin resolves without a file and ordinary missing models remain audited`() {
        val files = MemoryAssetsManager()
        files.push(ResourceLocation.of("test:models/item/flat.json"), """{"parent":"minecraft:item/generated","textures":{"layer0":"test:item/flat"}}""")
        val rig = NativeSpriteTestRig(PriorityAssetsManager(files, authoredParents()))
        val model = requireNotNull(rig.items.loadItem(ResourceLocation.of("test:item/flat")))
        assertEquals(model.guiLight, GUILights.FRONT)
        assertFalse(model.hasGeometry)
        assertEquals(model.textures?.get("layer0"), ResourceLocation.of("test:textures/item/flat.png"))
        assertTrue(rig.gui.context.contentAssetAudit.snapshot().entries.isEmpty())
        assertNull(rig.items.loadItem(ResourceLocation.of("test:item/missing")))
        assertEquals(rig.gui.context.contentAssetAudit.snapshot().entries.single().resource, "test:models/item/missing.json")
    }

    @Test
    fun `selected resource pack can override an authored common parent`() {
        val files = MemoryAssetsManager()
        files.push(ResourceLocation.of("minecraft:models/item/generated.json"), """{"parent":"minecraft:builtin/generated","gui_light":"side"}""")
        files.push(ResourceLocation.of("test:models/item/flat.json"), """{"parent":"minecraft:item/generated","textures":{"layer0":"test:item/flat"}}""")
        val rig = NativeSpriteTestRig(PriorityAssetsManager(files, authoredParents()))
        assertEquals(requireNotNull(rig.items.loadItem(ResourceLocation.of("test:item/flat"))).guiLight, GUILights.SIDE)
        assertTrue(rig.gui.context.contentAssetAudit.snapshot().entries.isEmpty())
    }

    @Test
    fun `original Mekanism common parent children retain geometry textures and generated icons`() {
        val root = System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")?.let(Path::of)
            ?: throw SkipException("Set exact prepared NeoForge pack")
        val pack = NeoForgePackPreflight.inspect(root)
        val parents = setOf("minecraft:block/cube_bottom_top", "minecraft:block/fence_post", "minecraft:item/generated", "minecraft:item/handheld")
        var blocks = 0
        var items = 0
        for (source in pack.sources) ZipFile(source.path.toFile()).use { zip ->
            val files = MemoryAssetsManager()
            val children = mutableListOf<Pair<ResourceLocation, String>>()
            for (entry in zip.entries()) {
                val path = entry.name
                if (!path.startsWith("assets/") || !path.contains("/models/") || !path.endsWith(".json")) continue
                val id = ResourceLocation.of(path.removePrefix("assets/").replaceFirst('/', ':'))
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                files.push(id, bytes.decodeToString())
                val data = ModelData.read(bytes.inputStream())
                val parent = data["parent"]?.toString()?.let { ResourceLocation.of(it).toString() }
                val sprite = (data["textures"] as? Map<*, *>)?.get("layer0") != null
                if (parent in parents && data["loader"] == null && (parent!!.contains(":block/") || sprite)) children += id to requireNotNull(parent)
            }
            val rig = NativeSpriteTestRig(PriorityAssetsManager(files, authoredParents()))
            for ((file, parent) in children) {
                val reference = ResourceLocation(file.namespace, file.path.removePrefix("models/").removeSuffix(".json"))
                if (parent.contains(":block/")) {
                    val model = requireNotNull(rig.loader.block.loadReference(reference))
                    assertEquals(model.elements?.size, 1, reference.toString())
                    assertEquals(model.elements!!.single().faces.size, 6)
                    assertNotNull(model.textures?.get(if (parent.endsWith("fence_post")) "texture" else "side"))
                    blocks++
                } else {
                    val model = requireNotNull(rig.items.loadItem(reference))
                    assertNotNull(model.textures?.get("layer0"), reference.toString())
                    assertEquals(model.guiLight, GUILights.FRONT)
                    assertNotNull(model.display)
                    items++
                }
            }
            assertTrue(rig.gui.context.contentAssetAudit.snapshot().entries.isEmpty())
        }
        assertEquals(blocks, 6)
        assertTrue(items > 100, "Expected broad original item coverage, got $items")
        println("STANDALONE_MODEL_PARENTS blocks=$blocks items=$items missing=0 source=original")
    }
}
