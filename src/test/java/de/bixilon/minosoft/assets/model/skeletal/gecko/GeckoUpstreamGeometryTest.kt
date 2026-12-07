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

package de.bixilon.minosoft.assets.model.skeletal.gecko

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.model.skeletal.SkeletalUv
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeckoUpstreamGeometryTest {
    @Test
    fun `pinned Minecraft entity cutout discards sampled alpha below one tenth`() {
        val minecraft = System.getProperty("gecko.minecraftJar")
        assumeTrue(minecraft != null, "Reference artifact not configured")
        val jar = Path.of(requireNotNull(minecraft)).toAbsolutePath().normalize()
        assertEquals(MINECRAFT_SHA256, digest(jar, "SHA-256"))
        ZipFile(jar.toFile()).use { archive ->
            val entry = requireNotNull(archive.getEntry("assets/minecraft/shaders/core/rendertype_entity_cutout_no_cull.fsh"))
            require(entry.size in 1..65536)
            val shader = archive.getInputStream(entry).use { it.readNBytes(65537).decodeToString() }
            assertTrue(Regex("if\\s*\\(\\s*color\\.a\\s*<\\s*0\\.1\\s*\\)\\s*\\{\\s*discard\\s*;").containsMatchIn(shader))
            assertTrue(shader.indexOf("discard;") < shader.indexOf("color *= vertexColor"))
        }
        assertTrue(25f / 255f < 0.1f)
        assertTrue(26f / 255f >= 0.1f)
    }

    @Test
    fun `Blockbench export geometry agrees with exact GeckoLib Minecraft reference`() {
        val reference = System.getProperty("gecko.referenceJar")
        val minecraft = System.getProperty("gecko.minecraftJar")
        val fixture = System.getProperty("gecko.fixtureGeometry")
        assumeTrue(reference != null && minecraft != null && fixture != null, "Reference artifacts not configured")
        val geckoJar = Path.of(requireNotNull(reference)).toAbsolutePath().normalize()
        val minecraftJar = Path.of(requireNotNull(minecraft)).toAbsolutePath().normalize()
        assertEquals(GECKO_SHA512, digest(geckoJar, "SHA-512"))
        assertEquals(MINECRAFT_SHA256, digest(minecraftJar, "SHA-256"))
        val geometryPath = Path.of(requireNotNull(fixture))
        val bytes = Files.readAllBytes(geometryPath)
        val native = GeckoLibParser().parseGeometry(ResourceLocation.of("acceptance:geo/fixture.geo.json"), bytes.inputStream()).models.single()
        val nested = Files.createTempFile("geckolib-reference-mclib-", ".jar")
        try {
            ZipFile(geckoJar.toFile()).use { archive ->
                val entry = requireNotNull(archive.getEntry("META-INF/jars/mclib-20.jar"))
                require(entry.size in 1..MAX_NESTED_BYTES) { "Invalid embedded mclib" }
                archive.getInputStream(entry).use { input -> Files.write(nested, input.readNBytes(MAX_NESTED_BYTES.toInt() + 1)) }
                require(Files.size(nested) == entry.size) { "Embedded mclib size mismatch" }
            }
            URLClassLoader(arrayOf(geckoJar.toUri().toURL(), minecraftJar.toUri().toURL(), nested.toUri().toURL()), javaClass.classLoader).use { loader ->
                val upstreamType = loader.loadClass("software.bernie.geckolib.loading.json.raw.Model")
                val gson = loader.loadClass("software.bernie.geckolib.util.JsonUtil").getField("GEO_GSON").get(null)
                val parsed = gson.javaClass.getMethod("fromJson", String::class.java, Class::class.java)
                    .invoke(gson, bytes.toString(Charsets.UTF_8), upstreamType)
                val geometries = upstreamType.getMethod("minecraftGeometry").invoke(parsed) as Array<*>
                assertEquals(geometries.size, 1)
                val geometry = requireNotNull(geometries.single())
                val description = geometry.javaClass.getMethod("modelProperties").invoke(geometry)
                assertEquals(description.javaClass.getMethod("identifier").invoke(description), native.identifier)
                val bones = geometry.javaClass.getMethod("bones").invoke(geometry) as Array<*>
                assertEquals(bones.size, native.bones.size)
                for (entry in bones) {
                    val bone = requireNotNull(entry)
                    val name = bone.javaClass.getMethod("name").invoke(bone) as String
                    val expected = native.bones.getValue(name)
                    assertContentEquals((bone.javaClass.getMethod("pivot").invoke(bone) as DoubleArray).map(Double::toFloat), expected.pivot.components())
                    val parent = bone.javaClass.getMethod("parent").invoke(bone) as String?
                    val nativeParent = native.bones.values.singleOrNull { candidate -> candidate.children.any { it.name == name } }?.name
                    assertEquals(parent, nativeParent)
                    val cubes = bone.javaClass.getMethod("cubes").invoke(bone) as Array<*>
                    assertEquals(cubes.size, expected.cubes.size)
                    for ((index, cubeValue) in cubes.withIndex()) {
                        val cube = requireNotNull(cubeValue)
                        val local = expected.cubes[index]
                        assertContentEquals((cube.javaClass.getMethod("origin").invoke(cube) as DoubleArray).map(Double::toFloat), local.origin.components())
                        assertContentEquals((cube.javaClass.getMethod("size").invoke(cube) as DoubleArray).map(Double::toFloat), local.size.components())
                        val uv = cube.javaClass.getMethod("uv").invoke(cube)
                        assertTrue(uv.javaClass.getMethod("isBoxUV").invoke(uv) as Boolean)
                        val actualUv = uv.javaClass.getMethod("boxUVCoords").invoke(uv) as DoubleArray
                        val localUv = local.uv as SkeletalUv.Box
                        assertContentEquals(actualUv.map(Double::toFloat), listOf(localUv.offset.x, localUv.offset.y))
                    }
                }
            }
        } finally {
            Files.deleteIfExists(nested)
        }
    }

    private fun Vec3f.components() = listOf(x, y, z)

    private fun digest(path: Path, algorithm: String): String {
        require(Files.isRegularFile(path) && Files.size(path) in 1..MAX_REFERENCE_BYTES) { "Invalid reference artifact" }
        val hasher = MessageDigest.getInstance(algorithm)
        Files.newInputStream(path).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                hasher.update(buffer, 0, read)
            }
        }
        return hasher.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val MAX_REFERENCE_BYTES = 256L * 1024 * 1024
        const val MAX_NESTED_BYTES = 16L * 1024 * 1024
        const val GECKO_SHA512 = "6b4a56e58019fd59e2b63cfd703525d837e21f82657a5c81e27f2900db5ef624f1938a33032ec4157e3e87083847f62c0f37e0dd21aec676953b577db0ac2568"
        const val MINECRAFT_SHA256 = "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21"
    }
}
