/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.data.accounts.types.offline.OfflineAccount
import de.bixilon.minosoft.data.container.machine.MachineAccessMode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachinePortAction
import de.bixilon.minosoft.data.container.machine.MachinePortMode
import de.bixilon.minosoft.data.container.machine.MachinePortRole
import de.bixilon.minosoft.data.container.machine.MachinePortKind
import de.bixilon.minosoft.data.container.machine.MachinePortSide
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.network.client.test.TestNetwork
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

class NeoForgeSecurityIntegrationTest {
    @Test fun `all supported original menus preserve local modes owner gating exact commands and retirement`() {
        val root = Path.of(System.getenv("MINOSOFT_SECURITY_FIXTURES") ?: throw SkipException("Set original access fixtures"))
        val records = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["security"].toList();assertEquals(records.size,66)
        val target = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set source pack")))
        val tiers = Files.readAllBytes(Path.of(requireNotNull(System.getenv("MINOSOFT_CHEMICAL_TANK_FIXTURES"))).resolve("tiers.toml"))
        val cubes = MekanismEnergyCubeConfigurations.decode(tiers);val fluids = MekanismFluidTankConfigurations.decode(tiers);val chemicals = MekanismChemicalTankConfigurations.decode(tiers)
        IT.VERSION
        val session = createSession(worldSize=1,version="1.20.4");val network = session.connection as TestNetwork;network.active=true
        de.bixilon.minosoft.modding.api.ModRegistrationScope().use { scope ->
        val heat=scope.own(MekanismHeatConfigurations());val wind=scope.own(MekanismWindConfigurations());val bio=scope.own(MekanismBioGeneratorConfigurations());val gas=scope.own(MekanismGasGeneratorConfigurations())
        val configRoot=Path.of(requireNotNull(System.getenv("MINOSOFT_BIO_GENERATOR_FIXTURES")))
        val storage=Files.readString(configRoot.resolve("generator-storage.toml"))
        fun sourceCapacity(key: String): java.math.BigInteger {
            val exactLine=storage.lineSequence().single { it.trimStart().startsWith(key + " = ") }
            return exactLine.substringAfter('=').trim().removeSurrounding("\"").toBigDecimal().movePointRight(4).toBigIntegerExact()
        }
        val solar=sourceCapacity("solarGenerator");val advancedSolar=sourceCapacity("advancedSolarGenerator")
        for(name in listOf("general.toml","generator-storage.toml","generators.toml")) {
            val payload=NeoForgeConfigPayload("Mekanism/"+name,Files.readAllBytes(configRoot.resolve(name)))
            heat.accept(session,payload);wind.accept(session,payload);bio.accept(session,payload);gas.accept(session,payload)
        }
        val owner = OfflineAccount("FactoryFixture",null);owner::uuid.forceSet(java.util.UUID.fromString(records.first()["owner"].asText()));session::account.forceSet(owner)
        val outsider = OfflineAccount("Outsider",null);val position = BlockPosition(0,0,0)
        var states=0;var commands=0;var denied=0
        fun packet(receipt: JsonNode): ByteArray {
            val bytes=Files.readAllBytes(root.resolve(receipt["file"].asText()));assertEquals(bytes.size,receipt["bytes"].asInt());assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),receipt["sha256"].asText());return bytes
        }
        fun deliver(receipt: JsonNode) { assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(receipt))) }
        SessionContentBridge.register("test:security-content",target.content) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session));session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
            for(record in records) {
                session::account.forceSet(owner)
                val block=ResourceLocation.of(record["block"].asText());session.world[position]=requireNotNull(session.registries.block[block]).states.default
                val opening=OutByteBuffer().apply {writeVarInt(1);writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(record["menu"].asText()));writeByte(8);writeShort(6);writeBareByteArray("Access".encodeToByteArray());writeVarInt(8);writeLong(0L)}.toArray()
                val adapter=NeoForgeMachineAdapter(target.catalog,NeoForgeMachineAdapter.GeneratorLimits(solar={solar.longValueExact()},advancedSolar={advancedSolar},heat=heat::limits,wind=wind::limits,bio=bio::limits,gas=gas::limits));lateinit var container:MachineContainer
                adapter.register("test:security-menu",cubeTier={_,tier -> cubes.getValue(tier)},fluidCapacity={_,tier -> fluids.getValue(tier)},chemicalCapacity={_,tier -> chemicals.getValue(tier)}).use {
                    assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening));container=session.player.items.opened as MachineContainer
                    while(network.take()!=null) { /* discard previous close */ }
                    assertTrue(container.canControlSecurity);assertFalse(container.cycleSecurity());assertNull(network.take())
                    deliver(record["unowned"]);assertNull(container.machineState.snapshot.security?.owner);assertFalse(container.cycleSecurity());assertNull(network.take())
                    for(sample in record["states"]) {
                        deliver(sample["packet"]);states++
                        val state=container.machineState.snapshot;val access=requireNotNull(state.security)
                        assertEquals(access.mode.name,sample["mode"].asText());assertEquals(access.owner,owner.uuid);assertEquals(state.access?.mode,MachineAccessMode.PUBLIC,"Frequency policy is distinct from the machine's local mode")
                        for(reverse in listOf(false,true)) {
                            assertTrue(container.cycleSecurity(reverse));commands++;val sent=network.take() as ChannelC2SP
                            assertEquals(sent.channel.toString(),"mekanism:gui_interact");assertEquals(sent.data,packet(record[if(reverse) "PREVIOUS_SECURITY_MODE" else "NEXT_SECURITY_MODE"]));assertSame(container.machineState.snapshot,state,"No optimistic local access changes")
                            session::account.forceSet(outsider);assertFalse(container.cycleSecurity(reverse));assertNull(network.take());denied++;session::account.forceSet(owner)
                        }
                    }
                    val accepted=container.machineState.snapshot
                    val bad=OutByteBuffer().apply {writeByte(1);writeVarInt(1);writeVarInt(4);writeShort(1);writeVarInt(3)}.toArray()
                    expectThrows(IllegalArgumentException::class.java) {ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),bad)};assertSame(container.machineState.snapshot,accepted)
                }
                assertFalse(container.cycleSecurity());assertNull(session.player.items.opened)
            }
        }
        assertEquals(states,198);assertEquals(commands,396);assertEquals(denied,396)
        }
    }
}
