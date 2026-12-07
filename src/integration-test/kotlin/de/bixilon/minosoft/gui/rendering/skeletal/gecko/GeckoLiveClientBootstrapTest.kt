/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import java.nio.file.Files
import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

class GeckoLiveClientBootstrapTest {
    @Test
    fun `fixture command arguments require exact ids and constant serializers`() {
        val path = Files.createTempFile("gecko-fixture-arguments", ".json")
        val rows = """[{"id":"minecraft:test_argument","rawId":50,"class":"net.minecraft.command.argument.serialize.ConstantArgumentSerializer"},{"id":"minecraft:test_class","rawId":51,"class":"net.minecraft.command.argument.serialize.ConstantArgumentSerializer"}]"""
        try {
            Files.writeString(path, rows)
            assertEquals(GeckoLiveClientBootstrap.commandArguments(path).size, 2)
            Files.writeString(path, rows.replace("ConstantArgumentSerializer", "OtherSerializer"))
            assertThrows(IllegalArgumentException::class.java) { GeckoLiveClientBootstrap.commandArguments(path) }
            Files.writeString(path, rows.replace("\"rawId\":51", "\"rawId\":50"))
            assertThrows(IllegalArgumentException::class.java) { GeckoLiveClientBootstrap.commandArguments(path) }
        } finally { Files.deleteIfExists(path) }
    }

    @Test
    fun `fixture definitions reject missing duplicate and unknown entity types`() {
        val path = Files.createTempFile("gecko-fixture-types", ".json")
        val names = listOf("bat", "bike", "cool_kid", "fake_glass", "gremlin", "mutant_zombie", "parasite", "race_car")
        val fixture = """{"id":"gecko_reference:fixture","width":1,"height":2,"kind":"ENTITY"}"""
        val examples = names.map { """{"id":"geckolib:$it","width":0.5,"height":1,"kind":"LIVING"}""" }
        fun write(rows: List<String>) { Files.writeString(path, rows.joinToString(",", "[", "]")) }
        try {
            write(listOf(fixture) + examples)
            assertEquals(GeckoLiveClientBootstrap.definitions(path).size, 9)
            write(listOf(fixture) + examples.dropLast(1))
            assertThrows(IllegalArgumentException::class.java) { GeckoLiveClientBootstrap.definitions(path) }
            write(listOf(fixture, fixture) + examples)
            assertThrows(IllegalArgumentException::class.java) { GeckoLiveClientBootstrap.definitions(path) }
            write(listOf(fixture) + examples.dropLast(1) + """{"id":"geckolib:unknown","width":1,"height":1,"kind":"ENTITY"}""")
            assertThrows(IllegalArgumentException::class.java) { GeckoLiveClientBootstrap.definitions(path) }
        } finally {
            Files.deleteIfExists(path)
        }
    }
}
