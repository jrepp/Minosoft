/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.runtime.content

import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.TestBlocks.TestBlock
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.blocks.types.Block
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.state.DirectBlockModel
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SingleBlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.variant.SingleVariantBlockModel
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import org.testng.Assert.*
import org.testng.annotations.Test

class ContentModelOwnershipIntegrationTest {
    @Test
    fun `stale entity host handles cannot remove replacement with same owner and callback`() {
        val id = ResourceLocation.of("test:host_ownership")
        val callback: (PlaySession, BlockPosition, BlockState) -> BlockEntity? = { _, _, _ -> null }
        val stale = ContentBlockEntities.register("test:owner", id, callback)
        stale.close()
        ContentBlockEntities.register("test:owner", id, callback).use {
            stale.close()
            assertTrue(ContentBlockEntities.contains(id))
        }
        assertFalse(ContentBlockEntities.contains(id))
    }

    @Test
    fun `stale model handles cannot remove replacement with same owner and callback`() {
        val id = ResourceLocation.of("test:model_ownership")
        val block = TestBlock(id)
        val context = GuiRenderTestUtil.create().context
        fun model() = SingleVariantBlockModel(SingleBlockStateApply(BlockModel(elements = emptyList(), textures = emptyMap())))
        val original = model()
        val replacement = model()
        val callback: (RenderContext, Block, DirectBlockModel) -> DirectBlockModel? = { _, _, _ -> replacement }
        val stale = BlockModelContributions.register("test:owner", id, callback)
        stale.close()
        BlockModelContributions.register("test:owner", id, callback).use {
            stale.close()
            assertSame(BlockModelContributions.prepare(context, block, original), replacement)
        }
        assertSame(BlockModelContributions.prepare(context, block, original), original)
    }
}
