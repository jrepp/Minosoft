/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.generic

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.data.container.types.generic.GenericContainer
import de.bixilon.minosoft.data.container.types.generic.Generic9x3Container
import de.bixilon.minosoft.data.registries.containers.ContainerType
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasManager
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.recipes.crafting.ShapelessRecipe
import de.bixilon.minosoft.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

class GenericContainerScreenIntegrationTest {
    @Test fun `each repeated row retains its own geometry through cached rebuilds`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val gui = GuiRenderTestUtil.create(Vec2f(482f, 279.5f))
        gui::session.forceSet(session); gui.context::session.forceSet(session); gui.context::queue.forceSet(Queue())
        val atlasId = ResourceLocation.of("minecraft:container/generic")
        // Distinct fixture UV bands isolate row geometry; native captures qualify actual pack assets.
        val texture = gui.context.textures.whiteTexture.texture
        fun part(height: Int, v: Float) = de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasElement(texture,
            Vec2f(0f, v), Vec2f(1f, v + 0.05f), Vec2i(176, height), null, null)
        val description = de.bixilon.minosoft.gui.rendering.gui.atlas.Atlas(mapOf("header" to part(18, 0f), "row" to part(18, 0.2f), "footer" to part(96, 0.4f)))
        val atlas = AtlasManager(gui.context).apply { load() }
        AtlasManager::class.java.getDeclaredField("atlas").apply { isAccessible = true }.set(atlas, mapOf(atlasId to description))
        gui::atlas.forceSet(atlas)
        gui.resolutionUpdate = false
        val elements = requireNotNull(atlas[atlasId])
        val header = requireNotNull(elements["header"])
        val row = requireNotNull(elements["row"])
        val footer = requireNotNull(elements["footer"])
        session.registries.recipes.add(null, ResourceLocation.of("test:sample"), ShapelessRecipe("", null, emptyArray(), null))
        val type = ContainerType(ResourceLocation.of("test:storage"), Generic9x3Container)
        for (rows in listOf(1, 3, 6)) {
            val container = object : GenericContainer(rows, session, type, null, 120) {}
            val screen = GenericContainerScreen(gui, container)
            repeat(3) {
                screen.cacheUpToDate = false
                screen.render(Vec2f.EMPTY, screen.cache, null)
                val rowY = (0 until screen.cache.data.size step 24).filter { i ->
                    kotlin.math.abs(screen.cache.data[i + 2] - row.uvStart.x) < 0.00001f &&
                        kotlin.math.abs(screen.cache.data[i + 3] - row.uvStart.y) < 0.00001f
                }.map { i -> (1f - screen.cache.data[i + 1]) * gui.halfSize.y }
                assertEquals(rowY.size, rows)
                val top = (screen.size.y - header.size.y - row.size.y * rows - footer.size.y) / 2f + header.size.y
                val left = (screen.size.x - header.size.x) / 2f
                val recipes = screen.getAt(Vec2f(left - 60f, top - header.size.y + 10f))
                assertEquals(recipes?.first?.javaClass?.simpleName, "IngredientOverlay", "No native recipe panel without JEI")
                for (index in 0 until rows) assertTrue(kotlin.math.abs(rowY[index] - top - index * row.size.y) < 0.01f, "Row $index collapsed: $rowY")
            }
        }
    }
}
