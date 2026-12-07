/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.assets.model.generation

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.minosoft.assets.directory.DirectoryAssetsManager
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentParsers
import de.bixilon.minosoft.assets.model.skeletal.gecko.GECKO_PARSER_REGISTRATION
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationEvaluator
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationState
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerBindingRegistry
import de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinder
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalTransform
import de.bixilon.minosoft.gui.rendering.skeletal.instance.SkeletalInstance
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.test.ITUtil.allocate
import de.bixilon.minosoft.util.json.Jackson
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerSet
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationPredicate
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDecision
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Paths
import java.security.MessageDigest
import javax.imageio.ImageIO

class BlockbenchGeckoAcceptanceTest {
    @Test
    fun `scale ladder retains and evaluates authored cube cases`() {
        val fixture = Paths.get(requireNotNull(javaClass.classLoader.getResource("content_fidelity/blockbench-gecko-scale-ladder/manifest.json")).toURI()).parent
        val manifest = Jackson.MAPPER.readTree(fixture.resolve("manifest.json").toFile())
        assertEquals(manifest["fixtureKind"].asText(), "scale-ladder")
        val expectedHashes = mapOf(
            "source.bbmodel" to "cf723a96f24dcb9f6042b0dafb7fbe2552835697f95dd926c8621c9ca06339fe",
            "fixture.geo.json" to "7a6f092fc98e9a7cc9a22afe3046a5807529b339f1a03db8302bd45792361c7c",
            "fixture.animation.json" to "c03b641c09edcdaae06786b9340e2bff5cf576c1f10a81d56c4e6069c316ae3b",
            "textures/texture-01.png" to "e406288a624a6802be72f6d580aedb04e36e0000a6ef5368ec3e2578d7e22dbd")
        for ((path, expected) in expectedHashes) {
            val hash = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(fixture.resolve(path))).joinToString("") { "%02x".format(it) }
            assertEquals(hash, expected, path); assertEquals(manifest["files"][path].asText(), expected, path)
        }
        val parser = de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoLibParser()
        val source = de.bixilon.minosoft.data.registries.identified.ResourceLocation.of("acceptance:geo/scale.geo.json")
        val model = Files.newInputStream(fixture.resolve("fixture.geo.json")).use { parser.parseGeometry(source, it).models.single() }
        assertEquals(model.roots.single().name, "root"); assertEquals(model.roots.single().children.single().name, "arm")
        assertEquals(model.bones.values.sumOf { it.cubes.size }, 2)
        val clips = Files.newInputStream(fixture.resolve("fixture.animation.json")).use {
            parser.parseAnimations(de.bixilon.minosoft.data.registries.identified.ResourceLocation.of("acceptance:animations/scale.json"), it)
        }
        val cases = linkedMapOf(
            "uniform_positive" to (Vec3f(2,2,2) to Vec3f(1)), "uniform_negative" to (Vec3f(-2,-2,-2) to Vec3f(1)),
            "nonuniform_positive" to (Vec3f(1.5f,.75f,1.25f) to Vec3f(1)), "negative_x" to (Vec3f(-1f,1.2f,.8f) to Vec3f(1)),
            "negative_y" to (Vec3f(1f,-1.2f,.8f) to Vec3f(1)), "negative_z" to (Vec3f(1f,1.2f,-.8f) to Vec3f(1)),
            "negative_xy" to (Vec3f(-1f,-1.2f,.8f) to Vec3f(1)), "negative_xyz" to (Vec3f(-1f,-1.2f,-.8f) to Vec3f(1)),
            "tiny_positive" to (Vec3f(.0001f,.0001f,.001f) to Vec3f(1)), "zero_x" to (Vec3f(0,1,1) to Vec3f(1)),
            "zero_y" to (Vec3f(1,0,1) to Vec3f(1)), "zero_z" to (Vec3f(1,1,0) to Vec3f(1)), "zero_all" to (Vec3f(0) to Vec3f(1)),
            "double_reflection" to (Vec3f(-1f,1.2f,.8f) to Vec3f(-.75f,1.5f,.5f)))
        assertEquals(clips.size, 16)
        for ((name, targets) in cases) {
            val clip = clips.getValue("animation.fixture.scale_$name")
            for ((time, factor) in listOf(0f to 0f, .5f to .5f, 1f to 1f, 1.5f to .5f, 2f to 0f)) {
                val pose = SkeletalAnimationEvaluator.evaluate(clip, time)
                for ((bone, expected) in listOf("root" to targets.first, "arm" to targets.second)) {
                    val actual = pose.bones.getValue(bone).scale
                    for ((a,b) in listOf(actual.x to expected.x, actual.y to expected.y, actual.z to expected.z))
                        assertEquals(a, 1f + (b - 1f) * factor, .00001f, "$name $bone at $time")
                }
            }
        }
    }

    @Test
    fun `retained Blockbench export loads and evaluates a two bone loop`() {
        val fixture = Paths.get(requireNotNull(javaClass.classLoader.getResource("content_fidelity/blockbench-gecko/manifest.json")).toURI()).parent
        val assets = DirectoryAssetsManager(fixture)
        val registration = SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
        try {
            assets.load()
            val prepared = ContentFidelityLoader(assets).prepare()
            try {
                val model = prepared.value.skeletal.values.flatten().single { it.format == SkeletalContentFormat.GECKOLIB }
                assertEquals(model.identifier, "geometry.unknown")
                assertEquals(model.roots.single().name, "root")
                assertEquals(model.roots.single().children.single().name, "arm")
                assertEquals(model.bones.getValue("root").pivot, Vec3f(0, 8, 0))
                assertEquals(model.bones.getValue("arm").pivot, Vec3f(0, 12, 0))
                assertEquals(model.bones.getValue("arm").cubes.single().origin, Vec3f(-4, 8, -1))
                val clip = model.animations.getValue("animation.fixture.wave")
                // The hand-authored expectations are linear interpolation of the
                // exported keyframes, including the 2-second loop boundary.
                for ((time, expected) in listOf(0.0f to 0.0f, 0.5f to 0.5f, 1.0f to 1.0f, 1.5f to 0.5f, 2.0f to 0.0f)) {
                    val pose = SkeletalAnimationEvaluator.evaluate(clip, time)
                    assertEquals(pose.bones.getValue("root").rotation.y, -90.0f * expected, 0.0001f)
                    assertEquals(pose.bones.getValue("arm").rotation.x, -90.0f * expected, 0.0001f)
                    assertEquals(pose.bones.getValue("arm").translation.y, 2.0f * expected, 0.0001f)
                    assertEquals(pose.bones.getValue("arm").scale.x, 1.0f + expected, 0.0001f)
                }
                val controllers = GeckoLibControllerSet(
                    clips = model.animations,
                    definitions = listOf(GeckoLibControllerDefinition(
                        name = "main",
                        initialClip = "animation.fixture.wave",
                        predicate = GeckoLibAnimationPredicate { _, _ -> GeckoLibControllerDecision.Play("animation.fixture.wave") },
                        triggerableAnimations = mapOf("trigger" to "animation.fixture.trigger"),
                    )),
                )
                assertTrue(controllers.trigger("trigger"))
                controllers.update(0f, GeckoLibAnimationState(0f))
                controllers.update(0f, GeckoLibAnimationState(0f))
                val triggered = controllers.update(0.5f, GeckoLibAnimationState(0.5f))
                assertEquals(triggered.bones.getValue("arm").rotation.z, 30.0f, 0.0001f)
                controllers.update(0.5f, GeckoLibAnimationState(1.0f))
                assertEquals(controllers.current("main"), null)
                controllers.update(0f, GeckoLibAnimationState(1.0f))
                assertEquals(controllers.current("main"), "animation.fixture.wave")

                // Check the actual retained hierarchy, including nested,
                // noncommuting rotations and scale, on an independent point.
                val bound = SkeletalModelBinder.bind(model).model
                val ids = AtomicInteger(1)
                val tree = BakedSkeletalTransform(0, Vec3f.EMPTY, bound.transforms.mapValues { it.value.bake(ids) })
                val baked = BakedSkeletalModel(
                    mesh = Mesh::class.java.allocate(), transform = tree, transformCount = ids.get(),
                    animations = emptyMap(), neutralAnimations = model.animations, contentIdentity = bound.contentIdentity,
                )
                val controllerRegistration = GeckoLibControllerBindingRegistry.register("acceptance:blockbench", requireNotNull(bound.contentIdentity)) {
                    listOf(GeckoLibControllerDefinition("main", "animation.fixture.wave"))
                }
                try {
                    val instance = SkeletalInstance(RenderContext::class.java.allocate(), baked, tree.instance())
                    instance.transform.reset()
                    instance.geckoAnimation.draw(0.seconds, GeckoLibAnimationState(0f))
                    instance.geckoAnimation.draw(0.seconds, GeckoLibAnimationState(0f))
                    instance.geckoAnimation.draw(1.seconds, GeckoLibAnimationState(1.0f))
                    instance.transform.transform(MMat4f().apply { clearAssign() }.unsafe)
                    val arm = instance.transform.children.getValue("root").children.getValue("arm")
                    val actual = arm.matrix.unsafe * Vec3f(1.0f / 16.0f, 12.0f / 16.0f, 0.0f)
                    assertEquals(actual.x, 0.0f, 0.0001f)
                    assertEquals(actual.y, 14.0f / 16.0f, 0.0001f)
                    assertEquals(actual.z, -2.0f / 16.0f, 0.0001f)
                } finally {
                    controllerRegistration.close()
                }
            } finally {
                prepared.cleanup.close()
            }
        } finally {
            registration.close()
            if (assets.loaded) assets.unload()
        }
    }

    @Test
    fun `face ladder retains patterned off-center Blockbench export`() {
        val fixture = Paths.get(requireNotNull(javaClass.classLoader.getResource("content_fidelity/blockbench-gecko-face-ladder/manifest.json")).toURI()).parent
        val manifest = Jackson.MAPPER.readTree(fixture.resolve("manifest.json").toFile())
        assertEquals(manifest["fixtureKind"].asText(), "face-ladder")
        assertEquals(manifest["editorVersion"].asText(), "5.1.6")
        assertEquals(manifest["editorCommit"].asText(), "92fe9bb5f94102efe8f1e477f1ed2ae44caf9094")
        val hashes = mapOf(
            "source.bbmodel" to "885efe25055165d649166fabe04bf700d48440662aeba14e706d68fcfcaa8e9c",
            "assets/acceptance/geo/fixture.geo.json" to "36d65bdd68e6d0de6d92d860668d418bf5f947e904306adb5fe903fceb83ad08",
            "assets/acceptance/animations/fixture.animation.json" to "8f7cbbf1b117697431b07b60f0c02e92db9456a41e03a110d1e86d8b337e896c",
            "textures/texture-01.png" to "e406288a624a6802be72f6d580aedb04e36e0000a6ef5368ec3e2578d7e22dbd",
        )
        for ((path, expected) in hashes) {
            val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(fixture.resolve(path)))
            assertEquals(digest.joinToString("") { "%02x".format(it) }, expected, path)
            val manifestName = if (path.startsWith("textures/")) path else fixture.resolve(path).fileName.toString()
            assertEquals(manifest["files"][manifestName].asText(), expected, path)
        }
        val texture = requireNotNull(ImageIO.read(fixture.resolve("textures/texture-01.png").toFile()))
        assertEquals(texture.width, 16)
        assertEquals(texture.height, 16)
        for ((x, y, width, height, color) in listOf(
            intArrayOf(4, 0, 4, 4, 0xffff3030.toInt()), intArrayOf(8, 0, 4, 4, 0xff30ff30.toInt()),
            intArrayOf(0, 4, 4, 8, 0xff3030ff.toInt()), intArrayOf(4, 4, 4, 8, 0xffffcc00.toInt()),
            intArrayOf(8, 4, 4, 8, 0xffff30ff.toInt()), intArrayOf(12, 4, 4, 8, 0xff00dddd.toInt()),
        )) {
            assertEquals(texture.getRGB(x + 1, y + 1), color)
            assertEquals(texture.getRGB(x, y), 0xffffffff.toInt())
            assertEquals(texture.getRGB(x + width - 1, y + height - 1), 0xff000000.toInt())
        }
        val assets = DirectoryAssetsManager(fixture)
        val registration = SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
        try {
            assets.load()
            val prepared = ContentFidelityLoader(assets).prepare()
            try {
                val model = prepared.value.skeletal.values.flatten().single { it.format == SkeletalContentFormat.GECKOLIB }
                assertEquals(model.bones.getValue("root").cubes.single().origin, Vec3f(-2, 0, 1))
                assertEquals(model.bones.getValue("root").cubes.single().size, Vec3f(4, 8, 4))
                assertEquals(model.bones.getValue("root").children.single().name, "arm")
                assertTrue(model.animations.containsKey("animation.fixture.wave"))
            } finally {
                prepared.cleanup.close()
            }
        } finally {
            registration.close()
            if (assets.loaded) assets.unload()
        }
    }

    @Test
    fun `fixture retains exact generated bytes`() {
        val fixture = Paths.get(requireNotNull(javaClass.classLoader.getResource("content_fidelity/blockbench-gecko/manifest.json")).toURI()).parent
        val hashes = mapOf(
            "source.bbmodel" to "7e66b3b508566c6ebad954be3f7ad3cde5a13d2223002b541fb81948aa43b19f",
            "assets/acceptance/geo/fixture.geo.json" to "25d29f564c210ade8974ba5f5ab04dacb546a227ae0ffbc176a11e9e4a38610c",
            "assets/acceptance/animations/fixture.animation.json" to "8f7cbbf1b117697431b07b60f0c02e92db9456a41e03a110d1e86d8b337e896c",
            "textures/texture-01.png" to "20fdda5107f40fe1d3d4f81a8a12fff9b99933f45a50a4d29d5476fc5332f5f4",
        )
        val manifest = Jackson.MAPPER.readTree(fixture.resolve("manifest.json").toFile())
        assertEquals(manifest["schema"].asInt(), 1)
        assertEquals(manifest["editorVersion"].asText(), "5.1.6")
        assertEquals(manifest["editorCommit"].asText(), "92fe9bb5f94102efe8f1e477f1ed2ae44caf9094")
        for ((path, expected) in hashes) {
            val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(fixture.resolve(path)))
            assertEquals(digest.joinToString("") { "%02x".format(it) }, expected, path)
            val manifestName = if (path.startsWith("textures/")) path else fixture.resolve(path).fileName.toString()
            assertEquals(manifest["files"][manifestName].asText(), expected, path)
        }
        val texture = ImageIO.read(fixture.resolve("textures/texture-01.png").toFile())
        assertEquals(texture.width, 16)
        assertEquals(texture.height, 16)
        assertEquals(texture.getRGB(8, 8), 0xffb46038.toInt())
    }
}
