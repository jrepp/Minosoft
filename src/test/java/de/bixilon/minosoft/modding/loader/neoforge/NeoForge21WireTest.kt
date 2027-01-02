/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NeoForge21WireTest {
    private fun bytes(write: OutByteBuffer.() -> Unit) = OutByteBuffer().apply(write).toArray()
    private val security = NeoForgeNetworkComponent(ResourceLocation.of("mekanism:batch_security"), "10.7.20", NeoForgePacketFlow.CLIENTBOUND, false)
    private val completed = NeoForgeNetworkComponent(ResourceLocation.of("neoforge:frozen_registry_sync_completed"), "1", null, true)

    /** Written by hand from ModdedNetworkQueryPayload of 21.1.200, not with the encoder. */
    @Test
    fun `query is a map from protocol phase to channels`() {
        val expected = bytes {
            writeVarInt(2)
            writeVarInt(4); writeVarInt(1) // configuration
            writeString("mekanism:batch_security"); writeString("10.7.20"); writeBoolean(true); writeVarInt(1); writeBoolean(false)
            writeVarInt(1); writeVarInt(1) // play
            writeString("neoforge:frozen_registry_sync_completed"); writeString("1"); writeBoolean(false); writeBoolean(true)
        }
        val offer = NeoForgeNetworkOffer(listOf(security), listOf(completed))
        assertEquals(expected.toList(), NeoForge21Wire.encodeQuery(offer).toList())
        assertEquals(offer, NeoForge21Wire.decodeQuery(expected))
        assertEquals(NeoForgeNetworkOffer(emptyList(), emptyList()), NeoForge21Wire.decodeQuery(byteArrayOf(0)), "the query of a server is empty")
    }

    @Test
    fun `setup repeats the name of every channel`() {
        val setup = NeoForge21Wire.decodeSetup(bytes { writeVarInt(1); writeVarInt(4); writeVarInt(1); writeString("a:b"); writeString("a:b"); writeString("1") })
        assertEquals(mapOf<ResourceLocation, String?>(ResourceLocation.of("a:b") to "1"), setup.configuration)
        assertEquals(emptyMap(), setup.play)
    }

    @Test
    fun `invalid channel lists are refused`() {
        val cases = mapOf<String, () -> Any>(
            "other phase" to { NeoForge21Wire.decodeQuery(bytes { writeVarInt(1); writeVarInt(3); writeVarInt(0) }) },
            "repeated phase" to { NeoForge21Wire.decodeQuery(bytes { writeVarInt(2); repeat(2) { writeVarInt(1); writeVarInt(0) } }) },
            "trailing bytes" to { NeoForge21Wire.decodeQuery(byteArrayOf(0, 0)) },
            "renamed channel" to { NeoForge21Wire.decodeSetup(bytes { writeVarInt(1); writeVarInt(4); writeVarInt(1); writeString("a:b"); writeString("a:c"); writeString("1") }) },
            "no version" to { NeoForge21Wire.encodeQuery(NeoForgeNetworkOffer(listOf(security.copy(version = null)), emptyList())) },
            "duplicate" to { NeoForge21Wire.encodeQuery(NeoForgeNetworkOffer(listOf(security, security), emptyList())) },
        )
        for ((name, run) in cases) assertThrows<IllegalArgumentException>(name) { run() }
    }

    @Test
    fun `configuration files start with their name`() {
        val config = NeoForge21Wire.decodeConfig(bytes { writeString("a-server.toml"); writeVarInt(2); writeBareByteArray(byteArrayOf(5, 6)) })
        assertEquals("a-server.toml", config.fileName)
        assertEquals(listOf<Byte>(5, 6), config.contents.toList())
    }

    @Test
    fun `security settings and names are separate`() {
        val owner = UUID(1, 2)
        val payload = bytes { writeVarInt(1); writeLong(1); writeLong(2); writeVarInt(2); writeBoolean(true); writeVarInt(1); writeLong(1); writeLong(2); writeString("Somebody") }
        assertEquals(mapOf(owner to MekanismSecurity(2, true, "Somebody")), NeoForge21Wire.decodeSecurity(payload))
        assertEquals(emptyMap(), NeoForge21Wire.decodeSecurity(byteArrayOf(0, 0)), "as a new server sends it")
    }

    @Test
    fun `only known mandatory data maps may go unused`() {
        fun maps(id: String, mandatory: Boolean) = bytes { writeVarInt(1); writeString("mekanism:chemical"); writeVarInt(1); writeString(id); writeBoolean(mandatory) }
        val fuel = "mekanism:chemical_attribute_fuel"
        assertEquals(setOf(fuel), NeoForgeConfigurationCodec.dataMaps(maps(fuel, true), NeoForge21Wire.unusedDataMaps).unused)
        assertEquals(emptySet(), NeoForgeConfigurationCodec.dataMaps(maps("other:map", false)).unused)
        assertThrows<IllegalArgumentException> { NeoForgeConfigurationCodec.dataMaps(maps("other:map", true), NeoForge21Wire.unusedDataMaps) }
        assertThrows<IllegalArgumentException> { NeoForgeConfigurationCodec.dataMaps(maps(fuel, true), NeoForge20Wire.unusedDataMaps) }
    }

    @Test
    fun `known data maps are asked for`() {
        val offered = bytes {
            writeVarInt(2)
            writeString("minecraft:item"); writeVarInt(1); writeString("neoforge:furnace_fuels"); writeBoolean(false)
            writeString("mekanism:chemical"); writeVarInt(2); writeString("mekanism:chemical_attribute_fuel"); writeBoolean(true); writeString("mekanism:chemical_solid_tag"); writeBoolean(true)
        }
        val maps = NeoForgeConfigurationCodec.dataMaps(offered, NeoForge21Wire.unusedDataMaps, setOf(Mekanism21Fuels.MAP))
        assertEquals(setOf("mekanism:chemical_solid_tag"), maps.unused)
        assertContentEquals(bytes { writeVarInt(1); writeString("mekanism:chemical"); writeVarInt(1); writeString("mekanism:chemical_attribute_fuel") }, maps.reply())
        assertContentEquals(byteArrayOf(0), NeoForgeConfigurationCodec.dataMaps(offered, NeoForge21Wire.unusedDataMaps).reply())
    }

    @Test
    fun `registry aliases must lead to an entry`() {
        fun registry(vararg aliases: Pair<String, String>) = NeoForgeRegistryPayload("minecraft:item", mapOf("mod:new" to 0, "mod:other" to 1), mapOf(*aliases))
        registry().requireValidAliases()
        registry("mod:old" to "mod:new", "mod:older" to "mod:old").requireValidAliases()
        assertThrows<IllegalArgumentException>("missing entry") { registry("mod:old" to "mod:gone").requireValidAliases() }
        assertThrows<IllegalArgumentException>("hides an entry") { registry("mod:other" to "mod:new").requireValidAliases() }
    }

    @Test
    fun `unknown enum values and feature flags stop the join`() {
        val plain = bytes { writeVarInt(1); writeString("Rarity"); writeString("BIDIRECTIONAL"); writeBoolean(false) }
        val extended = bytes { writeVarInt(1); writeString("Rarity"); writeString("CLIENTBOUND"); writeBoolean(true); writeVarInt(4); writeVarInt(5); writeVarInt(1); writeString("MOD_RARE") }
        assertEquals("neoforge:extensible_enum_ack", NeoForge21Wire.step("neoforge:extensible_enum_data", plain)?.channel)
        assertEquals(mapOf("Rarity" to listOf("MOD_RARE")), NeoForge21Wire.extendedEnums(extended))
        assertThrows<IllegalArgumentException> { NeoForge21Wire.step("neoforge:extensible_enum_data", extended) }
        assertEquals("neoforge:feature_flags_ack", NeoForge21Wire.step("neoforge:feature_flags", byteArrayOf(0))?.channel)
        assertThrows<IllegalArgumentException> { NeoForge21Wire.step("neoforge:feature_flags", bytes { writeVarInt(1); writeString("mod:flag") }) }
        assertNull(NeoForge21Wire.step("neoforge:tier_sorting", byteArrayOf(0)), "tier sorting ended with 20.4")
        assertEquals("neoforge:tier_sorting_registry_sync_complete", NeoForge20Wire.step("neoforge:tier_sorting", byteArrayOf(0))?.channel)
    }

    @Test
    fun `exported channels keep versions and skip packet splitting`() {
        fun list(optional: Boolean, minecraft: String = "1.21.1") = """{"schema":1,"minecraft":"$minecraft","loaderVersion":"21.1.200","play":[],"configuration":[
            {"id":"mekanism:batch_security","version":"10.7.20","flow":"clientbound","optional":false},
            {"id":"neoforge:split","version":"1","optional":$optional}]}""".toByteArray()
        assertEquals(NeoForgeNetworkOffer(listOf(security), emptyList()), NeoForgeChannelReader.decode(list(true), NeoForgeRelease.V21_1))
        assertThrows<IllegalArgumentException>("required, but unsupported") { NeoForgeChannelReader.decode(list(false), NeoForgeRelease.V21_1) }
        assertThrows<IllegalArgumentException>("other server") { NeoForgeChannelReader.decode(list(true, "1.20.4"), NeoForgeRelease.V21_1) }
    }
}
