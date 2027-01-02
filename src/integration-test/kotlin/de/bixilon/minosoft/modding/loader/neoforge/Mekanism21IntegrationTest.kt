/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.data.container.machine.MachineAccessMode
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.api.content.RemoteBlockDefinition
import de.bixilon.minosoft.modding.api.content.RemoteBlockStateDefinition
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.modding.api.content.RemoteRegistryIds
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.recipes.ExternalRecipeDecoders
import de.bixilon.minosoft.recipes.processing.ProcessInput
import de.bixilon.minosoft.recipes.processing.ProcessProduct
import de.bixilon.minosoft.recipes.processing.ProcessingRecipe
import de.bixilon.minosoft.test.IT
import de.bixilon.minosoft.test.ITUtil
import org.testng.Assert.*
import org.testng.annotations.BeforeClass
import org.testng.annotations.Test
import java.util.UUID

/** What 10.7 sends, written by hand from its source. */
@Test(groups = ["modding", "neoforge"])
class Mekanism21IntegrationTest {
    private lateinit var session: PlaySession

    private val catalog = RemoteRegistryCatalog("1.21.1", "neoforge", "21.1.200", mapOf("mekanism" to "10.7.20"), mapOf(
        "minecraft:data_component_type" to mapOf("minecraft:custom_data" to 0, "mekanism:energy" to 60, "mekanism:fluids" to 61, "mekanism:configurator_mode" to 62, "mekanism:other" to 63, "mekanismgenerators:fusion_logic" to 64, "mekanismgenerators:active_cooled" to 65),
        "minecraft:fluid" to mapOf("minecraft:empty" to 0, "minecraft:water" to 2),
        "minecraft:menu" to mapOf("mekanism:metallurgic_infuser" to 0),
        "minecraft:item" to mapOf("mekanism:metallurgic_infuser" to 0),
        "mekanism:chemical" to mapOf("mekanism:empty" to 0, "mekanism:redstone" to 5, "mekanism:hydrogen" to 6),
    ), listOf(RemoteBlockDefinition("mekanism:metallurgic_infuser", 0, listOf(RemoteBlockStateDefinition(0, emptyMap())))), "test")

    @BeforeClass
    fun setup() {
        ITUtil.skipWithoutData("1.21.1")
        IT.VERSION
        session = SessionTestUtil.createSession(worldSize = 1, version = "1.21.1")
        session.registries::remoteRegistryIds.forceSet(RemoteRegistryIds.prepare(catalog))
    }

    private fun write(write: PlayOutByteBuffer.() -> Unit) = PlayOutByteBuffer(session).apply(write).toArray()
    private fun item(name: String) = session.registries.item.getId(session.registries.item[minecraft(name)]!!)

    private fun stack(components: Int, write: PlayOutByteBuffer.() -> Unit) = write {
        writeVarInt(1); writeVarInt(item("stone"))
        writeVarInt(components); writeVarInt(0)
        write()
    }

    private fun read(data: ByteArray): ItemStack = PlayInByteBuffer(data, session).let { buffer -> buffer.readItemStack()!!.also { assertEquals(buffer.offset, buffer.size) } }

    fun `item data has the form of 10_5 and is sent back unchanged`() {
        MekanismItemComponents.register("test:components").use {
            val data = stack(3) {
                writeVarInt(60); writeVarInt(1); writeVarLong(3_000_000L)
                writeVarInt(61); writeVarInt(2); writeVarInt(5000); writeVarInt(2); writeVarInt(0); writeVarInt(0); writeVarInt(0) // water, empty
                writeVarInt(62); writeVarInt(7)
            }
            val stack = read(data)
            assertEquals(stack.components.external.values.map { it.value.toString() }, listOf(
                "Attachment(name=mekanism:energy_containers, value=[{Container=0, stored=3000000}])",
                "Attachment(name=mekanism:fluid_tanks, value=[{Tank=0, stored={FluidName=minecraft:water, Amount=5000}}, {Tank=1}])",
                "Attachment(name=mekanism:configurator_mode, value=7)",
            ))
            assertEquals(write { writeItemStack(stack) }, data)
            assertEquals(read(data), stack)
            assertEquals(read(data).hashCode(), stack.hashCode())
        }
    }

    fun `unknown item data is named`() {
        MekanismItemComponents.register("test:components").use {
            val error = expectThrows(IllegalArgumentException::class.java) { read(stack(1) { writeVarInt(63) }) }
            assertTrue(error.message!!.contains("mekanism:other"), error.message)
        }
    }

    fun `infusing recipe`() {
        Mekanism21RecipeDecoders.register("test:recipes").use {
            val buffer = PlayInByteBuffer(write {
                writeVarInt(1); writeVarInt(1); writeVarInt(item("iron_ingot")); writeVarInt(0); writeVarInt(0); writeVarInt(1) // one of these, count
                writeVarInt(1); writeVarInt(5); writeVarLong(10L)
                writeVarInt(1); writeVarInt(item("gold_ingot")); writeVarInt(0); writeVarInt(0)
                writeBoolean(false)
            }, session)
            val recipe = ExternalRecipeDecoders.registry.decode(ResourceLocation.of("mekanism:metallurgic_infusing"), buffer) as ProcessingRecipe
            assertEquals(buffer.offset, buffer.size)
            val conversion = recipe.conversions.single()
            assertEquals((conversion.inputs[0] as ProcessInput.Items).alternatives.single().item.identifier, minecraft("iron_ingot"))
            assertEquals((conversion.outputs.single().product as ProcessProduct.Item).stack.item.identifier, minecraft("gold_ingot"))
        }
    }

    fun `machine state`() {
        val machine = ResourceLocation.of("mekanism:metallurgic_infuser")
        val update = ResourceLocation.of("mekanism:update_container")
        val owner = UUID(1L, 2L)
        fun PlayOutByteBuffer.property(type: Int, index: Int) { writeVarInt(type); writeShort(index) }
        fun update(count: Int, write: PlayOutByteBuffer.() -> Unit) = ClientPayloadChannels.dispatch(session, update, write { writeShort(5); writeVarInt(count); write() })

        SessionContentBridge.register("test:content", catalog.externalContent()) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            session.world[BlockPosition(0, 4, 0)] = session.registries.block[machine]!!.states.default
            NeoForgeMachineAdapter(catalog).register("test:machines").use {
                ClientPayloadChannels.dispatch(session, ResourceLocation.of("neoforge:advanced_open_screen"), write {
                    writeVarInt(5); writeVarInt(0); writeNBT("Infuser"); writeVarInt(8); writeLong(4L)
                })
                val container = session.player.items.opened as MachineContainer
                update(17) {
                    property(7, 0); writeByteArray(write {
                        writeBoolean(true); writeBoolean(true); writeUUID(owner); writeString("Somebody")
                        writeVarInt(1); writeBoolean(false); writeVarInt(1); writeString("Friend") // private, one trusted player
                    })
                    property(4, 1); writeVarInt(0)
                    property(4, 2); writeVarInt(1)
                    property(0, 3); writeBoolean(true) // is and was powered
                    property(0, 4); writeBoolean(false)
                    property(10, 5); writeVarLong(500L); writeVarInt(5)
                    for (index in 6..9) { property(5, index); writeVarLong(20_000L) }
                    for (index in 10..14) { property(0, index); writeBoolean(false) }
                    property(4, 15); writeVarInt(20)
                    property(4, 16); writeVarInt(200)
                }
                val complete = container.machineState.snapshot
                val chemical = complete.chemicals.single()
                assertEquals(listOf(chemical.domain, chemical.chemical, chemical.amount), listOf(ResourceLocation.of("mekanism:chemical"), ResourceLocation.of("mekanism:redstone"), 500L))
                assertEquals(complete.access!!.let { listOf(it.owner, it.ownerName, it.mode, it.trustedPlayers.toList()) }, listOf(owner, "Somebody", MachineAccessMode.PRIVATE, listOf("Friend")))
                assertEquals(complete.energy?.value, 200_000_000L.toBigInteger()) // in 1/10000 J
                assertEquals(complete.progress?.capacity, 200L.toBigInteger())
                assertEquals(complete.properties["redstone_mode"], 1L)

                val invalid = mapOf<String, PlayOutByteBuffer.() -> Unit>(
                    "powered as number" to { property(4, 3); writeVarInt(1) },
                    "index" to { property(4, 17); writeVarInt(1) },
                    "too much" to { property(5, 5); writeVarLong(1001L) },
                    "energy of 10.5" to { property(15, 7); writeVarLong(1L); writeShort(0) },
                )
                for ((name, write) in invalid) {
                    expectThrows(name, IllegalArgumentException::class.java) { update(1, write) }
                    assertEquals(container.machineState.snapshot, complete, name)
                }
                update(2) { property(0, 4); writeBoolean(true); property(5, 5); writeVarLong(490L) }
                assertEquals(container.machineState.snapshot.chemicals.single().amount, 490L)
            }
        }
    }

    fun `item data of the generators`() {
        MekanismItemComponents.register("test:components").use {
            val data = stack(2) { writeVarInt(64); writeVarInt(2); writeVarInt(65); writeBoolean(true) }
            assertEquals(write { writeItemStack(read(data)) }, data)
        }
    }

    private fun config(name: String, text: String) = NeoForgeConfigPayload("Mekanism/$name.toml", text.toByteArray())

    fun `limits of the generators`() {
        val storage = config("generator-storage", "heatGenerator = 160000\nbioGenerator = 170000\nwindGenerator = 200000\n")
        val settings = config("generators", """
            [bio_generator]
            bioGeneration = 350
            tankCapacity = 24000
            [heat_generator]
            heatGeneration = 200
            heatGenerationLava = 30
            heatGenerationNether = 100
            tankCapacity = 25000
            [gas_generator]
            tankCapacity = 18000
            [wind_generator]
            generationMin = 60
            generationMax = 480
        """.trimIndent())
        fun joules(value: Long) = (value * 10_000L).toBigInteger()

        MekanismHeatConfigurations().use { heat ->
            heat.accept(session, storage); heat.accept(session, settings)
            assertEquals(heat.limits(session), MekanismHeatConfigurations.Limits(joules(160_000), 25_000L, joules(2 * (200 + 7 * 30 + 100))))
        }
        MekanismBioGeneratorConfigurations().use { bio ->
            bio.accept(session, storage); bio.accept(session, settings)
            assertEquals(bio.limits(session), MekanismBioGeneratorConfigurations.Limits(joules(170_000), 24_000L, joules(350)))
        }
        MekanismWindConfigurations().use { wind ->
            wind.accept(session, storage); wind.accept(session, settings)
            assertEquals(wind.limits(session), MekanismWindConfigurations.Limits(joules(200_000), joules(60), joules(960)))
        }
        MekanismGasGeneratorConfigurations().use { gas ->
            gas.accept(session, config("general", "[energy_conversion]\nmaxEnergyPerSteam = 10\n")); gas.accept(session, settings)
            expectThrows(IllegalArgumentException::class.java) { gas.limits(session) } // the fuels are missing
            for (energy in listOf(200L, 300L)) { // and after a reload
                gas.accept(session, mapOf(ResourceLocation.of("mekanism:hydrogen") to energy.toBigInteger()))
                assertEquals(gas.limits(session), MekanismGasGeneratorConfigurations.Limits(joules(1000 * energy), 18_000L))
            }
        }
    }

    fun `wind multiplier is a real number`() {
        fun joules(value: Long) = (value * 10_000L).toBigInteger()
        val id = "mekanismgenerators:wind_generator"
        val catalog = RemoteRegistryCatalog("1.21.1", "neoforge", "21.1.200", mapOf("mekanism" to "10.7.20", "mekanismgenerators" to "10.7.20"), mapOf(
            "minecraft:fluid" to mapOf("minecraft:empty" to 0), "minecraft:menu" to mapOf(id to 0), "minecraft:item" to mapOf(id to 0), "mekanism:chemical" to mapOf("mekanism:empty" to 0),
        ), listOf(RemoteBlockDefinition(id, 0, listOf(RemoteBlockStateDefinition(0, emptyMap())))), "wind")
        val session = SessionTestUtil.createSession(worldSize = 1, version = "1.21.1")
        session.registries::remoteRegistryIds.forceSet(RemoteRegistryIds.prepare(catalog))
        fun write(write: PlayOutByteBuffer.() -> Unit) = PlayOutByteBuffer(session).apply(write).toArray()
        fun update(multiplier: PlayOutByteBuffer.() -> Unit) = ClientPayloadChannels.dispatch(session, ResourceLocation.of("mekanism:update_container"), write {
            writeShort(5); writeVarInt(9)
            writeVarInt(7); writeShort(0); writeByteArray(write { writeBoolean(false) })
            for (index in 1..2) { writeVarInt(4); writeShort(index); writeVarInt(0) }
            for (index in 3..4) { writeVarInt(0); writeShort(index); writeBoolean(false) }
            for (index in 5..6) { writeVarInt(5); writeShort(index); writeVarLong(1000L) }
            multiplier()
            writeVarInt(0); writeShort(8); writeBoolean(false)
        })
        SessionContentBridge.register("test:content", catalog.externalContent()) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            session.world[BlockPosition(0, 4, 0)] = session.registries.block[ResourceLocation.of(id)]!!.states.default
            val limits = NeoForgeMachineAdapter.GeneratorLimits(wind = { MekanismWindConfigurations.Limits(joules(200_000), joules(60), joules(960)) })
            NeoForgeMachineAdapter(catalog, limits).register("test:machines").use {
                ClientPayloadChannels.dispatch(session, ResourceLocation.of("neoforge:advanced_open_screen"), write {
                    writeVarInt(5); writeVarInt(0); writeNBT("Wind"); writeVarInt(8); writeLong(4L)
                })
                val container = session.player.items.opened as MachineContainer
                update { writeVarInt(2); writeShort(7); writeDouble(2.5) }
                val snapshot = container.machineState.snapshot
                assertEquals(listOf(snapshot.energy?.value, snapshot.energyPotentialPerTick), listOf(joules(1000), joules(150)))
                for (invalid in listOf(Double.NaN, -1.0)) expectThrows(IllegalArgumentException::class.java) { update { writeVarInt(2); writeShort(7); writeDouble(invalid) } }
            }
        }
    }
}
