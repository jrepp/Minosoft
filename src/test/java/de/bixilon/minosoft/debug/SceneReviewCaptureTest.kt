/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.debug

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SceneReviewCaptureTest {
    @Test
    fun `skeletal pose retains hierarchy and bounds its output`() {
        val arm = TransformInstance(2, Vec3f(0f, 1f, 0f), emptyMap(), baseRotation = Vec3f(.5f, 0f, 0f))
        val bone = TransformInstance(1, Vec3f.EMPTY, mapOf("arm" to arm))
        val tree = TransformInstance(0, Vec3f.EMPTY, mapOf("root" to bone))
        tree.reset()
        tree.transform(MMat4f().apply { clearAssign(); translateAssign(Vec3f(2f, 3f, 4f)) }.unsafe)
        val pose = SceneReviewCapture.capturePose(tree)
        assertEquals(listOf("root", "root/arm"), pose["bones"].map { it["path"].asText() })
        assertEquals(.5, pose["bones"][1]["part"]["rx"].asDouble(), .00001)
        assertEquals(1.0, pose["bones"][1]["pivot"]["y"].asDouble(), .00001)
        for ((index, transform) in listOf(bone, arm).withIndex()) {
            val captured = pose["bones"][index]
            assertEquals(transform.id, captured["transformId"].asInt())
            assertEquals(transform.renderMatrix._0.array.toList(), captured["renderMatrixColumnMajor"].map { it.floatValue() })
        }
        arm.hidden = true
        tree.transform(MMat4f().apply { clearAssign() }.unsafe)
        val hidden = SceneReviewCapture.capturePose(tree)["bones"][1]["renderMatrixColumnMajor"].map { it.floatValue() }
        assertEquals(arm.renderMatrix._0.array.toList(), hidden)
        assertTrue(hidden != arm.matrix._0.array.toList())
        val many = TransformInstance(0, Vec3f.EMPTY, (0..128).associate { "b$it" to TransformInstance(it + 1, Vec3f.EMPTY, emptyMap()) })
        val bounded = SceneReviewCapture.capturePose(many)
        assertEquals(128, bounded["bones"].size())
        assertTrue(bounded["truncated"].asBoolean())
    }

    @Test
    fun `texture resources map to content-forge targets`() {
        assertEquals(
            "minecraft:block/spruce_log",
            SceneReviewCapture.assetTarget(ResourceLocation("minecraft", "textures/block/spruce_log.png")),
        )
        assertEquals(
            "example:item/hammer",
            SceneReviewCapture.assetTarget(ResourceLocation("example", "textures/item/hammer.png")),
        )
    }

    @Test
    fun `non texture resources do not claim content-forge targets`() {
        assertNull(SceneReviewCapture.assetTarget(ResourceLocation("minecraft", "models/block/stone.json")))
        assertNull(SceneReviewCapture.assetTarget(ResourceLocation("minecraft", "textures/block/stone.jpg")))
    }
}
