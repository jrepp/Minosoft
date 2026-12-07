/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.preview

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationChannel
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationClip
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationKeyframe
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationTarget
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.SkeletalVectorValue
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalTransform
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoFaceNormalSource
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertContentEquals

class SkeletalPreviewPlayerTest {
    @Test
    fun `Gecko preview carries animated cube transforms and hidden faces`() {
        val visible = BakedSkeletalTransform(1, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)
        val hidden = BakedSkeletalTransform(2, Vec3f.EMPTY, emptyMap(), defaultHidden = true, geckoRotationOrder = true)
        val root = BakedSkeletalTransform(0, Vec3f.EMPTY, mapOf("root" to visible, "hidden" to hidden))
        val clip = SkeletalAnimationClip("move", 1f, SkeletalAnimationLoop.LOOP, channels = mapOf("root" to listOf(
            SkeletalAnimationChannel(SkeletalAnimationTarget.TRANSLATION, listOf(
                SkeletalAnimationKeyframe(0f, SkeletalVectorValue.Constant(Vec3f.EMPTY)),
                SkeletalAnimationKeyframe(1f, SkeletalVectorValue.Constant(Vec3f(16f, 0f, 0f))),
            )),
        )))
        val texture = Proxy.newProxyInstance(ShaderTexture::class.java.classLoader, arrayOf(ShaderTexture::class.java)) { _, _, _ -> null } as ShaderTexture
        val collector = SkeletalPreviewCollector(root, emptyMap(), mapOf(clip.name to clip), SkeletalContentFormat.GECKOLIB)
        val positions = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 0f)
        val uv = UnpackedUVArray(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f))
        val source = GeckoFaceNormalSource(Vec3f(0f, 0f, (Math.PI / 2).toFloat()), Vec3f(0f, 0f, 1f),
            listOf(Vec3f.EMPTY, Vec3f(1f, 0f, 0f), Vec3f(1f, 1f, 0f), Vec3f(0f, 1f, 0f)), Vec3f(1f, 0f, 0f))
        collector.addGeckoQuad(positions, uv, 1, Vec3f(0f, 0f, 1f), texture, "visible", 0, true, source)
        collector.addGeckoQuad(positions, uv, 2, Vec3f(0f, 0f, 1f), texture, "hidden", 0, false, source)
        val preview = collector.build(); val player = requireNotNull(preview.createPlayer())
        assertContentEquals(floatArrayOf(1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 0f, 0f), preview.quads[0].localPositions)
        assertEquals(setOf(0), requireNotNull(player.faceMatrices).keys)
        val initial = requireNotNull(player.faceMatrices).getValue(0) * Vec3f(1f, 0f, 0f)
        assertEquals(1f, initial.x, 0.000001f); assertEquals(0f, initial.y, 0.000001f)
        player.select("move"); player.tick()
        val moved = requireNotNull(player.faceMatrices).getValue(0) * Vec3f(1f, 0f, 0f)
        assertEquals(0.05f, moved.x - initial.x, 0.000001f)
        assertEquals(setOf(0), requireNotNull(player.faceMatrices).keys)
        val rendered = mutableListOf<FloatArray>()
        val consumer = Proxy.newProxyInstance(GuiVertexConsumer::class.java.classLoader, arrayOf(GuiVertexConsumer::class.java)) { _, method, args ->
            if (method.name.startsWith("addQuad") && args?.firstOrNull() is FloatArray) rendered += (args[0] as FloatArray).copyOf()
            null
        } as GuiVertexConsumer
        preview.render(Vec2f(0f), Vec2f(100f), consumer, null, transforms = player.matrices, faceMatrices = player.faceMatrices)
        assertEquals(1, rendered.size, "Hidden Gecko faces must not enter the GUI draw")
    }

    @Test
    fun `preview retains Gecko face diagonal and UV association`() {
        val root = BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap())
        val texture = Proxy.newProxyInstance(ShaderTexture::class.java.classLoader, arrayOf(ShaderTexture::class.java)) { _, _, _ -> null } as ShaderTexture
        val collector = SkeletalPreviewCollector(root, emptyMap(), emptyMap(), SkeletalContentFormat.GECKOLIB)
        val positions = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 0f)
        val uv = UnpackedUVArray(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f))
        val source = GeckoFaceNormalSource(Vec3f.EMPTY, Vec3f(0f, 0f, 1f))
        collector.addGeckoQuad(positions, uv, 0, Vec3f(0f, 0f, 1f), texture, "ordinary", 0, false, source)
        collector.addGeckoQuad(positions, uv, 0, Vec3f(0f, 0f, 1f), texture, "flipped", 0, true, source)
        val quads = collector.build().quads
        assertContentEquals(positions, quads[0].positions)
        assertContentEquals(floatArrayOf(1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 0f, 0f, 0f, 0f), quads[1].positions)
        val expectedUv = uv.pack().raw
        assertContentEquals(IntArray(4) { expectedUv[(it + 1) % 4].toRawBits() }, IntArray(4) { quads[1].uv.raw[it].toRawBits() })
    }

    @Test
    fun `selected clip advances retained preview bone matrices`() {
        val transform = BakedSkeletalTransform(
            0,
            Vec3f.EMPTY,
            mapOf("root" to BakedSkeletalTransform(1, Vec3f.EMPTY, emptyMap())),
        )
        val clip = SkeletalAnimationClip(
            name = "move",
            lengthSeconds = 1.0f,
            loop = SkeletalAnimationLoop.ONCE,
            channels = mapOf(
                "root" to listOf(
                    SkeletalAnimationChannel(
                        SkeletalAnimationTarget.TRANSLATION,
                        listOf(
                            SkeletalAnimationKeyframe(0.0f, SkeletalVectorValue.Constant(Vec3f.EMPTY)),
                            SkeletalAnimationKeyframe(1.0f, SkeletalVectorValue.Constant(Vec3f(1.0f, 0.0f, 0.0f))),
                        ),
                    ),
                ),
            ),
        )
        val player = SkeletalPreviewPlayer(
            transform,
            mapOf(clip.name to clip),
            SkeletalContentFormat.GECKOLIB,
        )

        player.select(clip.name)
        val initial = player.matrices.getValue(1) * Vec3f.EMPTY
        player.tick()
        val advanced = player.matrices.getValue(1) * Vec3f.EMPTY
        assertTrue(advanced.x > initial.x)

        repeat(20) { player.tick() }
        val looped = player.matrices.getValue(1) * Vec3f.EMPTY
        assertEquals(
            advanced.x,
            looped.x,
            0.0001f,
            "Preview must loop a production one-shot clip back to the equivalent next-cycle pose.",
        )

        player.select(null)
        val neutral = player.matrices.getValue(1) * Vec3f.EMPTY
        assertEquals(0.0f, neutral.x, 0.0001f)
    }

    @Test
    fun `preview supplies advancing animation time to expression channels`() {
        val transform = BakedSkeletalTransform(
            0,
            Vec3f.EMPTY,
            mapOf("root" to BakedSkeletalTransform(1, Vec3f.EMPTY, emptyMap())),
        )
        val clip = SkeletalAnimationClip(
            name = "expression",
            lengthSeconds = 1.0f,
            loop = SkeletalAnimationLoop.LOOP,
            channels = mapOf(
                "root" to listOf(
                    SkeletalAnimationChannel(
                        SkeletalAnimationTarget.TRANSLATION,
                        listOf(
                            SkeletalAnimationKeyframe(
                                0.0f,
                                SkeletalVectorValue.Expression(
                                    listOf("query.anim_time * 2", "q.anim_time * 2", "q.target_y_rotation"),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val player = SkeletalPreviewPlayer(
            transform,
            mapOf(clip.name to clip),
            SkeletalContentFormat.GECKOLIB,
        )

        player.select(clip.name)
        player.tick()

        val translated = player.matrices.getValue(1) * Vec3f.EMPTY
        assertEquals(0.1f / 16.0f, translated.x, 0.0001f)
        assertEquals(0.0f, translated.y, 0.0001f)
        assertEquals(0.0f, translated.z, 0.0001f)
        repeat(19) { player.tick() }
        val looped = player.matrices.getValue(1) * Vec3f.EMPTY
        assertEquals(0.0f, looped.x, 0.0001f)
    }

    @Test
    fun `Gecko preview lifetime keeps advancing across clip loops`() {
        val transform = BakedSkeletalTransform(0, Vec3f.EMPTY, mapOf("root" to BakedSkeletalTransform(1, Vec3f.EMPTY, emptyMap())))
        val clip = SkeletalAnimationClip(
            name = "lifetime", lengthSeconds = 1f, loop = SkeletalAnimationLoop.LOOP,
            channels = mapOf("root" to listOf(SkeletalAnimationChannel(
                SkeletalAnimationTarget.TRANSLATION,
                listOf(SkeletalAnimationKeyframe(0f, SkeletalVectorValue.Expression(listOf("query.life_time", "q.life_time", "0")))),
            ))),
        )
        val player = SkeletalPreviewPlayer(transform, mapOf(clip.name to clip), SkeletalContentFormat.GECKOLIB)
        player.select(clip.name)
        repeat(21) { player.tick() }
        val translated = player.matrices.getValue(1) * Vec3f.EMPTY
        assertEquals(1.05f / 16f, translated.x, 0.0001f)
        assertEquals(0f, translated.y, 0.0001f)
    }

    @Test
    fun `preview resolves snake case animation bones to camel case geometry`() {
        val transform = BakedSkeletalTransform(
            0,
            Vec3f.EMPTY,
            mapOf("leftLeg" to BakedSkeletalTransform(1, Vec3f.EMPTY, emptyMap())),
        )
        val clip = SkeletalAnimationClip(
            name = "walk",
            lengthSeconds = 1.0f,
            loop = SkeletalAnimationLoop.LOOP,
            channels = mapOf(
                "left_leg" to listOf(
                    SkeletalAnimationChannel(
                        SkeletalAnimationTarget.TRANSLATION,
                        listOf(
                            SkeletalAnimationKeyframe(
                                0.0f,
                                SkeletalVectorValue.Constant(Vec3f(2.0f, 0.0f, 0.0f)),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val player = SkeletalPreviewPlayer(
            transform,
            mapOf(clip.name to clip),
            SkeletalContentFormat.GECKOLIB,
        )

        player.select(clip.name)

        val translated = player.matrices.getValue(1) * Vec3f.EMPTY
        assertEquals(2.0f / 16.0f, translated.x, 0.0001f)
    }
}
