/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.camera.arm

import de.bixilon.minosoft.gui.rendering.system.base.RenderSystem
import de.bixilon.minosoft.gui.rendering.system.base.RenderingCapabilities
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class HeldItemRasterStateTest {
    @Test
    fun `flat draws restore prior culling even when the draw fails and solid draws retain it`() {
        for (initial in listOf(false, true)) {
            var culling = initial
            var mutations = 0
            val system = Proxy.newProxyInstance(RenderSystem::class.java.classLoader, arrayOf(RenderSystem::class.java)) { _, method, args ->
                require(args?.firstOrNull() == RenderingCapabilities.FACE_CULLING)
                when (method.name) {
                    "get" -> culling
                    "set" -> { culling = args[1] as Boolean; mutations++; Unit }
                    else -> error("Unexpected render-system call: ${method.name}")
                }
            } as RenderSystem
            HeldItemRasterState.draw(system, false) { assertEquals(initial, culling) }
            assertEquals(0, mutations)
            assertFailsWith<IllegalStateException> {
                HeldItemRasterState.draw(system, true) {
                    assertEquals(false, culling)
                    error("Failed draw")
                }
            }
            assertEquals(initial, culling)
            assertEquals(2, mutations)
        }
    }
}
