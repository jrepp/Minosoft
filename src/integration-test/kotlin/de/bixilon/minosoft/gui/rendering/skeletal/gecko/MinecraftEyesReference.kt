/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import com.fasterxml.jackson.databind.JsonNode
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL13.*
import org.lwjgl.opengl.GL15.*
import org.lwjgl.opengl.GL20.*
import org.lwjgl.opengl.GL30.*
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile
import javax.imageio.ImageIO

/** Pinned Minecraft eyes fragment, with a controlled white vertex color and identity fog. */
internal class MinecraftEyesReference(jar: Path, png: ByteArray, basePng: ByteArray) : AutoCloseable {
    private val program: Int
    private val vertexShader: Int
    private val fragmentShader: Int
    private val vao: Int
    private val buffer: Int
    private val texture: Int
    private val baseTexture: Int

    init {
        require(Files.isRegularFile(jar) && Files.size(jar) in 1..(256L * 1024 * 1024))
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(jar).use { input ->
            val chunk = ByteArray(65536)
            while (true) { val count = input.read(chunk); if (count < 0) break; digest.update(chunk, 0, count) }
        }
        require(digest.digest().joinToString("") { "%02x".format(it) } == "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21")
        val fragment = ZipFile(jar.toFile()).use { archive ->
            val entry = requireNotNull(archive.getEntry("assets/minecraft/shaders/core/rendertype_eyes.fsh"))
            require(entry.size in 1..65536)
            val original = archive.getInputStream(entry).use { it.readNBytes(65537).decodeToString() }
            require(original.contains("#moj_import <fog.glsl>"))
            require(original.contains("fragColor = color * ColorModulator"))
            original.replace("#moj_import <fog.glsl>", "float linear_fog_fade(float distance, float start, float end) { return 1.0; }\nuniform bool uReferenceBaseCutout;")
                .replace("fragColor = color * ColorModulator", "if (uReferenceBaseCutout && color.a < 0.1) discard;\n    fragColor = color * ColorModulator")
        }
        val vertex = """#version 150
            in vec3 Position;
            in vec2 UV0;
            uniform mat4 Projection;
            out float vertexDistance;
            out vec4 vertexColor;
            out vec2 texCoord0;
            void main() {
                gl_Position = Projection * vec4(Position, 1.0);
                vertexDistance = 0.0;
                vertexColor = vec4(1.0);
                texCoord0 = UV0;
            }
        """.trimIndent()
        fun compile(kind: Int, source: String): Int {
            val shader = glCreateShader(kind)
            glShaderSource(shader, source); glCompileShader(shader)
            check(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(shader) }
            return shader
        }
        vertexShader = compile(GL_VERTEX_SHADER, vertex)
        fragmentShader = compile(GL_FRAGMENT_SHADER, fragment)
        program = glCreateProgram()
        glAttachShader(program, vertexShader); glAttachShader(program, fragmentShader)
        glBindAttribLocation(program, 0, "Position"); glBindAttribLocation(program, 1, "UV0")
        glLinkProgram(program)
        check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
        vao = glGenVertexArrays(); buffer = glGenBuffers(); texture = glGenTextures(); baseTexture = glGenTextures()
        val active = glGetInteger(GL_ACTIVE_TEXTURE); glActiveTexture(GL_TEXTURE0)
        val previous = glGetInteger(GL_TEXTURE_BINDING_2D)
        try {
            for ((target, bytes) in listOf(texture to png, baseTexture to basePng)) {
                val image = requireNotNull(ImageIO.read(bytes.inputStream()))
                require(image.width in 1..2048 && image.height in 1..2048)
                val rgba = BufferUtils.createByteBuffer(image.width * image.height * 4)
                for (y in 0 until image.height) for (x in 0 until image.width) {
                    val pixel = image.getRGB(x, y)
                    rgba.put((pixel shr 16).toByte()).put((pixel shr 8).toByte()).put(pixel.toByte()).put((pixel ushr 24).toByte())
                }
                rgba.flip(); glBindTexture(GL_TEXTURE_2D, target)
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, image.width, image.height, 0, GL_RGBA, GL_UNSIGNED_BYTE, rgba)
            }
        } finally { glBindTexture(GL_TEXTURE_2D, previous); glActiveTexture(active) }
    }

    fun draw(rows: JsonNode, projection: FloatArray, baseCutout: Boolean = false) {
        require(rows.isArray && rows.size() % 4 == 0 && projection.size == 16)
        require(projection[10] < 0f) { "Eyes reference requires an OpenGL camera looking toward negative Z." }
        val vertices = BufferUtils.createFloatBuffer(rows.size() / 4 * 6 * 5)
        // Captured rows are already in GeckoLib/Minecraft emitted quad order.
        for (offset in 0 until rows.size() step 4) for (index in listOf(0, 1, 2, 2, 3, 0)) {
            val row = rows[offset + index]
            for (component in 0..4) vertices.put(row[component].floatValue())
        }
        vertices.flip()
        val previousProgram = glGetInteger(GL_CURRENT_PROGRAM)
        val previousVao = glGetInteger(GL_VERTEX_ARRAY_BINDING)
        val previousArray = glGetInteger(GL_ARRAY_BUFFER_BINDING)
        val active = glGetInteger(GL_ACTIVE_TEXTURE); glActiveTexture(GL_TEXTURE0)
        val previousTexture = glGetInteger(GL_TEXTURE_BINDING_2D)
        try {
            glUseProgram(program); glBindVertexArray(vao); glBindBuffer(GL_ARRAY_BUFFER, buffer)
            glBufferData(GL_ARRAY_BUFFER, vertices, GL_STREAM_DRAW)
            glVertexAttribPointer(0, 3, GL_FLOAT, false, 20, 0L); glEnableVertexAttribArray(0)
            glVertexAttribPointer(1, 2, GL_FLOAT, false, 20, 12L); glEnableVertexAttribArray(1)
            glBindTexture(GL_TEXTURE_2D, if (baseCutout) baseTexture else texture); glUniform1i(glGetUniformLocation(program, "Sampler0"), 0)
            glUniform1i(glGetUniformLocation(program, "uReferenceBaseCutout"), if (baseCutout) 1 else 0)
            glUniform4f(glGetUniformLocation(program, "ColorModulator"), 1f, 1f, 1f, 1f)
            glUniformMatrix4fv(glGetUniformLocation(program, "Projection"), false, BufferUtils.createFloatBuffer(16).put(projection).flip())
            glDrawArrays(GL_TRIANGLES, 0, rows.size() / 4 * 6)
        } finally {
            glBindTexture(GL_TEXTURE_2D, previousTexture); glActiveTexture(active)
            glBindBuffer(GL_ARRAY_BUFFER, previousArray); glBindVertexArray(previousVao); glUseProgram(previousProgram)
        }
    }

    override fun close() {
        glDeleteTextures(texture); glDeleteTextures(baseTexture); glDeleteBuffers(buffer); glDeleteVertexArrays(vao)
        glDeleteProgram(program); glDeleteShader(vertexShader); glDeleteShader(fragmentShader)
    }
}
