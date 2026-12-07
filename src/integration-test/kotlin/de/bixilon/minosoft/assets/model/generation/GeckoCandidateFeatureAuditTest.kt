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

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.minosoft.util.json.Jackson
import de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoInheritedMirrorControl
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test

class GeckoCandidateFeatureAuditTest {
    @Test
    fun `malformed bone and cube mirror flags require review`() {
        val root = "content_fidelity/blockbench-gecko-explicit-mirror/"
        fun bytes(name: String) = requireNotNull(javaClass.classLoader.getResourceAsStream(root + name)).use { it.readBytes() }
        val geometry = Jackson.MAPPER.readTree(bytes("fixture.geo.json"))
        val bone = geometry["minecraft:geometry"][0]["bones"][0] as ObjectNode
        val cube = bone["cubes"][0] as ObjectNode
        bone.put("mirror", "true")
        cube.put("mirror", 1)
        val names = listOf(Jackson.MAPPER.readTree(bytes("manifest.json"))["textures"][0]["name"].asText())
        fun audit() = inspect(bytes("source.bbmodel"), Jackson.MAPPER.writeValueAsBytes(geometry), bytes("fixture.animation.json"), names)
        val bad = audit()
        assertTrue(bad.findings.any { it.path == "geometry.models[0].bones[0].mirror" && it.reason.contains("boolean") })
        assertTrue(bad.findings.any { it.path == "geometry.models[0].bones[0].cubes[0].mirror" && it.reason.contains("boolean") })
        bone.put("mirror", true)
        cube.put("mirror", false)
        assertTrue(audit().findings.none { it.reason == "Expected a boolean mirror flag" })
    }

    @Test
    fun `Blockbench inherited mirror export is flagged for GeckoLib review`() {
        val root = "content_fidelity/blockbench-gecko-inherited-mirror/"
        fun bytes(name: String) = requireNotNull(javaClass.classLoader.getResourceAsStream(root + name)).use { it.readBytes() }
        val manifest = Jackson.MAPPER.readTree(bytes("manifest.json"))
        for (name in listOf("source.bbmodel", "fixture.geo.json", "fixture.animation.json", "textures/texture-01.png")) {
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes(name)).joinToString("") { "%02x".format(it) }
            assertEquals(hash, manifest["files"][name].asText(), name)
        }
        val source = Jackson.MAPPER.readTree(bytes("source.bbmodel"))
        assertTrue(source["groups"][0]["mirror_uv"].asBoolean())
        assertTrue(source["elements"][0]["mirror_uv"].asBoolean())
        val bone = Jackson.MAPPER.readTree(bytes("fixture.geo.json"))["minecraft:geometry"][0]["bones"][0]
        assertTrue(bone["mirror"].asBoolean())
        assertTrue(!bone["cubes"][0].has("mirror"))
        val control = requireNotNull(GeckoInheritedMirrorControl.derive(bytes("fixture.geo.json")))
        assertEquals(control.changedPaths, listOf("geometry.models[0].bones[0].cubes[0].mirror"))
        assertTrue(Jackson.MAPPER.readTree(control.geometry)["minecraft:geometry"][0]["bones"][0]["cubes"][0]["mirror"].booleanValue())
        assertTrue(GeckoInheritedMirrorControl.derive(control.geometry) == null)
        val result = inspect(bytes("source.bbmodel"), bytes("fixture.geo.json"), bytes("fixture.animation.json"), listOf(manifest["textures"][0]["name"].asText()))
        assertTrue(result.findings.any { it.path.endsWith("cubes[0].mirror") && it.reason.contains("does not inherit") }, result.findings.toString())
    }

    @Test
    fun `embedded texture pixel comparison detects changed and unverifiable exports`() {
        val image = java.awt.image.BufferedImage(2, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        image.setRGB(0, 0, 0xffaabbcc.toInt()); image.setRGB(1, 0, 0x80ff0000.toInt())
        fun png(): ByteArray = java.io.ByteArrayOutputStream().use { out -> javax.imageio.ImageIO.write(image, "png", out); out.toByteArray() }
        val original = png()
        val source = Jackson.MAPPER.createObjectNode()
        val texture = source.putArray("textures").addObject()
        texture.put("source", "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(original))
        fun inspectTexture(output: ByteArray) = GeckoCandidateTextureAudit.inspect(Jackson.MAPPER.writeValueAsBytes(source), listOf(output))
        assertTrue(inspectTexture(original).isEmpty())
        image.setRGB(1, 0, 0x80ff0100.toInt())
        assertTrue(inspectTexture(png()).any { it.reason.contains("differ at 1 pixels") })
        texture.put("source", "external.png")
        assertTrue(inspectTexture(original).any { it.reason.contains("external") })
        texture.put("source", "data:image/png;base64,invalid!")
        assertTrue(inspectTexture(original).any { it.reason.contains("invalid base64") })
        texture.put("layers_enabled", true)
        assertTrue(inspectTexture(original).any { it.reason.contains("Layered") })
    }

    @Test
    fun `retained Blockbench fixture embedded pixels match texture export`() {
        val root = "content_fidelity/blockbench-gecko-per-face/"
        fun bytes(name: String) = requireNotNull(javaClass.classLoader.getResourceAsStream(root + name)).use { it.readBytes() }
        val findings = GeckoCandidateTextureAudit.inspect(bytes("source.bbmodel"), listOf(bytes("textures/texture-01.png")))
        assertTrue(findings.isEmpty(), findings.toString())
    }

    @Test
    fun `Blockbench per-face export preserves six asymmetric UV rectangles`() {
        val root = "content_fidelity/blockbench-gecko-per-face/"
        fun bytes(name: String) = requireNotNull(javaClass.classLoader.getResourceAsStream(root + name)).use { it.readBytes() }
        val manifest = Jackson.MAPPER.readTree(bytes("manifest.json"))
        for (name in listOf("source.bbmodel", "fixture.geo.json", "fixture.animation.json", "textures/texture-01.png")) {
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes(name)).joinToString("") { "%02x".format(it) }
            assertEquals(hash, manifest["files"][name].asText(), name)
        }
        val uv = Jackson.MAPPER.readTree(bytes("fixture.geo.json"))["minecraft:geometry"][0]["bones"][0]["cubes"][0]["uv"]
        assertEquals(uv["north"]["uv"].map { it.asInt() }, listOf(2, 3))
        assertEquals(uv["north"]["uv_size"].map { it.asInt() }, listOf(5, 6))
        assertEquals(uv["up"]["uv"].map { it.asInt() }, listOf(5, 8))
        assertEquals(uv["up"]["uv_size"].map { it.asInt() }, listOf(-4, -6))
        assertEquals(uv["down"]["uv"].map { it.asInt() }, listOf(7, 6))
        assertEquals(uv["down"]["uv_size"].map { it.asInt() }, listOf(-4, -5))
        val result = inspect(bytes("source.bbmodel"), bytes("fixture.geo.json"), bytes("fixture.animation.json"), listOf(manifest["textures"][0]["name"].asText()))
        assertTrue(result.findings.none { it.path == "source.elements" }, result.findings.toString())
        assertTrue("geometry.face_uv" in result.features)
    }

    @Test
    fun `Blockbench bone rotation ladder preserves hierarchy transforms`() {
        val root = "content_fidelity/blockbench-gecko-bone-rotation-ladder/"
        fun bytes(name: String) = requireNotNull(javaClass.classLoader.getResourceAsStream(root + name)).use { it.readBytes() }
        val manifest = Jackson.MAPPER.readTree(bytes("manifest.json"))
        for (name in listOf("source.bbmodel", "fixture.geo.json", "fixture.animation.json", "textures/texture-01.png")) {
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes(name)).joinToString("") { "%02x".format(it) }
            assertEquals(hash, manifest["files"][name].asText(), name)
        }
        val bones = Jackson.MAPPER.readTree(bytes("fixture.geo.json"))["minecraft:geometry"][0]["bones"]
        assertEquals(bones[0]["rotation"].map { it.doubleValue() }, listOf(-15.0, 25.0, 35.0))
        assertEquals(bones[1]["rotation"].map { it.doubleValue() }, listOf(10.0, -30.0, -20.0))
        val result = inspect(bytes("source.bbmodel"), bytes("fixture.geo.json"), bytes("fixture.animation.json"), listOf(manifest["textures"][0]["name"].asText()))
        assertTrue(result.findings.none { it.path == "source.outliner" || it.path == "source.elements" }, result.findings.toString())
        assertTrue("geometry.bone_rotation" in result.features)
    }

    @Test
    fun `Blockbench rotation ladder retains transformed cubes and passes source audit`() {
        val root = "content_fidelity/blockbench-gecko-rotation-ladder/"
        fun bytes(name: String) = requireNotNull(javaClass.classLoader.getResourceAsStream(root + name)).use { it.readBytes() }
        val manifest = Jackson.MAPPER.readTree(bytes("manifest.json"))
        assertEquals(manifest["fixtureKind"].asText(), "rotation-ladder")
        for (name in listOf("source.bbmodel", "fixture.geo.json", "fixture.animation.json", "textures/texture-01.png")) {
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes(name)).joinToString("") { "%02x".format(it) }
            assertEquals(hash, manifest["files"][name].asText(), name)
        }
        val geometry = Jackson.MAPPER.readTree(bytes("fixture.geo.json"))
        val cubes = geometry["minecraft:geometry"][0]["bones"].flatMap { it["cubes"]?.toList() ?: emptyList() }
        fun values(index: Int, name: String) = cubes[index][name].map { it.doubleValue() }
        assertEquals(values(0, "rotation"), listOf(-22.5, 45.0, 67.5))
        assertEquals(values(0, "pivot"), listOf(-1.0, 2.0, -3.0))
        assertEquals(values(1, "rotation"), listOf(30.0, -15.0, 0.0))
        assertEquals(values(1, "pivot"), listOf(1.0, 10.0, 2.0))
        val result = inspect(bytes("source.bbmodel"), bytes("fixture.geo.json"), bytes("fixture.animation.json"), listOf(manifest["textures"][0]["name"].asText()))
        assertTrue(result.findings.none { it.path == "source.elements" }, result.findings.toString())
        assertTrue("geometry.cube_rotation" in result.features)
    }

    @Test
    fun `retained Blockbench cutout fixture preserves its exports and alpha`() {
        val root = "content_fidelity/blockbench-gecko-cutout/"
        fun bytes(name: String) = requireNotNull(javaClass.classLoader.getResourceAsStream(root + name)).use { it.readBytes() }
        val manifest = Jackson.MAPPER.readTree(bytes("manifest.json"))
        assertEquals(manifest["fixtureKind"].asText(), "cutout")
        for (name in listOf("source.bbmodel", "fixture.geo.json", "fixture.animation.json", "textures/texture-01.png")) {
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes(name)).joinToString("") { "%02x".format(it) }
            assertEquals(hash, manifest["files"][name].asText(), name)
        }
        val image = requireNotNull(javax.imageio.ImageIO.read(bytes("textures/texture-01.png").inputStream()))
        assertEquals(GeckoCandidatePreflightTest.countAlpha(image), GeckoCandidatePreflightTest.TextureAlphaCounts(232, 24, 0))
    }

    @Test
    fun `texture alpha inventory distinguishes transparent partial and opaque pixels`() {
        val image = java.awt.image.BufferedImage(6, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        image.setRGB(0, 0, 0x00ff0000)
        image.setRGB(1, 0, 0x0100ff00)
        image.setRGB(2, 0, 0x80ffffff.toInt())
        image.setRGB(3, 0, 0xffffffff.toInt())
        image.setRGB(4, 0, 0x19ffffff)
        image.setRGB(5, 0, 0x1affffff)
        assertEquals(GeckoCandidatePreflightTest.countAlpha(image), GeckoCandidatePreflightTest.TextureAlphaCounts(1, 1, 4, 2))
    }

    @Test
    fun `retained fixture inventories its actual geometry and animation features`() {
        val result = inspect(source(), geometry(), animation(), listOf("fixture"))
        assertEquals(result.findings, emptyList<GeckoCandidateFeatureAudit.Finding>())
        assertTrue(result.features.containsAll(listOf("geometry.hierarchy", "geometry.box_uv", "animation.loop", "animation.once", "animation.rotation", "animation.position", "animation.scale")))
    }

    @Test
    fun `same count but moved or resized exported cube is reported`() {
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        val cube = geometry["minecraft:geometry"][0]["bones"][0]["cubes"][0] as ObjectNode
        val originalOrigin = cube["origin"].deepCopy<com.fasterxml.jackson.databind.JsonNode>()
        cube.putArray("origin").add(17).add(0).add(1)
        val moved = inspect(source(), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture"))
        assertTrue(moved.findings.any { it.path == "source.elements" && it.reason.contains("bounds, rotation or pivot differ") })
        cube.set<com.fasterxml.jackson.databind.JsonNode>("origin", originalOrigin)
        cube.putArray("size").add(5).add(8).add(4)
        val resized = inspect(source(), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture"))
        assertTrue(resized.findings.any { it.path == "source.elements" && it.reason.contains("bounds, rotation or pivot differ") })
    }

    @Test
    fun `overlapping cube tolerances are paired one to one`() {
        val source = Jackson.MAPPER.readTree(source()) as ObjectNode
        val elements = source["elements"] as com.fasterxml.jackson.databind.node.ArrayNode
        val secondUuid = elements[1]["uuid"].asText()
        val second = elements[0].deepCopy<ObjectNode>()
        second.put("uuid", secondUuid)
        second.putArray("from").add(-2.000009).add(0).add(-2)
        second.putArray("to").add(1.999991).add(8).add(2)
        elements.set(1, second)
        val rootChildren = source["outliner"][0]["children"] as com.fasterxml.jackson.databind.node.ArrayNode
        (rootChildren[0]["children"] as com.fasterxml.jackson.databind.node.ArrayNode).removeAll()
        rootChildren.add(secondUuid)
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        val bones = geometry["minecraft:geometry"][0]["bones"]
        val firstCube = bones[0]["cubes"][0] as ObjectNode
        firstCube.putArray("origin").add(-1.999995).add(0).add(-2)
        val other = firstCube.deepCopy()
        other.putArray("origin").add(-2.000005).add(0).add(-2)
        (bones[0]["cubes"] as com.fasterxml.jackson.databind.node.ArrayNode).add(other)
        (bones[1]["cubes"] as com.fasterxml.jackson.databind.node.ArrayNode).removeAll()
        fun findings() = inspect(Jackson.MAPPER.writeValueAsBytes(source), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture")).findings
        assertTrue(findings().none { it.path == "source.elements" }, findings().toString())
        other.putArray("origin").add(-3).add(0).add(-2)
        assertTrue(findings().any { it.path == "source.elements" && it.reason.contains("differ") })
    }

    @Test
    fun `cubes assigned to a different bone are reported`() {
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        val bones = geometry["minecraft:geometry"][0]["bones"]
        val root = bones[0]["cubes"] as com.fasterxml.jackson.databind.node.ArrayNode
        val arm = bones[1]["cubes"] as com.fasterxml.jackson.databind.node.ArrayNode
        val rootCube = root[0].deepCopy<com.fasterxml.jackson.databind.JsonNode>()
        val armCube = arm[0].deepCopy<com.fasterxml.jackson.databind.JsonNode>()
        root.set(0, armCube); arm.set(0, rootCube)
        val result = inspect(source(), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture"))
        assertTrue(result.findings.any { it.path == "source.elements" && it.reason.contains("different bone") })
    }

    @Test
    fun `ambiguous source hierarchy is reported instead of assumed`() {
        val source = Jackson.MAPPER.readTree(source()) as ObjectNode
        (source["groups"][1] as ObjectNode).put("name", source["groups"][0]["name"].asText())
        val result = inspect(Jackson.MAPPER.writeValueAsBytes(source), geometry(), animation(), listOf("fixture"))
        assertTrue(result.findings.any { it.path == "source.outliner" && it.reason.contains("ownership could not be compared") })
    }

    @Test
    fun `changed bone parentage is reported even when cube ownership matches`() {
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        (geometry["minecraft:geometry"][0]["bones"][1] as ObjectNode).remove("parent")
        val result = inspect(source(), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture"))
        assertTrue(result.findings.any { it.path == "source.outliner" && it.reason.contains("parentage differs") })
        assertTrue(result.findings.none { it.path == "source.elements" }, result.findings.toString())
    }

    @Test
    fun `bone hierarchy is checked when cube comparison cannot run`() {
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        val bones = geometry["minecraft:geometry"][0]["bones"]
        val root = bones[0] as ObjectNode
        val arm = bones[1] as ObjectNode
        arm.remove("parent")
        val cubes = root["cubes"] as com.fasterxml.jackson.databind.node.ArrayNode
        val cube = cubes[0].deepCopy<ObjectNode>()
        cubes.removeAll()
        fun findings() = inspect(source(), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture")).findings
        assertTrue(findings().any { it.path == "source.elements" && it.reason.contains("count differs") })
        assertTrue(findings().any { it.path == "source.outliner" && it.reason.contains("parentage differs") })
        cube.put("size", "invalid")
        cubes.add(cube)
        assertTrue(findings().any { it.path == "source.elements" && it.reason.contains("could not be compared") })
        assertTrue(findings().any { it.path == "source.outliner" && it.reason.contains("parentage differs") })
    }

    @Test
    fun `empty bones retain hierarchy and transforms`() {
        val source = Jackson.MAPPER.readTree(source()) as ObjectNode
        val group = (source["groups"] as com.fasterxml.jackson.databind.node.ArrayNode).addObject()
        group.put("uuid", "empty-bone-id"); group.put("name", "empty-bone")
        group.putArray("origin").add(1).add(2).add(3)
        val children = source["outliner"][0]["children"] as com.fasterxml.jackson.databind.node.ArrayNode
        children.addObject().apply { put("uuid", "empty-bone-id"); putArray("children") }
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        val bones = geometry["minecraft:geometry"][0]["bones"] as com.fasterxml.jackson.databind.node.ArrayNode
        val empty = bones.addObject().apply {
            put("name", "empty-bone"); put("parent", "root"); putArray("pivot").add(-1).add(2).add(3)
        }
        fun findings() = inspect(Jackson.MAPPER.writeValueAsBytes(source), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture")).findings
        assertTrue(findings().none { it.path == "source.outliner" }, findings().toString())
        empty.remove("parent")
        assertTrue(findings().any { it.path == "source.outliner" && it.reason.contains("parentage differs") })
        empty.put("parent", "root"); empty.putArray("pivot").add(1).add(2).add(3)
        assertTrue(findings().any { it.path == "source.outliner" && it.reason.contains("pivot or rotation differs") })
        bones.remove(bones.size() - 1)
        assertTrue(findings().any { it.path == "source.outliner" && it.reason.contains("parentage differs") })
        bones.addObject().apply { put("name", "empty-bone"); put("parent", "root"); putArray("pivot").add(-1).add(2).add(3) }
        bones.addObject().apply { put("name", "unexpected-bone"); putArray("pivot").add(0).add(0).add(0) }
        assertTrue(findings().any { it.path == "source.outliner" && it.reason.contains("parentage differs") })
    }

    @Test
    fun `bone pivots and rest rotations follow Bedrock conversion`() {
        val source = Jackson.MAPPER.readTree(source()) as ObjectNode
        val group = source["groups"][1] as ObjectNode
        group.putArray("origin").add(2).add(12).add(-3)
        group.putArray("rotation").add(20).add(-30).add(45)
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        val bone = geometry["minecraft:geometry"][0]["bones"][1] as ObjectNode
        bone.putArray("pivot").add(-2).add(12).add(-3)
        bone.putArray("rotation").add(-20).add(30).add(45)
        fun findings() = inspect(Jackson.MAPPER.writeValueAsBytes(source), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture")).findings
        assertTrue(findings().none { it.path == "source.outliner" }, findings().toString())
        bone.putArray("pivot").add(2).add(12).add(-3)
        assertTrue(findings().any { it.path == "source.outliner" && it.reason.contains("pivot or rotation differs") })
        bone.putArray("pivot").add(-2).add(12).add(-3)
        bone.putArray("rotation").add(20).add(30).add(45)
        assertTrue(findings().any { it.path == "source.outliner" && it.reason.contains("pivot or rotation differs") })
        bone.remove("pivot")
        assertTrue(findings().any { it.path == "source.outliner" && it.reason.contains("could not be compared") })
    }

    @Test
    fun `box UV offsets and effective mirror flags are compared`() {
        val source = Jackson.MAPPER.readTree(source()) as ObjectNode
        val element = source["elements"][0] as ObjectNode
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        val root = geometry["minecraft:geometry"][0]["bones"][0] as ObjectNode
        val cube = root["cubes"][0] as ObjectNode
        fun findings() = inspect(Jackson.MAPPER.writeValueAsBytes(source), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture")).findings
        cube.putArray("uv").add(3).add(4)
        assertTrue(findings().any { it.reason.contains("box-UV offsets or mirror flags differ") })
        element.putArray("uv_offset").add(3).add(4)
        assertTrue(findings().none { it.reason.contains("box-UV offsets or mirror flags differ") })
        root.put("mirror", true); cube.put("mirror", false)
        assertTrue(findings().none { it.reason.contains("box-UV offsets or mirror flags differ") })
        assertTrue(findings().none { it.reason.contains("does not inherit the bone mirror") })
        cube.remove("mirror")
        assertTrue(findings().none { it.reason.contains("box-UV offsets or mirror flags differ") })
        assertTrue(findings().any { it.reason.contains("does not inherit the bone mirror") })
        element.put("mirror_uv", true)
        assertTrue(findings().any { it.reason.contains("box-UV offsets or mirror flags differ") })
        cube.put("mirror", true)
        assertTrue(findings().none { it.reason.contains("box-UV offsets or mirror flags differ") })
        element.put("box_uv", false)
        assertTrue(findings().any { it.reason.contains("UV mappings could not be compared") })
    }

    @Test
    fun `cube inflation compares source against exported override and inherited value`() {
        val source = Jackson.MAPPER.readTree(source()) as ObjectNode
        val element = source["elements"][0] as ObjectNode
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        val root = geometry["minecraft:geometry"][0]["bones"][0] as ObjectNode
        val cube = root["cubes"][0] as ObjectNode
        fun findings() = inspect(Jackson.MAPPER.writeValueAsBytes(source), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture")).findings
        element.put("inflate", 0.25)
        assertTrue(findings().any { it.path == "source.elements" && it.reason.contains("inflation differs") })
        cube.put("inflate", 0.25)
        assertTrue(findings().none { it.path == "source.elements" }, findings().toString())
        root.put("inflate", 0.5); cube.put("inflate", 0.25)
        assertTrue(findings().none { it.path == "source.elements" }, findings().toString())
        cube.remove("inflate")
        assertTrue(findings().any { it.path == "source.elements" && it.reason.contains("inflation differs") })
        root.put("inflate", 0.25)
        assertTrue(findings().none { it.path == "source.elements" }, findings().toString())
        assertTrue(findings().none { it.path == "geometry.models[0].bones[0].inflate" }, findings().toString())
    }

    @Test
    fun `per-face UV rectangles preserve side and top conversion`() {
        val source = Jackson.MAPPER.readTree(source()) as ObjectNode
        val element = source["elements"][0] as ObjectNode
        element.put("box_uv", false)
        val faces = element["faces"] as ObjectNode
        for (name in listOf("north", "south", "east", "west", "up", "down")) (faces[name] as ObjectNode).putNull("texture")
        val north = faces["north"] as ObjectNode
        north.put("texture", 0); north.putArray("uv").add(2).add(3).add(7).add(9); north.put("rotation", 90)
        val up = faces["up"] as ObjectNode
        up.put("texture", 0); up.putArray("uv").add(1).add(2).add(5).add(8)
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        val cube = geometry["minecraft:geometry"][0]["bones"][0]["cubes"][0] as ObjectNode
        val uv = cube.putObject("uv")
        val exportedNorth = uv.putObject("north")
        exportedNorth.putArray("uv").add(2).add(3); exportedNorth.putArray("uv_size").add(5).add(6); exportedNorth.put("uv_rotation", 90)
        val exportedUp = uv.putObject("up")
        exportedUp.putArray("uv").add(5).add(8); exportedUp.putArray("uv_size").add(-4).add(-6)
        fun findings() = inspect(Jackson.MAPPER.writeValueAsBytes(source), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture")).findings
        assertTrue(findings().none { it.path == "source.elements" }, findings().toString())
        exportedUp.putArray("uv_size").add(4).add(6)
        assertTrue(findings().any { it.path == "source.elements" && it.reason.contains("UV mappings") && it.reason.contains("differ") })
        exportedUp.putArray("uv_size").add(-4).add(-6)
        uv.remove("north")
        assertTrue(findings().any { it.path == "source.elements" && it.reason.contains("UV mappings") && it.reason.contains("differ") })
        north.put("material_name", "custom")
        assertTrue(findings().any { it.path == "source.elements" && it.reason.contains("could not be compared") })
    }

    @Test
    fun `cube rotation and pivot use Bedrock coordinate conversion`() {
        val source = Jackson.MAPPER.readTree(source()) as ObjectNode
        val element = source["elements"][0] as ObjectNode
        element.putArray("rotation").add(20).add(-30).add(45)
        element.putArray("origin").add(2).add(3).add(-4)
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        val cube = geometry["minecraft:geometry"][0]["bones"][0]["cubes"][0] as ObjectNode
        cube.putArray("rotation").add(-20).add(30).add(45)
        cube.putArray("pivot").add(-2).add(3).add(-4)
        fun findings() = inspect(Jackson.MAPPER.writeValueAsBytes(source), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture")).findings
        assertTrue(findings().none { it.path == "source.elements" }, findings().toString())
        cube.putArray("rotation").add(20).add(30).add(45)
        assertTrue(findings().any { it.path == "source.elements" && it.reason.contains("rotation or pivot differ") })
        cube.putArray("rotation").add(-20).add(30).add(45)
        cube.putArray("pivot").add(2).add(3).add(-4)
        assertTrue(findings().any { it.path == "source.elements" && it.reason.contains("rotation or pivot differ") })
        cube.remove("pivot")
        assertTrue(findings().any { it.path == "source.elements" && it.reason.contains("could not be compared") })
    }

    @Test
    fun `unsupported source materials and unverified geometry and keyframes are reported`() {
        val source = Jackson.MAPPER.readTree(source()) as ObjectNode
        (source["textures"][0] as ObjectNode).put("render_mode", "additive").put("pbr_channel", "normal")
        (source["elements"][0] as ObjectNode).put("type", "mesh")
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        (geometry["minecraft:geometry"][0]["bones"][0] as ObjectNode).putObject("locators").putArray("tip").add(0).add(1).add(2)
        val animation = Jackson.MAPPER.readTree(animation()) as ObjectNode
        val rotation = animation["animations"]["animation.fixture.wave"]["bones"]["root"]["rotation"] as ObjectNode
        val previous = rotation["1.0"]
        val frame = Jackson.MAPPER.createObjectNode().put("lerp_mode", "catmullrom")
        frame.set<com.fasterxml.jackson.databind.JsonNode>("pre", previous)
        frame.set<com.fasterxml.jackson.databind.JsonNode>("post", previous)
        rotation.set<com.fasterxml.jackson.databind.JsonNode>("1.0", frame)
        val result = inspect(Jackson.MAPPER.writeValueAsBytes(source), Jackson.MAPPER.writeValueAsBytes(geometry), Jackson.MAPPER.writeValueAsBytes(animation), emptyList())
        val paths = result.findings.map { it.path }
        assertTrue(paths.any { it.endsWith(".locators") }, paths.toString())
        assertTrue(paths.any { it.endsWith(".pre") }, paths.toString())
        assertTrue(paths.any { it.endsWith(".lerp_mode") }, paths.toString())
        assertTrue(paths.contains("source.elements[0].type"), paths.toString())
        assertTrue(paths.contains("source.elements"), paths.toString())
        assertTrue(paths.contains("source.textures"), paths.toString())
        assertTrue(paths.contains("source.textures[0].render_mode"), paths.toString())
        assertTrue(paths.contains("source.textures[0].pbr_channel"), paths.toString())
    }

    @Test
    fun `texture dimensions must be present and representable`() {
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        val description = geometry["minecraft:geometry"][0]["description"] as ObjectNode
        fun findings() = inspect(source(), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture")).findings
        description.put("texture_width", 16.0).put("texture_height", 16.0)
        assertTrue(findings().none { it.path.endsWith("texture_width") || it.path.endsWith("texture_height") })
        description.remove("texture_width")
        assertTrue(findings().any { it.path.endsWith("texture_width") })
        description.put("texture_width", 16.5)
        assertTrue(findings().any { it.path.endsWith("texture_width") })
    }

    @Test
    fun `hidden bone visibility is inventoried and malformed flags are reported`() {
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        val root = geometry["minecraft:geometry"][0]["bones"][0] as ObjectNode
        root.put("neverRender", true)
        val hidden = inspect(source(), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture"))
        assertTrue("geometry.hidden_bones" in hidden.features)
        assertTrue(hidden.findings.none { it.path.endsWith("neverRender") })
        root.put("neverRender", "yes")
        val malformed = inspect(source(), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture"))
        assertTrue(malformed.findings.any { it.path.endsWith("neverRender") })
    }

    @Test
    fun `flat and omitted cube dimensions are surfaced for review`() {
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        val cube = geometry["minecraft:geometry"][0]["bones"][0]["cubes"][0] as ObjectNode
        cube.putArray("size").add(4).add(8).add(0)
        val flat = inspect(source(), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture"))
        assertTrue("geometry.flat_cubes" in flat.features)
        assertTrue(flat.findings.any { it.path.endsWith("cubes[0].size") })
        cube.remove("size")
        val omitted = inspect(source(), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture"))
        assertTrue("geometry.degenerate_cubes" in omitted.features)
        assertTrue(omitted.findings.any { it.path.endsWith("cubes[0].size") })
    }

    @Test
    fun `out of order keyframes are flagged`() {
        val animation = Jackson.MAPPER.readTree(animation()) as ObjectNode
        val rotation = animation["animations"]["animation.fixture.wave"]["bones"]["root"]["rotation"] as ObjectNode
        val first = rotation.remove("0.0")
        rotation.set<com.fasterxml.jackson.databind.JsonNode>("0.0", first)
        val result = inspect(source(), geometry(), Jackson.MAPPER.writeValueAsBytes(animation), listOf("fixture"))
        assertTrue(result.findings.any { it.path.endsWith(".rotation") && it.reason.contains("source order") })
    }

    @Test
    fun `compound leading decimals are surfaced for author review`() {
        val animation = Jackson.MAPPER.readTree(animation()) as ObjectNode
        val rotation = animation["animations"]["animation.fixture.wave"]["bones"]["root"]["rotation"] as ObjectNode
        fun audit() = inspect(source(), geometry(), Jackson.MAPPER.writeValueAsBytes(animation), listOf("fixture"))
        rotation.putArray("1.0").add("Math.cos(query.anim_time) * -.3").add(0).add(0)
        assertTrue("animation.leading_decimal_expression" in audit().features)
        assertTrue(audit().findings.any { it.path.contains("rotation.1.0") && it.reason.contains("leading zero") })
        rotation.putArray("1.0").add("-.3").add(0).add(0)
        assertTrue("animation.leading_decimal_expression" !in audit().features)
        rotation.putArray("1.0").add("Math.cos(query.anim_time) * -0.3").add(0).add(0)
        assertTrue("animation.leading_decimal_expression" !in audit().features)
    }

    @Test
    fun `query references retain their path and require runtime input review`() {
        val animation = Jackson.MAPPER.readTree(animation()) as ObjectNode
        val rotation = animation["animations"]["animation.fixture.wave"]["bones"]["root"]["rotation"] as ObjectNode
        rotation.putArray("1.0").add("query.life_time + q.missing + q.missing").add("query.anim_time").add(0)
        val result = inspect(source(), geometry(), Jackson.MAPPER.writeValueAsBytes(animation), listOf("fixture"))
        assertTrue("animation.query" in result.features)
        val queries = result.findings.filter { it.path.endsWith("rotation.1.0") && it.reason.startsWith("Query '") }
        assertEquals(3, queries.size)
        for (name in listOf("query.life_time", "q.missing", "query.anim_time")) {
            assertTrue(queries.any { it.reason.contains("'$name'") && it.reason.contains("route-specific") }, name)
        }
    }

    @Test
    fun `omitted animation length is surfaced`() {
        val animation = Jackson.MAPPER.readTree(animation()) as ObjectNode
        (animation["animations"]["animation.fixture.wave"] as ObjectNode).remove("animation_length")
        val result = inspect(source(), geometry(), Jackson.MAPPER.writeValueAsBytes(animation), listOf("fixture"))
        assertTrue("animation.omitted_length" in result.features)
        assertTrue(result.findings.any { it.path.endsWith(".animation_length") })
    }

    @Test
    fun `numeric source keyframes are compared after axis conversion and snapping`() {
        val source = Jackson.MAPPER.readTree(source()) as ObjectNode
        val animation = Jackson.MAPPER.readTree(animation()) as ObjectNode
        val exported = animation["animations"]["animation.fixture.wave"]["bones"]["root"]["rotation"] as ObjectNode
        val rootAnimator = source["animations"][0]["animators"].properties().first { it.value["name"].asText() == "root" }.value
        val frame = rootAnimator["keyframes"][1] as ObjectNode
        fun findings() = inspect(Jackson.MAPPER.writeValueAsBytes(source), geometry(), Jackson.MAPPER.writeValueAsBytes(animation), listOf("fixture")).findings
        assertTrue(findings().none { it.path.endsWith(".animators") }, findings().toString())
        frame.put("time", 1.01) // 24 fps snaps to 1.0 in the Bedrock exporter.
        assertTrue(findings().none { it.path.endsWith(".animators") }, findings().toString())
        exported.putArray("1.0").add(0).add(90).add(0)
        assertTrue(findings().any { it.path.endsWith(".animators") && it.reason.contains("differ") })
        exported.putArray("1.0").add(0).add(-90).add(0)
        exported.remove("2.0")
        assertTrue(findings().any { it.path.endsWith(".animators") && it.reason.contains("differ") })
        frame.put("interpolation", "bezier")
        assertTrue(findings().any { it.path.endsWith(".animators") && it.reason.contains("does not cover") })
    }

    @Test
    fun `single uniform scale and unsupported source expressions are distinguished`() {
        val source = Jackson.MAPPER.readTree(source()) as ObjectNode
        val animation = Jackson.MAPPER.readTree(animation()) as ObjectNode
        val arm = source["animations"][0]["animators"].properties().first { it.value["name"].asText() == "arm" }.value
        val frames = arm["keyframes"] as com.fasterxml.jackson.databind.node.ArrayNode
        for (index in (frames.size() - 1) downTo 0) if (frames[index]["channel"].asText() == "scale" && frames[index]["time"].asDouble() != 0.0) frames.remove(index)
        (animation["animations"]["animation.fixture.wave"]["bones"]["arm"] as ObjectNode).put("scale", 1)
        fun findings() = inspect(Jackson.MAPPER.writeValueAsBytes(source), geometry(), Jackson.MAPPER.writeValueAsBytes(animation), listOf("fixture")).findings
        assertTrue(findings().none { it.path.endsWith(".animators") }, findings().toString())
        val scaleFrame = frames.first { it["channel"].asText() == "scale" }
        (scaleFrame["data_points"][0] as ObjectNode).put("x", "query.anim_time")
        assertTrue(findings().any { it.path.endsWith(".animators") && it.reason.contains("does not cover") })
    }

    @Test
    fun `source animation duration and loop mode match exported playback`() {
        val source = Jackson.MAPPER.readTree(source()) as ObjectNode
        val clip = source["animations"][0] as ObjectNode
        val animation = Jackson.MAPPER.readTree(animation()) as ObjectNode
        val exported = animation["animations"]["animation.fixture.wave"] as ObjectNode
        fun playbackFindings() = inspect(Jackson.MAPPER.writeValueAsBytes(source), geometry(), Jackson.MAPPER.writeValueAsBytes(animation), listOf("fixture")).findings.filter { it.path == "source.animations[0]" }
        assertTrue(playbackFindings().isEmpty())
        clip.put("length", 2.00004) // Blockbench rounds explicit duration to four decimals.
        assertTrue(playbackFindings().isEmpty())
        exported.put("animation_length", 2.5)
        assertTrue(playbackFindings().any { it.reason.contains("duration or loop behavior differs") })
        exported.put("animation_length", 2)
        clip.put("loop", "hold"); exported.put("loop", "hold_on_last_frame")
        assertTrue(playbackFindings().isEmpty())
        exported.put("loop", true)
        assertTrue(playbackFindings().any { it.reason.contains("duration or loop behavior differs") })
        clip.put("loop", "once"); clip.put("length", 0)
        exported.remove("animation_length"); exported.remove("loop")
        assertTrue(playbackFindings().isEmpty(), playbackFindings().toString()) // Nonzero keys prevent the empty-clip loop default.
        for ((_, animator) in clip["animators"].properties()) (animator as ObjectNode).remove("keyframes")
        exported.putObject("bones"); exported.put("loop", true)
        assertTrue(playbackFindings().isEmpty(), playbackFindings().toString())
        exported.remove("loop")
        assertTrue(playbackFindings().any { it.reason.contains("duration or loop behavior differs") })
    }

    @Test
    fun `nonpositive scale and nested pre post values are surfaced`() {
        val animation = Jackson.MAPPER.readTree(animation()) as ObjectNode
        val scale = animation["animations"]["animation.fixture.wave"]["bones"]["arm"]["scale"] as ObjectNode
        scale.putArray("0.0").add(0).add(1).add(1)
        scale.putArray("1.0").add(-1).add(1).add(1)
        val boundary = Jackson.MAPPER.createObjectNode()
        boundary.putObject("pre").putArray("vector").add(1).add(0).add(1)
        boundary.putObject("post").putArray("vector").add("query.anim_time").add(1).add(1)
        scale.set<com.fasterxml.jackson.databind.JsonNode>("2.0", boundary)
        val result = inspect(source(), geometry(), Jackson.MAPPER.writeValueAsBytes(animation), listOf("fixture"))
        assertTrue("animation.nonpositive_scale" in result.features)
        val paths = result.findings.map { it.path }
        assertTrue(paths.any { it.endsWith(".scale.0.0") }, paths.toString())
        assertTrue(paths.any { it.endsWith(".scale.1.0") }, paths.toString())
        assertTrue(paths.any { it.endsWith(".scale.2.0.pre") }, paths.toString())
        assertTrue(result.findings.any { it.path.endsWith(".scale.2.0.post") && it.reason.contains("Expression") }, paths.toString())
    }

    @Test
    fun `source format and clip export mismatches are reported`() {
        val source = Jackson.MAPPER.readTree(source()) as ObjectNode
        (source["meta"] as ObjectNode).put("model_format", "free")
        (source["animations"][0] as ObjectNode).put("name", "lost_clip")
        val result = inspect(Jackson.MAPPER.writeValueAsBytes(source), geometry(), animation(), listOf("fixture"))
        assertTrue(result.findings.any { it.path == "source.meta.model_format" })
        assertTrue(result.findings.any { it.path == "source.animations" })
    }

    @Test
    fun `higher resolution texture is not mistaken for an animated sprite sheet`() {
        val source = Jackson.MAPPER.readTree(source()) as ObjectNode
        val texture = source["textures"][0] as ObjectNode
        texture.put("width", 32).put("height", 32)
        val still = inspect(Jackson.MAPPER.writeValueAsBytes(source), geometry(), animation(), listOf("fixture"))
        assertTrue(still.findings.none { it.path == "source.textures[0]" })
        texture.put("width", 16).put("height", 32)
        val animated = inspect(Jackson.MAPPER.writeValueAsBytes(source), geometry(), animation(), listOf("fixture"))
        assertTrue(animated.findings.any { it.path == "source.textures[0]" })
    }

    @Test
    fun `oversized feature names fail before expanding findings`() {
        val geometry = Jackson.MAPPER.readTree(geometry()) as ObjectNode
        (geometry["minecraft:geometry"][0]["bones"][0] as ObjectNode).put("x".repeat(257), 1)
        expectThrows(IllegalArgumentException::class.java) {
            inspect(source(), Jackson.MAPPER.writeValueAsBytes(geometry), animation(), listOf("fixture"))
        }
    }

    private fun inspect(source: ByteArray, geometry: ByteArray, animation: ByteArray, names: List<String>) =
        GeckoCandidateFeatureAudit.inspect(source, geometry, animation, names)

    private fun source() = resource("source.bbmodel")
    private fun geometry() = resource("assets/acceptance/geo/fixture.geo.json")
    private fun animation() = resource("assets/acceptance/animations/fixture.animation.json")
    private fun resource(name: String) = requireNotNull(javaClass.classLoader.getResourceAsStream("content_fidelity/blockbench-gecko/$name")).use { it.readBytes() }
}
