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

package de.bixilon.minosoft.assets.model.skeletal.gecko

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.model.skeletal.*
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationEvaluator
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.identified.Namespaces.minosoft
import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeckoLibParserTest {
    private fun String.stream() = ByteArrayInputStream(encodeToByteArray())

    @Test
    fun `Gecko numeric interpolation retains authored precision until the sampled pose`() {
        val json = """{"format_version":"1.8.0","animations":{"scale":{"animation_length":2,"bones":{"root":{"scale":{"0.0":[1,1,1],"1.0":[-1,-1.2,-0.8],"2.0":[1,1,1]}}}}}}"""
        val clip = GeckoLibParser().parseAnimations(minosoft("animations/precision.json"), json.stream()).getValue("scale")
        for (time in listOf(0.5f, 1.5f)) {
            val scale = SkeletalAnimationEvaluator.evaluate(clip, time).bones.getValue("root").scale
            assertEquals(0f, scale.x)
            assertEquals(-0.1f, scale.y)
            assertEquals(0.1f, scale.z)
        }
        val decimalTime = SkeletalAnimationEvaluator.evaluate(clip, 0.3).bones.getValue("root").scale
        assertEquals(0.4f, decimalTime.x); assertEquals(0.34f, decimalTime.y); assertEquals(0.46f, decimalTime.z)
        assertEquals(-1.2f, SkeletalAnimationEvaluator.evaluate(clip, 1f).bones.getValue("root").scale.y)
    }

    @Test
    fun `Gecko mixed expression keyframes retain precision during interpolation`() {
        val json = """{"format_version":"1.8.0","animations":{"scale":{"animation_length":2,"bones":{"root":{"scale":{"0.0":[1,1,1],"1.0":[-1,"0 - 1.2","-0.8"],"2.0":[1,1,1]}}}}}}"""
        val clip = GeckoLibParser().parseAnimations(minosoft("animations/expression-precision.json"), json.stream()).getValue("scale")
        for (time in listOf(0.5, 1.5)) {
            val scale = SkeletalAnimationEvaluator.evaluate(clip, time).bones.getValue("root").scale
            assertEquals(0f, scale.x); assertEquals(-0.1f, scale.y); assertEquals(0.1f, scale.z)
        }
        val scale = SkeletalAnimationEvaluator.evaluate(clip, 0.3).bones.getValue("root").scale
        assertEquals(0.4f, scale.x); assertEquals(0.34f, scale.y); assertEquals(0.46f, scale.z)
    }

    @Test
    fun `omitted zero keyframe duration is unbounded while explicit and timed durations remain bounded`() {
        val clips = GeckoLibParser().parseAnimations(minosoft("animations/duration.json"), """{"format_version":"1.8.0","animations":{
            "constant":{"loop":true,"bones":{"root":{"scale":1.5}}},
            "explicit":{"animation_length":0,"bones":{"root":{"scale":1.5}}},
            "timed":{"bones":{"root":{"scale":{"0.0":[1,1,1],"2.0":[2,2,2]}}}}
        }}""".stream())
        assertTrue(clips.getValue("constant").geckoUnboundedDuration)
        assertEquals(Float.MAX_VALUE, clips.getValue("constant").lengthSeconds)
        assertEquals(0f, clips.getValue("explicit").lengthSeconds)
        assertEquals(false, clips.getValue("explicit").geckoUnboundedDuration)
        assertEquals(2f, clips.getValue("timed").lengthSeconds)
        assertEquals(false, clips.getValue("timed").geckoUnboundedDuration)
    }

    @Test
    fun `parse geometry hierarchy box and per-face uv`() {
        val document = GeckoLibParser().parseGeometry(
            minosoft("geo/test.geo.json"),
            """
                {
                  "format_version": "1.12.0",
                  "minecraft:geometry": [{
                    "description": {
                      "identifier": "geometry.test",
                      "texture_width": 64,
                      "texture_height": 32,
                      "visible_bounds_width": 2
                    },
                    "bones": [
                      {
                        "name": "root",
                        "pivot": [0, 12, 0],
                        "cubes": [{
                          "origin": [-4, 0, -2],
                          "size": [8, 12, 4],
                          "inflate": 0.25,
                          "uv": [16, 16]
                        }]
                      },
                      {
                        "name": "head",
                        "parent": "root",
                        "pivot": [0, 12, 0],
                        "rotation": [1, 2, 3],
                        "cubes": [{
                          "origin": [-4, 12, -4],
                          "size": [8, 8, 8],
                          "uv": {
                            "north": {"uv": [0, 0], "uv_size": [8, 8]}
                          }
                        }]
                      }
                    ]
                  }]
                }
            """.trimIndent().stream(),
        )

        val model = document.models.single()
        assertEquals(model.format, SkeletalContentFormat.GECKOLIB)
        assertEquals(model.identifier, "geometry.test")
        assertEquals(model.roots.single().name, "root")
        assertEquals(model.roots.single().children.single().name, "head")
        assertEquals(model.bones.getValue("root").cubes.single().inflate, Vec3f(0.25f))

        val faces = model.bones.getValue("head").cubes.single().uv as SkeletalUv.Faces
        assertEquals(faces.faces.getValue(Directions.NORTH).offset, Vec2f(0.0f, 0.0f))
    }

    @Test
    fun `texture dimensions accept integral decimals and reject unsupported fractions`() {
        fun parse(width: String) = GeckoLibParser().parseGeometry(
            minosoft("geo/texture-size.geo.json"),
            """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.test","texture_width":$width,"texture_height":16.0},"bones":[]}]}""".stream(),
        ).models.single()
        assertEquals(16, parse("16.0").textureSize.x)
        assertEquals(16, parse("16.0").textureSize.y)
        assertFailsWith<IllegalArgumentException> { parse("16.5") }
        assertFailsWith<IllegalArgumentException> { parse("0") }
    }

    @Test
    fun `texture dimensions are both required`() {
        for (dimensions in listOf("", ",\"texture_width\":64", ",\"texture_height\":32")) {
            val error = assertFailsWith<IllegalArgumentException> {
                GeckoLibParser().parseGeometry(
                    minosoft("geo/missing-texture-size.geo.json"),
                    """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.test"$dimensions},"bones":[]}]}""".stream(),
                )
            }
            assertTrue(error.message.orEmpty().contains("Missing required texture dimension"))
        }
    }

    @Test
    fun `Gecko omitted cube origin and size default to zero`() {
        val model = GeckoLibParser().parseGeometry(
            minosoft("geo/cube-defaults.geo.json"),
            """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.defaults","texture_width":64,"texture_height":32},"bones":[{"name":"root","cubes":[{"size":[2,3,4],"uv":[0,0]},{"origin":[1,2,3],"uv":[0,0]},{"uv":[0,0]}]}]}]}""".stream(),
        ).models.single()
        val cubes = model.bones.getValue("root").cubes
        assertEquals(listOf(Vec3f.EMPTY, Vec3f(1, 2, 3), Vec3f.EMPTY), cubes.map { it.origin })
        assertEquals(listOf(Vec3f(2, 3, 4), Vec3f.EMPTY, Vec3f.EMPTY), cubes.map { it.size })
    }

    @Test
    fun `Gecko cube pivot defaults to origin independently of bone pivot`() {
        val model = GeckoLibParser().parseGeometry(
            minosoft("geo/cube-pivot.geo.json"),
            """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.pivot","texture_width":64,"texture_height":32},"bones":[{"name":"root","pivot":[1,8,3],"cubes":[{"origin":[0,0,0],"size":[1,1,1],"uv":[0,0],"rotation":[0,0,30]},{"origin":[0,0,0],"size":[1,1,1],"uv":[0,0],"pivot":[2,4,6]}]}]}]}""".stream(),
        ).models.single()
        assertEquals(listOf(Vec3f.EMPTY, Vec3f(2, 4, 6)), model.bones.getValue("root").cubes.map { it.pivot })
    }

    @Test
    fun `Gecko per-face UV defaults omitted origin and size to zero`() {
        val model = GeckoLibParser().parseGeometry(
            minosoft("geo/face-defaults.geo.json"),
            """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.defaults","texture_width":64,"texture_height":32},"bones":[{"name":"root","cubes":[{"origin":[0,0,0],"size":[4,8,2],"uv":{"north":{"uv":[3,4]},"south":{"uv_size":[5,6]},"up":{}}}]}]}]}""".stream(),
        ).models.single()
        val faces = (model.bones.getValue("root").cubes.single().uv as SkeletalUv.Faces).faces
        assertEquals(Vec2f(3, 4), faces.getValue(Directions.NORTH).offset)
        assertEquals(Vec2f.EMPTY, faces.getValue(Directions.NORTH).size)
        assertEquals(Vec2f.EMPTY, faces.getValue(Directions.SOUTH).offset)
        assertEquals(Vec2f(5, 6), faces.getValue(Directions.SOUTH).size)
        assertEquals(Vec2f.EMPTY, faces.getValue(Directions.UP).offset)
        assertEquals(Vec2f.EMPTY, faces.getValue(Directions.UP).size)
    }

    @Test
    fun `Gecko pre post keyframes preserve precise discontinuity timing`() {
        val clips = GeckoLibParser().parseAnimations(
            minosoft("animations/boundary.animation.json"),
            """{"format_version":"1.8.0","animations":{"boundary":{"animation_length":1001,"bones":{"root":{"position":{"999.0":[0,0,0],"1000.0":{"pre":[0,2,0],"post":[0,6,0]},"1001.0":[0,0,0]}}}}}}""".stream(),
        )
        val clip = clips.getValue("boundary")
        val frames = clip.channels.getValue("root").single().keyframes
        assertEquals(1000.0, frames[1].preciseTimeSeconds)
        assertEquals(1000.0000001, frames[2].preciseTimeSeconds)
        assertEquals(frames[1].timeSeconds, frames[2].timeSeconds)
        val pose = de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationEvaluator.evaluate(clip, 1000.00000005)
        assertEquals(4f, pose.bones.getValue("root").translation.y, 0.00001f)
    }

    @Test
    fun `Gecko bone mirror remains metadata while cube mirror is explicit`() {
        val model = GeckoLibParser().parseGeometry(
            minosoft("geo/mirror.geo.json"),
            """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.mirror","texture_width":64,"texture_height":32},"bones":[{"name":"root","mirror":true,"cubes":[{"origin":[0,0,0],"size":[1,1,1],"uv":[0,0]},{"origin":[0,0,0],"size":[1,1,1],"uv":[0,0],"mirror":true},{"origin":[0,0,0],"size":[1,1,1],"uv":[0,0],"mirror":false}]}]}]}""".stream(),
        ).models.single()
        val bone = model.bones.getValue("root")
        assertTrue(bone.mirrorTextureU)
        assertEquals(listOf(false, true, false), bone.cubes.map { it.mirror })
    }

    @Test
    fun `Gecko cube inflation falls back to its own bone and preserves zero overrides`() {
        val model = GeckoLibParser().parseGeometry(
            minosoft("geo/inflate.geo.json"),
            """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.inflate","texture_width":64,"texture_height":32},"bones":[{"name":"root","inflate":0.75,"cubes":[{"origin":[0,0,0],"size":[1,1,1],"uv":[0,0]},{"origin":[0,0,0],"size":[1,1,1],"uv":[0,0],"inflate":0},{"origin":[0,0,0],"size":[1,1,1],"uv":[0,0],"inflate":-0.25}]},{"name":"child","parent":"root","cubes":[{"origin":[0,0,0],"size":[1,1,1],"uv":[0,0]}]}]}]}""".stream(),
        ).models.single()
        assertEquals(listOf(Vec3f(0.75f), Vec3f(0f), Vec3f(-0.25f)), model.bones.getValue("root").cubes.map { it.inflate })
        assertEquals(Vec3f(0f), model.bones.getValue("child").cubes.single().inflate)
    }

    @Test
    fun `Gecko neverRender sets only the named bone default visibility`() {
        val model = GeckoLibParser().parseGeometry(
            minosoft("geo/hidden.geo.json"),
            """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.hidden","texture_width":64,"texture_height":32},"bones":[{"name":"root","neverRender":true},{"name":"child","parent":"root","neverRender":false}]}]}""".stream(),
        ).models.single()
        assertTrue(model.bones.getValue("root").defaultHidden)
        assertEquals(false, model.bones.getValue("child").defaultHidden)
    }

    @Test
    fun `parse and attach numeric and expression animations`() {
        val parser = GeckoLibParser()
        val geometry = parser.parseGeometry(
            minosoft("geo/test.geo.json"),
            """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.test","texture_width":64,"texture_height":32},"bones":[{"name":"root"}]}]}""".stream(),
        ).models.single()
        val animations = parser.parseAnimations(
            minosoft("animations/test.animation.json"),
            """
                {
                  "format_version": "1.8.0",
                  "animations": {
                    "move": {
                      "loop": true,
                      "animation_length": 2,
                      "sound_effects": {
                        "0.25": {"effect": "test:step"}
                      },
                      "particle_effects": {
                        "0.5": {
                          "effect": "test:dust",
                          "locator": "foot",
                          "pre_effect_script": "variable.alpha = 1;"
                        }
                      },
                      "timeline": {
                        "0.75": ["instruction.one", "instruction.two"]
                      },
                      "bones": {
                        "root": {
                          "rotation": {
                            "0.0": {"vector": [0, 0, 0]},
                            "1.0": {"vector": ["query.head_x_rotation", 0, 0], "lerp_mode": "catmullrom"}
                          },
                          "scale": {"vector": [1, 1, 1]}
                        }
                      }
                    }
                  }
                }
            """.trimIndent().stream(),
        )
        val model = parser.attachAnimations(geometry, animations)
        val animation = model.animations.getValue("move")

        assertEquals(animation.loop, SkeletalAnimationLoop.LOOP)
        assertEquals(animation.lengthSeconds, 2.0f)
        val rotation = animation.channels.getValue("root").first { it.target == SkeletalAnimationTarget.ROTATION }
        assertEquals(rotation.keyframes.last().interpolation, SkeletalInterpolation.CATMULL_ROM)
        assertTrue(rotation.keyframes.last().value is SkeletalVectorValue.Expression)
        assertEquals(
            listOf(
                SkeletalAnimationEventType.SOUND,
                SkeletalAnimationEventType.PARTICLE,
                SkeletalAnimationEventType.CUSTOM_INSTRUCTION,
            ),
            animation.events.map(SkeletalAnimationEvent::type),
        )
        assertEquals("test:step", animation.events[0].payload)
        assertEquals("foot", animation.events[1].locator)
        assertEquals("[instruction.one, instruction.two]", animation.events[2].payload)
    }

    @Test
    fun `custom animation loop type survives neutral parsing`() {
        val animation = GeckoLibParser().parseAnimations(
            minosoft("animations/custom_loop.animation.json"),
            """
                {
                  "animations": {
                    "pulse": {
                      "loop": "test:conditional",
                      "animation_length": 1,
                      "bones": {}
                    }
                  }
                }
            """.trimIndent().stream(),
        ).getValue("pulse")

        assertEquals(SkeletalAnimationLoop.ONCE, animation.loop)
        assertEquals("test:conditional", animation.sourceLoopType)
    }
}
