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

package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.directory.DirectoryAssetsManager
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.assets.model.generation.ContentFidelityLoader
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalBonePose
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalPose
import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentParsers
import de.bixilon.minosoft.assets.model.skeletal.gecko.GECKO_PARSER_REGISTRATION
import de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoLibParser
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationState
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerBindingRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDefinition
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.shader.Shader
import de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinder
import de.bixilon.minosoft.gui.rendering.skeletal.instance.SkeletalInstance
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.SkeletalMesh
import de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShaderSource
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureTransparencies
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.system.opengl.OpenGlRenderSystem
import de.bixilon.minosoft.gui.rendering.system.opengl.vendor.OpenGlVendor
import de.bixilon.minosoft.gui.rendering.system.opengl.texture.OpenGlTextureArray
import de.bixilon.minosoft.gui.rendering.system.window.glfw.OpenGlContextRequest
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.PackedUV
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import de.bixilon.minosoft.test.ITUtil.allocate
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil
import org.lwjgl.BufferUtils
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.GLFWErrorCallback
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL11.*
import org.lwjgl.system.MemoryUtil.memAllocFloat
import org.lwjgl.system.MemoryUtil.memFree
import de.bixilon.minosoft.gui.rendering.system.base.buffer.GpuBufferStates
import org.lwjgl.opengl.GL13.GL_TEXTURE0
import org.lwjgl.opengl.GL13.glActiveTexture
import org.lwjgl.opengl.GL20.*
import org.lwjgl.opengl.GL30.*
import org.lwjgl.system.MemoryUtil.NULL
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import javax.imageio.ImageIO
import de.bixilon.minosoft.util.json.Jackson
import kotlin.time.Duration.Companion.milliseconds

internal fun GeckoFixtureOpenGlTest.renderMinecraftCutoutReference(jar: Path, translucent: Boolean = false, eyes: Boolean = false, eyesFog: Boolean = false, fogDistance: Float = 4f, interpolatedDistance: Boolean = false, eyesModulated: Boolean = false, cylindricalDistance: Boolean = false, cutoutFog: Boolean = false, perspectiveFog: Boolean = false): Map<Int, IntArray> {
        require(!eyesFog || eyes)
        require(!cutoutFog || !eyes && !translucent)
        require(!interpolatedDistance || eyesFog || cutoutFog)
        require(!cylindricalDistance || interpolatedDistance)
        require(!perspectiveFog || cutoutFog && cylindricalDistance)
        require(!eyesModulated || eyes && !eyesFog)
        require(fogDistance.isFinite() && fogDistance in 0f..100f)
        require(Files.isRegularFile(jar) && Files.size(jar) in 1..(256L * 1024 * 1024))
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(jar).use { input ->
            val chunk = ByteArray(65536)
            while (true) { val count = input.read(chunk); if (count < 0) break; digest.update(chunk, 0, count) }
        }
        assertEquals(digest.digest().joinToString("") { "%02x".format(it) }, "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21")
        val fragment = java.util.zip.ZipFile(jar.toFile()).use { archive ->
            val name = if (eyes) "rendertype_eyes" else if (translucent) "rendertype_entity_translucent" else "rendertype_entity_cutout_no_cull"
            if (translucent) {
                val config = requireNotNull(archive.getEntry("assets/minecraft/shaders/core/$name.json"))
                require(config.size in 1..65536)
                val blend = archive.getInputStream(config).use { Jackson.MAPPER.readTree(it.readNBytes(65537))["blend"] }
                require(blend["func"].asText() == "add" && blend["srcrgb"].asText() == "srcalpha" && blend["dstrgb"].asText() == "1-srcalpha")
            }
            val entry = requireNotNull(archive.getEntry("assets/minecraft/shaders/core/$name.fsh"))
            require(entry.size in 1..65536)
            val original = archive.getInputStream(entry).use { it.readNBytes(65537).decodeToString() }
            require(original.contains("#moj_import <fog.glsl>"))
            val fog = if (eyesFog || cutoutFog) {
                val fogEntry = requireNotNull(archive.getEntry("assets/minecraft/shaders/include/fog.glsl"))
                require(fogEntry.size in 1..65536)
                archive.getInputStream(fogEntry).use { it.readNBytes(65537).decodeToString() }.removePrefix("#version 150")
            } else "vec4 linear_fog(vec4 color, float distance, float start, float end, vec4 fogColor) { return color; }\nfloat linear_fog_fade(float distance, float start, float end) { return 1.0; }"
            original.replace("#moj_import <fog.glsl>", fog)
        }
        val vertexFog = if (interpolatedDistance) java.util.zip.ZipFile(jar.toFile()).use { archive ->
            val entry = requireNotNull(archive.getEntry("assets/minecraft/shaders/include/fog.glsl"))
            require(entry.size in 1..65536)
            archive.getInputStream(entry).use { it.readNBytes(65537).decodeToString() }.removePrefix("#version 150")
        } else ""
        val vertex = """
            #version 150
            $vertexFog
            uniform float testDepth;
            out float vertexDistance;
            out vec4 vertexColor;
            out vec4 lightMapColor;
            out vec4 overlayColor;
            out vec2 texCoord0;
            out vec4 normal;
            void main() {
                vec2 p = vec2((gl_VertexID == 1 || gl_VertexID == 2) ? 1.0 : -1.0,
                              (gl_VertexID >= 2) ? 1.0 : -1.0);
                gl_Position = ${if (perspectiveFog) "vec4(0.8027061 * p.x * 0.5, 1.428148 * p.y * 0.5, 1.0001302 * (1.0 + 0.25 * p.x) - 0.10000651 + 0.01 * testDepth, 1.0 + 0.25 * p.x)" else "vec4(p, testDepth, 1.0)"};
                vertexDistance = ${if (cylindricalDistance) "fog_distance(mat4(1.0), vec3(p * 0.5 + vec2(3.0, 4.0), 0.0), 1)" else if (interpolatedDistance) "fog_distance(mat4(1.0), vec3(p * 0.5, 0.0), 0)" else if (eyesFog || cutoutFog) fogDistance.toString() else "0.0"}; vertexColor = ${if (eyesModulated) "vec4(0.5, 0.75, 0.25, 0.5)" else "vec4(1.0)"}; lightMapColor = vec4(1.0);
                overlayColor = vec4(0.0, 0.0, 0.0, 1.0); texCoord0 = vec2(0.5); normal = vec4(0.0);
            }
        """.trimIndent()
        fun compile(type: Int, source: String): Int {
            val shader = glCreateShader(type)
            glShaderSource(shader, source); glCompileShader(shader)
            check(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(shader) }
            return shader
        }
        val previousProgram = glGetInteger(GL_CURRENT_PROGRAM)
        val previousVao = glGetInteger(GL_VERTEX_ARRAY_BINDING)
        val previousTexture = glGetInteger(GL_TEXTURE_BINDING_2D)
        val vs = compile(GL_VERTEX_SHADER, vertex)
        val fs = compile(GL_FRAGMENT_SHADER, fragment)
        val program = glCreateProgram()
        val vao = glGenVertexArrays()
        val texture = glGenTextures()
        try {
            glAttachShader(program, vs); glAttachShader(program, fs); glLinkProgram(program)
            check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
            glUseProgram(program); glBindVertexArray(vao); glBindTexture(GL_TEXTURE_2D, texture)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
            glUniform1i(glGetUniformLocation(program, "Sampler0"), glGetInteger(org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE) - GL_TEXTURE0)
            if (eyesModulated) glUniform4f(glGetUniformLocation(program, "ColorModulator"), .8f, .5f, .6f, .75f)
            else glUniform4f(glGetUniformLocation(program, "ColorModulator"), 1f, 1f, 1f, 1f)
            if (eyesFog || cutoutFog) {
                glUniform1f(glGetUniformLocation(program, "FogStart"), if (interpolatedDistance && !cylindricalDistance) 0.1f else 2f)
                glUniform1f(glGetUniformLocation(program, "FogEnd"), if (interpolatedDistance && !cylindricalDistance) 1f else 6f)
                if (cutoutFog) glUniform4f(glGetUniformLocation(program, "FogColor"), 0.2f, 0.4f, 0.8f, 0.5f)
            }
            val depth = glGetUniformLocation(program, "testDepth")
            fun draw(red: Int, blue: Int, alpha: Int, z: Float, green: Int = 0) {
                val pixel = BufferUtils.createByteBuffer(4).put(red.toByte()).put(green.toByte()).put(blue.toByte()).put(alpha.toByte()).flip()
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixel)
                glUniform1f(depth, z); glDrawArrays(GL_TRIANGLE_FAN, 0, 4)
            }
            return listOf(0, 1, 25, 26, 128, 255).associateWith { alpha ->
                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                if (eyesModulated) {
                    glDisable(GL_BLEND); glDepthMask(true); draw(128, 192, alpha, -0.25f, green = 64)
                } else if (eyes) {
                    glDisable(GL_BLEND); glDepthMask(true); draw(0, 255, 255, 0.25f)
                    glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE); glDepthMask(false)
                    draw(255, 0, alpha, -0.25f); glDepthMask(true); glDisable(GL_BLEND)
                } else if (translucent) {
                    glDisable(GL_BLEND); glDepthMask(true); draw(0, 255, 255, 0.25f)
                    glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA); glDepthMask(false)
                    draw(255, 0, alpha, -0.25f); glDepthMask(true); glDisable(GL_BLEND)
                } else {
                    draw(255, 0, alpha, -0.25f); draw(0, 255, 255, 0.25f)
                }
                glFinish()
                val frame = readPixels()
                if (cutoutFog && alpha >= 26) {
                    val rgba = BufferUtils.createByteBuffer(4)
                    glReadPixels(GeckoFixtureOpenGlTest.SIZE / 2, GeckoFixtureOpenGlTest.SIZE / 2, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, rgba)
                    assertTrue(kotlin.math.abs((rgba[3].toInt() and 255) - alpha) <= 1, "Pinned cutout fog changed alpha $alpha")
                }
                if (eyesModulated && alpha == 128) {
                    val rgba = BufferUtils.createByteBuffer(4)
                    glReadPixels(GeckoFixtureOpenGlTest.SIZE / 2, GeckoFixtureOpenGlTest.SIZE / 2, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, rgba)
                    assertTrue((rgba[3].toInt() and 255) in 46..50, "Pinned eyes modulation alpha differs: ${rgba[3].toInt() and 255}")
                }
                val pixel = frame[(GeckoFixtureOpenGlTest.SIZE / 2) * GeckoFixtureOpenGlTest.SIZE + GeckoFixtureOpenGlTest.SIZE / 2]
                val revealsRear = (pixel and 255) > 200 && (pixel shr 16 and 255) < 20
                if (eyesModulated) assertTrue((pixel shr 16 and 255) in 49..53 && (pixel shr 8 and 255) in 22..26 && (pixel and 255) in 27..31, "Pinned eyes modulation produced $pixel")
                else if (eyes && !eyesFog) assertTrue((pixel shr 16 and 255) > 250 && (pixel and 255) > 250, "Pinned eyes alpha $alpha produced $pixel")
                else if (eyesFog) {
                    if (!interpolatedDistance && fogDistance == 4f) assertTrue(kotlin.math.abs((pixel shr 16 and 255) - 128) <= 2, "Pinned fogged eyes alpha $alpha produced $pixel")
                }
                else if (cutoutFog) Unit
                else if (!translucent) assertEquals(revealsRear, alpha < 26, "Pinned shader alpha $alpha produced $pixel")
                else {
                    val red = pixel shr 16 and 255; val blue = pixel and 255
                    val expectedRed = if (alpha < 26) 0 else alpha
                    assertTrue(kotlin.math.abs(red - expectedRed) <= 2 && kotlin.math.abs(blue - (255 - expectedRed)) <= 2, "Pinned translucent alpha $alpha produced $pixel")
                }
                frame
            }
        } finally {
            glUseProgram(previousProgram); glBindVertexArray(previousVao); glBindTexture(GL_TEXTURE_2D, previousTexture)
            glDeleteTextures(texture); glDeleteVertexArrays(vao); glDeleteProgram(program); glDeleteShader(vs); glDeleteShader(fs)
        }
    }

internal fun GeckoFixtureOpenGlTest.saveCutoutComparison(root: Path, reference: Map<Int, IntArray>, native: Map<Int, IntArray>, translucentReference: Map<Int, IntArray>, translucentNative: Map<Int, IntArray>, eyesReference: Map<Int, IntArray>, eyesNative: Map<Int, IntArray>, eyesColors: Map<String, IntArray>) {
        val path = root.resolve("cutout")
        Files.createDirectories(path)
        val alphas = listOf(0, 1, 25, 26, 128, 255)
        val hashes = linkedMapOf<String, String>()
        fun save(name: String, frame: IntArray) {
            val image = BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB)
            for (y in 0 until 32) for (x in 0 until 32) {
                image.setRGB(x, 31 - y, frame[(GeckoFixtureOpenGlTest.SIZE / 2 - 16 + y) * GeckoFixtureOpenGlTest.SIZE + GeckoFixtureOpenGlTest.SIZE / 2 - 16 + x])
            }
            val bytes = ByteArrayOutputStream().use { output -> check(ImageIO.write(image, "png", output)); output.toByteArray() }
            Files.write(path.resolve(name), bytes, StandardOpenOption.CREATE_NEW)
            hashes[name] = sha256(bytes)
        }
        for (alpha in alphas) for ((label, frames) in listOf("minecraft" to reference, "minosoft" to native, "translucent-minecraft" to translucentReference, "translucent-minosoft" to translucentNative, "eyes-minecraft" to eyesReference, "eyes-minosoft" to eyesNative))
            save("$label-alpha-$alpha.png", frames.getValue(alpha))
        require(eyesColors.keys == setOf("minecraft", "minosoft", "white-control"))
        eyesColors.forEach { (label, frame) -> save("eyes-color-$label.png", frame) }
        val record = Jackson.MAPPER.createObjectNode().apply {
            put("schema", 1); put("kind", "gecko-cutout-alpha-gpu-control")
            put("minecraftJarSha256", "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21")
            put("glVendor", glGetString(GL_VENDOR)); put("glRenderer", glGetString(GL_RENDERER)); put("glVersion", glGetString(GL_VERSION))
            val outputs = putObject("frames"); hashes.forEach { (name, hash) -> outputs.put(name, hash) }
        }
        Files.writeString(path.resolve("manifest.json"), Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(record) + "\n", StandardOpenOption.CREATE_NEW)
        val page = """<!doctype html><html lang="en"><meta charset="utf-8"><title>Cutout alpha GPU control</title>
            <style>body{font:16px system-ui;background:#1b2028;color:white}table{border-spacing:1rem}img{width:128px;image-rendering:pixelated}a{color:#a8d4ff}</style>
            <h1>Cutout alpha GPU control</h1><p>Red is the front surface; blue is the farther surface revealed when the front fragment is discarded. These are center crops of actual GPU frames. The Minecraft fragment comes from the pinned jar with identity fog and controlled lighting; this is not a Minecraft game framebuffer. Brightness and geometry may differ.</p>
            <table><thead><tr><th>Texture alpha</th><th>Minecraft fragment</th><th>Minosoft skeletal</th></tr></thead><tbody>${alphas.joinToString("") { alpha ->
                "<tr><th>$alpha / 255</th><td><img src=\"minecraft-alpha-$alpha.png\" alt=\"Minecraft alpha $alpha\"></td><td><img src=\"minosoft-alpha-$alpha.png\" alt=\"Minosoft alpha $alpha\"></td></tr>"
            }}</tbody></table><h2>Translucent blending</h2><p>The blue rear surface is drawn first, then the red front surface with the pinned shader's blend factors and a 0.1 cutoff.</p>
            <table><thead><tr><th>Texture alpha</th><th>Minecraft fragment</th><th>Minosoft skeletal</th></tr></thead><tbody>${alphas.joinToString("") { alpha ->
                "<tr><th>$alpha / 255</th><td><img src=\"translucent-minecraft-alpha-$alpha.png\" alt=\"Minecraft translucent alpha $alpha\"></td><td><img src=\"translucent-minosoft-alpha-$alpha.png\" alt=\"Minosoft translucent alpha $alpha\"></td></tr>"
            }}</tbody></table><h2>Eyes additive blending</h2><p>The red texel has nonzero RGB even at zero alpha. A side-facing normal distinguishes directional shading from the unshaded Minecraft eyes vertex color. The pinned Minecraft eyes fragment and native skeletal shader run with identity fog, controlled lighting and additive blending; these are not game framebuffer captures.</p>
            <table><thead><tr><th>Texture alpha</th><th>Minecraft eyes fragment</th><th>Minosoft skeletal</th></tr></thead><tbody>${alphas.joinToString("") { alpha ->
                "<tr><th>$alpha / 255</th><td><img src=\"eyes-minecraft-alpha-$alpha.png\" alt=\"Minecraft eyes alpha $alpha\"></td><td><img src=\"eyes-minosoft-alpha-$alpha.png\" alt=\"Minosoft eyes alpha $alpha\"></td></tr>"
            }}</tbody></table><h2>Eyes color modulation</h2><p>A partially transparent multicolor texel uses nonwhite reference colors and their product as native tint. The white-tint control shows the unmodulated native result. The alpha channel is checked separately; these crops show RGB.</p>
            <figure><img src="eyes-color-minecraft.png" alt="Minecraft modulated eyes"><img src="eyes-color-minosoft.png" alt="Minosoft modulated eyes"><img src="eyes-color-white-control.png" alt="White tint negative control"><figcaption>Minecraft fragment, Minosoft native shader, white-tint negative control</figcaption></figure>
            <p><a href="manifest.json">Evidence manifest</a></p></html>""".trimIndent()
        Files.writeString(path.resolve("index.html"), page, StandardOpenOption.CREATE_NEW)
    }

internal fun GeckoFixtureOpenGlTest.saveGlowControl(root: Path, expected: IntArray, actual: IntArray, negative: IntArray) {
        val path = root.resolve("automatic-glow")
        Files.createDirectories(path)
        val hashes = linkedMapOf<String, String>()
        for ((name, pixels) in listOf("unsplit-reference.png" to expected, "split-glow.png" to actual, "equal-depth-control.png" to negative)) {
            val image = BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB)
            for (y in 0 until 32) for (x in 0 until 32) image.setRGB(x, 31 - y, pixels[(GeckoFixtureOpenGlTest.SIZE / 2 - 16 + y) * GeckoFixtureOpenGlTest.SIZE + GeckoFixtureOpenGlTest.SIZE / 2 - 16 + x])
            val bytes = ByteArrayOutputStream().use { output -> check(ImageIO.write(image, "png", output)); output.toByteArray() }
            Files.write(path.resolve(name), bytes, StandardOpenOption.CREATE_NEW)
            hashes[name] = sha256(bytes)
        }
        val manifest = Jackson.MAPPER.createObjectNode().put("schema", 1).put("kind", "gecko-auto-glow-native-depth-control")
        val images = manifest.putObject("images"); hashes.forEach { (name, hash) -> images.put(name, hash) }
        Files.writeString(path.resolve("manifest.json"), Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(manifest) + "\n", StandardOpenOption.CREATE_NEW)
        Files.writeString(path.resolve("index.html"), """<!doctype html><meta charset="utf-8"><title>Automatic glow depth control</title><h1>Automatic glow depth control</h1><p>The split native pass matches the unsplit native reference. The equal-depth control exposes the background where the base was removed. This is a native OpenGL state control, not a Minecraft framebuffer comparison.</p><figure><img src="unsplit-reference.png" alt="Unsplit reference"><figcaption>Unsplit reference</figcaption></figure><figure><img src="split-glow.png" alt="Split glow"><figcaption>Split base and glow</figcaption></figure><figure><img src="equal-depth-control.png" alt="Equal-depth control"><figcaption>Equal-depth negative control</figcaption></figure><p><a href="manifest.json">Manifest</a></p>""", StandardOpenOption.CREATE_NEW)
    }
