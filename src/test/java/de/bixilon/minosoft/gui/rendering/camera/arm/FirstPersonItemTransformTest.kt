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

package de.bixilon.minosoft.gui.rendering.camera.arm

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.primitive.FloatUtil.rad
import de.bixilon.minosoft.data.entities.entities.player.Arms
import de.bixilon.minosoft.gui.rendering.camera.CameraUtil
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.models.raw.display.ModelDisplay
import de.bixilon.minosoft.gui.rendering.util.vec.vec3.Vec3fUtil.rad
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.math.abs

class FirstPersonItemTransformTest {
    @Test
    fun `extruded sprite gets facing yaw without legacy quad rescaling`() {
        for (arm in Arms.entries) {
            val display=FirstPersonItemTransform.displayMatrix(ModelDisplay(scale=Vec3f(.68f)),arm)
            val matrix=FirstPersonItemTransform.create(arm,display,false,null,sprite=true)
            val center=matrix*Vec3f(.5f)
            val edge=matrix*Vec3f(1.5f,.5f,.5f)
            val dx=edge.x-center.x;val dy=edge.y-center.y;val dz=edge.z-center.z
            assertEquals(.68f,kotlin.math.sqrt(dx*dx+dy*dy+dz*dz),.00001f)
            assertTrue(abs(dx)>.1f && abs(dz)>.1f)
            assertEquals(if(arm==Arms.RIGHT) .56f else -.56f,center.x,.00001f)
        }
    }

    @Test
    fun `item pose applies translation rotation scale before centering and mirrors authored left displays`() {
        val authored = ModelDisplay(Vec3f(0f, 90f, 0f).rad, Vec3f(0.25f, -0.125f, 0.1875f), Vec3f(0.25f, 0.5f, 0.75f))
        val point = Vec3f(0.3f, 0.4f, 0.2f)
        val right = FirstPersonItemTransform.displayMatrix(authored, Arms.RIGHT) * point
        val left = FirstPersonItemTransform.displayMatrix(authored, Arms.LEFT) * point
        for ((actual, expected) in listOf(right to Vec3f(0.4f, 0.075f, 0.1125f), left to Vec3f(-0.4f, 0.075f, 0.2625f))) {
            assertEquals(expected.x, actual.x, 0.00001f)
            assertEquals(expected.y, actual.y, 0.00001f)
            assertEquals(expected.z, actual.z, 0.00001f)
        }
    }

    @Test
    fun `tank authored display retains the arm origin without a second rotation pivot`() {
        val authored = ModelDisplay(Vec3f(0f, 45f, 0f).rad, scale = Vec3f(0.4f))
        for (arm in Arms.entries) {
            val display = FirstPersonItemTransform.displayMatrix(authored, arm)
            val center = FirstPersonItemTransform.create(arm, display, false, null) * Vec3f(0.5f)
            assertEquals(if (arm == Arms.RIGHT) 0.56f else -0.56f, center.x, 0.00001f)
            assertEquals(-0.52f, center.y, 0.00001f)
            assertEquals(-0.72f, center.z, 0.00001f)
        }
    }

    @Test
    fun `standard hand perspective uses reference 70 degree field of view`() {
        val projection = ArmRenderer.handPerspective(1928f / 1118f)
        assertEquals(1.428148f, projection[1, 1], 0.00001f)
        assertEquals(0.828148f, projection[0, 0], 0.00001f)
    }

    @Test
    fun `hand projection keeps screen position while moving depth forward`() {
        val projection = CameraUtil.perspective(60.0f, 1.5f, 0.1f, 100.0f)
        val hand = ArmRenderer.handProjection(projection)

        for (column in 0 until 4) {
            assertEquals(projection[0, column], hand[0, column])
            assertEquals(projection[1, column], hand[1, column])
            assertEquals(projection[2, column] * 0.125f, hand[2, column])
            assertEquals(projection[3, column], hand[3, column])
        }
    }

    @Test
    fun `main arm selects matching vanilla display transform`() {
        assertEquals(FirstPersonItemTransform.displayPosition(Arms.RIGHT), DisplayPositions.FIRST_PERSON_RIGHT_HAND)
        assertEquals(FirstPersonItemTransform.displayPosition(Arms.LEFT), DisplayPositions.FIRST_PERSON_LEFT_HAND)
        assertEquals(Arms.LEFT, FirstPersonItemTransform.opposite(Arms.RIGHT))
        assertEquals(Arms.RIGHT, FirstPersonItemTransform.opposite(Arms.LEFT))
    }

    @Test
    fun `base held item pose mirrors across the camera`() {
        val right = FirstPersonItemTransform.create(Arms.RIGHT, Mat4f(), false, null) * Vec3f(0.5f)
        val left = FirstPersonItemTransform.create(Arms.LEFT, Mat4f(), false, null) * Vec3f(0.5f)

        assertTrue(abs(right.x + left.x) < 0.0001f)
        assertTrue(abs(right.y - left.y) < 0.0001f)
        assertTrue(abs(right.z - left.z) < 0.0001f)
    }

    @Test
    fun `generated handheld model retains visible screen area`() {
        for ((arm, rotation) in mapOf(
            Arms.RIGHT to Vec3f(0.0f, -90.0f, 25.0f),
            Arms.LEFT to Vec3f(0.0f, 90.0f, -25.0f),
        )) {
            val authored = ModelDisplay(
                rotation = rotation.rad,
                translation = Vec3f(1.13f, 3.2f, 1.13f) / 16.0f,
                scale = Vec3f(0.68f),
            )
            val display = FirstPersonItemTransform.displayMatrix(authored, arm)
            val transform = FirstPersonItemTransform.create(arm, display, true, null)
            val first = transform * Vec3f(0.3f, 0.0f, 0.5f)
            val second = transform * Vec3f(0.6f, 0.0f, 0.5f)
            val third = transform * Vec3f(0.6f, 0.3f, 0.5f)
            val screenArea = abs(
                (second.x - first.x) * (third.y - first.y) -
                    (second.y - first.y) * (third.x - first.x),
            )

            assertTrue(screenArea > 0.1f, "$arm generated item is edge-on")
        }
    }

    @Test
    fun `offhand display explicitly mirrors right hand grip`() {
        val right = MMat4f().apply {
            translateAssign(Vec3f(0.25f, -0.5f, 0.75f))
            rotateYAssign(0.4f)
            rotateZAssign(-0.2f)
        }.unsafe
        val left = FirstPersonItemTransform.mirrorRightHandDisplay(right)

        assertTrue(abs(left[0, 3] + right[0, 3]) < 0.0001f)
        assertTrue(abs(left[1, 3] - right[1, 3]) < 0.0001f)
        assertTrue(abs(left[2, 3] - right[2, 3]) < 0.0001f)
        assertTrue(abs(left[0, 2] + right[0, 2]) < 0.0001f)
        assertTrue(abs(left[2, 0] + right[2, 0]) < 0.0001f)
    }

    @Test
    fun `swing follows vanilla cadence and mirrors by arm`() {
        val start = FirstPersonItemTransform.swingOffset(Arms.RIGHT, 0.0f)
        val quarter = FirstPersonItemTransform.swingOffset(Arms.RIGHT, 0.25f)
        val halfRight = FirstPersonItemTransform.swingOffset(Arms.RIGHT, 0.5f)
        val halfLeft = FirstPersonItemTransform.swingOffset(Arms.LEFT, 0.5f)
        val end = FirstPersonItemTransform.swingOffset(Arms.RIGHT, 1.0f)
        val rotation = FirstPersonItemTransform.swingRotation(Arms.RIGHT, 0.5f)

        assertEquals(Vec3f.EMPTY, start)
        assertEquals(Vec3f.EMPTY, end)
        assertTrue(quarter.x < 0.0f)
        assertTrue(quarter.y < 0.0f)
        assertTrue(quarter.z < 0.0f)
        assertTrue(abs(halfRight.x + halfLeft.x) < 0.0001f)
        assertTrue(abs(halfRight.y - halfLeft.y) < 0.0001f)
        assertTrue(rotation.x < -60.0f)
        assertTrue(rotation.y < 0.0f)
        assertTrue(rotation.z < 0.0f)
    }
}
