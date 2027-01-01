/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.minosoft.modding.runtime.content

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.minosoft.camera.target.targets.BlockTarget
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.blocks.properties.BlockProperty
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.state.DirectBlockModel
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.BlockStateApply
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.modding.api.content.ContentDefinition
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import de.bixilon.minosoft.test.ITUtil.allocate
import org.testng.Assert.*
import org.testng.annotations.Test

/** Tests dispatch visibility with controlled callbacks; no texture preparation or GPU work is claimed. */
class ModelPublicationIntegrationTest {
    @Test
    fun `four services publish callbacks together and keep them live through staged withdrawal`() {
        fixture { id, invoke, register ->
            val publication = ContributionPublication.shared
            val counts = IntArray(4)
            val before = publication.view()
            val handles = publication.prepare {
                register(counts).also {
                    assertFalse(ItemModelContributions.contains(id))
                    assertFalse(BlockModelContributions.contains(id))
                    assertFalse(ContentBlockEntities.contains(id))
                    assertFalse(ContentPlacementRules.contains(id))
                    invoke()
                    assertEquals(counts.toList(), listOf(0, 0, 0, 0))
                }
            }
            try {
                val active = publication.view()
                assertEquals(active.revision, before.revision + 1)
                assertTrue(ItemModelContributions.contains(id, active))
                assertTrue(BlockModelContributions.contains(id, active))
                assertTrue(ContentBlockEntities.contains(id, active))
                assertTrue(ContentPlacementRules.contains(id, active))
                assertFalse(ItemModelContributions.contains(id, before))
                invoke()
                assertEquals(counts.toList(), listOf(1, 1, 1, 1))
                publication.withdraw {
                    handles.forEach { it.close() }
                    invoke()
                    assertEquals(counts.toList(), listOf(2, 2, 2, 2))
                }
                invoke()
                assertEquals(counts.toList(), listOf(2, 2, 2, 2))
                assertEquals(publication.view().revision, active.revision + 1)
            } finally { handles.forEach { it.close() } }
        }
    }

    @Test
    fun `failed model replacement keeps old callbacks callable and new callbacks unpublished`() {
        fixture { _, invoke, register ->
            val publication = ContributionPublication.shared
            val oldCounts = IntArray(4)
            val newCounts = IntArray(4)
            val old = publication.prepare { register(oldCounts) }
            try {
                val revision = publication.view().revision
                expectThrows(IllegalArgumentException::class.java) {
                    publication.prepare {
                        old.forEach { it.close() }
                        register(newCounts)
                        invoke()
                        throw IllegalArgumentException("late model validation")
                    }
                }
                invoke()
                assertEquals(oldCounts.toList(), listOf(2, 2, 2, 2))
                assertEquals(newCounts.toList(), listOf(0, 0, 0, 0))
                assertEquals(publication.view().revision, revision)
            } finally { publication.withdraw { old.forEach { it.close() } } }
        }
    }

    private fun fixture(run: (ResourceLocation, () -> Unit, (IntArray) -> List<AutoCloseable>) -> Unit) {
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        val id = ResourceLocation.of("test:published_models")
        val block = ContentBlock(id, session, ContentDefinition(id.toString(), true, true))
        val position = BlockPosition(0, 5, 0)
        val stone = requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default
        val target = BlockTarget(Vec3d(.5, 5.0, .5), 2.0, Directions.UP, stone, null, position)
        val stack = ItemStack(ContentBlockItem(id, block))
        // Controlled callbacks never dereference this context. Real model baking is covered separately.
        val context = RenderContext::class.java.allocate()
        val item = ItemModel(textures = null)
        val model = object : DirectBlockModel {
            override fun choose(properties: Map<BlockProperty<*>, Any>, unconditional: Boolean): BlockStateApply? = null
        }
        val invoke = {
            ItemModelContributions.prepare(id, context, item)
            BlockModelContributions.prepare(context, block, model)
            ContentBlockEntities.build(session, position, block.states.default)
            ContentPlacementRules.predict(session, block, target, stack)
            Unit
        }
        val register: (IntArray) -> List<AutoCloseable> = { counts ->
            listOf(
                ItemModelContributions.register("test", id) { _, _ -> counts[0]++; null },
                BlockModelContributions.register("test", id) { _, _, original -> counts[1]++; original },
                ContentBlockEntities.register("test", id) { _, _, _ -> counts[2]++; null },
                ContentPlacementRules.register("test", id) { counts[3]++; block.states.default },
            )
        }
        run(id, invoke, register)
    }
}
