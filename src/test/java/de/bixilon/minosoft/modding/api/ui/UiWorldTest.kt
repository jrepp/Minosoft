/*
 * Minosoft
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

package de.bixilon.minosoft.modding.api.ui

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.gui.rendering.camera.CameraUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class UiWorldTest {
    private val size = Vec2f(400.0f, 200.0f)

    /** At 0, 10, 0 and looking south. */
    private val matrix = CameraUtil.perspective(Math.toRadians(90.0).toFloat(), 2.0f, 0.1f, 50.0f) * CameraUtil.lookAt(Vec3f(0.0f, 10.0f, 0.0f), Vec3f(0.0f, 10.0f, 1.0f), Vec3f(0.0f, 1.0f, 0.0f))

    private fun assertAt(x: Float, y: Float, actual: Vec2f?) {
        assertEquals(x, actual!!.x, 0.01f)
        assertEquals(y, actual.y, 0.01f)
    }

    @Test
    fun `what the camera looks at is in the middle`() = assertAt(200.0f, 100.0f, UiWorld.project(matrix, 0.0f, 10.0f, 20.0f, size))

    @Test
    fun `high is at the top and east is left when looking south`() {
        assertAt(200.0f, 50.0f, UiWorld.project(matrix, 0.0f, 20.0f, 20.0f, size))
        assertAt(150.0f, 100.0f, UiWorld.project(matrix, 10.0f, 10.0f, 20.0f, size))
    }

    @Test
    fun `places beyond the view distance are found`() = assertAt(200.0f, 100.0f, UiWorld.project(matrix, 0.0f, 10.0f, 9000.0f, size))

    @Test
    fun `nothing behind the camera is shown`() = assertNull(UiWorld.project(matrix, 0.0f, 10.0f, -5.0f, size))
}
