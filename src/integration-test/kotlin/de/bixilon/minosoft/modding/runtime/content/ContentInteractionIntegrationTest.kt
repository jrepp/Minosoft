/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.runtime.content

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.minosoft.camera.target.targets.BlockTarget
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.entities.entities.player.Hands
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.api.content.ContentDefinition
import de.bixilon.minosoft.input.interaction.InteractionResults
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

class ContentInteractionIntegrationTest {
    @Test
    fun `declared menu consumes normal use while plain and crouched interactions pass through`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val id = ResourceLocation.of("test:machine")
        val definition = ContentDefinition(id.toString(), true, false)
        val plain = ContentBlock(id, session, definition)
        val menu = ContentBlock(id, session, definition.copy(consumesInteraction = true))
        fun target(block: ContentBlock) = BlockTarget(Vec3d(0.5, 4.5, 0.0), 2.0, Directions.NORTH,
            block.states.default, null, BlockPosition(0, 4, 0))
        assertEquals(plain.interact(session, target(plain), Hands.MAIN, null), InteractionResults.IGNORED)
        assertEquals(menu.interact(session, target(menu), Hands.MAIN, null), InteractionResults.SUCCESS)
        val skeletal = SkeletalContentBlock(id, session, definition)
        assertEquals(skeletal.interact(session, target(skeletal), Hands.MAIN, null), InteractionResults.SUCCESS)
        session.player.input = session.player.input.copy(sneak = true)
        assertEquals(menu.interact(session, target(menu), Hands.MAIN, null), InteractionResults.IGNORED)
    }
}
