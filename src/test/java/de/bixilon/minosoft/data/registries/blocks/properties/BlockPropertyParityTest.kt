/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.registries.blocks.properties

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile

/**
 * Validates Minosoft's block-property tables against Mojang's authored vanilla
 * blockstate definitions. Catches enum/property drift (e.g. PistonTypes missing
 * `default` while vanilla 1.20.4 wire states carry `type=default`) before a
 * live server join ever parses a full state palette.
 *
 * Source of truth: the vanilla client jar's `assets/minecraft/blockstates/<name>.json`
 * (blocks are defined by Mojang; Minosoft's tables must accept every authored
 * property value). Runs offline when a client jar is provided via
 * `-Dminosoft.test.clientJar=...` or found in the standard locations; skips
 * explicitly otherwise so assetless CI stays green while still asserting the
 * invariant whenever the fixture exists.
 */
class BlockPropertyParityTest {

    private fun findClientJar(): Path? {
        System.getProperty("minosoft.test.clientJar")?.let { p ->
            val path = Path.of(p)
            if (Files.isRegularFile(path)) return path
        }
        val candidates = listOfNotNull(
            System.getenv("MINOSOFT_CLIENT_JAR"),
            // standard gradle/loom caches on dev machines
            System.getProperty("user.home")?.let { "$it/.gradle/caches/fabric-loom/1.20.4/minecraft-client.jar" },
            System.getProperty("user.home")?.let { "$it/.gradle/caches/fabric-loom/minecraftMaven/net/minecraft/minecraft-merged/1.20.4/minecraft-merged-1.20.4.jar" },
        )
        return candidates.map { Path.of(it) }.firstOrNull { Files.isRegularFile(it) }
    }

    /** Variant keys look like `facing=north,half=top` or multipart `when` clauses. */
    private fun collectConditions(json: com.fasterxml.jackson.databind.JsonNode): List<Map<String, String>> {
        val out = ArrayList<Map<String, String>>()
        fun parseKey(key: String) {
            if (key.isEmpty()) return
            val map = LinkedHashMap<String, String>()
            for (part in key.split(',')) {
                val eq = part.indexOf('=')
                if (eq > 0) map[part.substring(0, eq).trim()] = part.substring(eq + 1).trim()
            }
            if (map.isNotEmpty()) out += map
        }
        fun walkWhen(node: com.fasterxml.jackson.databind.JsonNode) {
            for (field in node.properties()) {
                val v = field.value
                when {
                    field.key == "OR" && v.isArray -> v.forEach { walkWhen(it) }
                    field.key == "AND" && v.isArray -> v.forEach { walkWhen(it) }
                    v.isTextual -> for (alt in v.textValue().split('|')) parseKey("${field.key}=$alt")
                    v.isArray -> for (alt in v) if (alt.isTextual) parseKey("${field.key}=${alt.textValue()}")
                }
            }
        }
        json.path("variants").properties().forEach { parseKey(it.key) }
        json.path("multipart").forEach { part -> part.path("when")?.let { if (it.isObject) walkWhen(it) } }
        return out
    }

    @Test
    fun `Minosoft block properties accept every authored vanilla 1_20_4 state`() {
        val jar = findClientJar()
        assumeTrue(jar != null, "vanilla 1.20.4 client jar not present; pass -Dminosoft.test.clientJar=<path>")

        val failures = ArrayList<String>()
        val unknownGroups = ArrayList<String>()
        val seenBlocks = HashSet<ResourceLocation>()
        var checkedConditions = 0
        var checkedBlocks = 0

        ZipFile(jar!!.toFile()).use { zip ->
            val entries = zip.entries().toList().filter {
                it.name.startsWith("assets/minecraft/blockstates/") && it.name.endsWith(".json")
            }
            assertTrue(entries.size > 800, "expected the vanilla blockstate corpus (>800 files), found ${entries.size}")
            for (entry in entries) {
                val blockName = entry.name.removePrefix("assets/minecraft/blockstates/").removeSuffix(".json")
                val id = ResourceLocation.of("minecraft:$blockName")
                seenBlocks += id
                checkedBlocks++
                val json = com.fasterxml.jackson.databind.json.JsonMapper.builder().build()
                    .readTree(zip.getInputStream(entry).readAllBytes())
                for (condition in collectConditions(json)) {
                    checkedConditions++
                    for ((group, value) in condition) {
                        try {
                            BlockProperties.parseFallbackProperty(group, value)
                        } catch (t: Throwable) {
                            val msg = t.message ?: t.javaClass.simpleName
                            if (msg.startsWith("Can not find group:")) {
                                unknownGroups += "$id.$group=$value"
                            } else {
                                failures += "$id.$group=$value -> $msg"
                            }
                        }
                    }
                }
            }
        }

        assertTrue(checkedBlocks > 700, "expected >700 mapped vanilla blocks, saw $checkedBlocks")
        assertTrue(checkedConditions > 3000, "expected >3000 authored conditions, saw $checkedConditions")
        // Property groups Mojang authored that Minosoft has no table for at all
        // would silently fail per-block lookup; report them distinctly.
        assertEquals(
            emptyList<String>(), unknownGroups,
            "Minosoft is missing property tables for ${unknownGroups.size} authored vanilla group(s):\n" +
                unknownGroups.take(25).joinToString("\n"),
        )
        assertEquals(
            emptyList<String>(), failures,
            "Minosoft property tables rejected ${failures.size} authored vanilla value(s):\n" +
                failures.joinToString("\n"),
        )
    }

    @Test
    fun `PistonTypes accepts both vanilla wire name and pixlyzer alias`() {
        assertEquals(PistonTypes.DEFAULT, BlockProperties.PISTON_TYPE.parse("default"))
        assertEquals(PistonTypes.DEFAULT, BlockProperties.PISTON_TYPE.parse("normal"))
        assertEquals(PistonTypes.STICKY, BlockProperties.PISTON_TYPE.parse("sticky"))
    }
}
