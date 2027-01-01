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

class NeoForgeSecurityDeskIntegrationTest {
    @Test fun `bounding proxy consumes one native interaction and retires its source handler`() {
        val target=NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set source pack")))
        IT.VERSION
        val session=createSession(worldSize=1,version="1.20.4");val root=BlockPosition(0,0,0);val upper=BlockPosition(0,1,0)
        MekanismBoundingBlockEntity.register("test:desk-proxy").use { registration ->
            SessionContentBridge.register("test:desk-proxy-content",target.content) {it===session}.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session));session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                val desk=requireNotNull(session.registries.block[ResourceLocation.of("mekanism:security_desk")]);assertTrue((desk as de.bixilon.minosoft.modding.runtime.content.ContentBlock).definition.consumesInteraction)
                session.world[root]=desk.states.default
                val proxy=requireNotNull(session.registries.block[ResourceLocation.of("mekanism:bounding_block")]);session.world[upper]=proxy.states.default
                val entity=requireNotNull(de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities.build(session,upper,proxy.states.default)) as MekanismBoundingBlockEntity
                val hit=de.bixilon.minosoft.camera.target.targets.BlockTarget(de.bixilon.kmath.vec.vec3.d.Vec3d(.5,1.5,.5),1.0,de.bixilon.minosoft.data.direction.Directions.NORTH,proxy.states.default,entity,upper)
                val handler=proxy as de.bixilon.minosoft.data.registries.blocks.types.properties.InteractBlockHandler
                assertEquals(handler.interact(session,hit,de.bixilon.minosoft.data.entities.entities.player.Hands.MAIN,null),de.bixilon.minosoft.input.interaction.InteractionResults.FAILED)
                entity.updateNBT(mapOf("main" to mapOf("X" to 0,"Y" to 0,"Z" to 0)))
                assertEquals(handler.interact(session,hit,de.bixilon.minosoft.data.entities.entities.player.Hands.MAIN,null),de.bixilon.minosoft.input.interaction.InteractionResults.SUCCESS)
                session.player.input=session.player.input.copy(sneak=true)
                assertEquals(handler.interact(session,hit,de.bixilon.minosoft.data.entities.entities.player.Hands.MAIN,null),de.bixilon.minosoft.input.interaction.InteractionResults.IGNORED)
                session.player.input=session.player.input.copy(sneak=false)
                expectThrows(IllegalArgumentException::class.java) {entity.updateNBT(mapOf("main" to mapOf("X" to Int.MAX_VALUE,"Y" to 0,"Z" to 0)))}
                assertEquals(entity.toNbt()["main"],mapOf("X" to 0,"Y" to 0,"Z" to 0))
                expectThrows(IllegalArgumentException::class.java) {entity.updateNBT(mapOf("main" to mapOf("X" to 0,"Y" to 1,"Z" to 0)))}
                registration.close()
                assertEquals(handler.interact(session,hit,de.bixilon.minosoft.data.entities.entities.player.Hands.MAIN,null),de.bixilon.minosoft.input.interaction.InteractionResults.IGNORED)
                assertNull(de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities.build(session,upper,proxy.states.default))
            }
        }
    }
    @Test fun `original desk slots policy trust requests and retirement normalize to native controls`() {
        val root=Path.of(System.getenv("MINOSOFT_SECURITY_DESK_FIXTURES") ?: throw SkipException("Set original desk fixtures"))
        val record=ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["securityDesk"]
        assertEquals(record["properties"].size(),2);assertEquals(record["slots"].size(),38)
        val target=NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set source pack")))
        IT.VERSION
        val session=createSession(worldSize=1,version="1.20.4");val network=session.connection as TestNetwork;network.active=true
        val owner=OfflineAccount("FactoryFixture",null);owner::uuid.forceSet(java.util.UUID.fromString(record["owner"].asText()));session::account.forceSet(owner)
        val outsider=OfflineAccount("Outsider",null);val position=BlockPosition(0,0,0);val block=ResourceLocation.of("mekanism:security_desk")
        fun packet(receipt: JsonNode): ByteArray {val bytes=Files.readAllBytes(root.resolve(receipt["file"].asText()));assertEquals(bytes.size,receipt["bytes"].asInt());assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),receipt["sha256"].asText());return bytes}
        fun deliver(receipt: JsonNode){assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(receipt)))}
        SessionContentBridge.register("test:desk-content",target.content) {it===session}.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session));session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
            session.world[position]=requireNotNull(session.registries.block[block]).states.default
            val opening=OutByteBuffer().apply {writeVarInt(1);writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(block.toString()));writeByte(8);writeShort(4);writeBareByteArray("Desk".encodeToByteArray());writeVarInt(8);writeLong(0L)}.toArray()
            val adapter=NeoForgeMachineAdapter(target.catalog);lateinit var container:MachineContainer
            adapter.register("test:desk-menu").use {
                assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening));container=session.player.items.opened as MachineContainer
                val control=requireNotNull(container.accessPolicyControl);assertFalse(container.canControlSecurity);assertFalse(container.canControlRedstone);assertNull(container.portControl);assertNull(container.upgradeControl)
                assertEquals(container.layout.visibleSlots.map {listOf(it.id,it.x,it.y)},listOf(listOf(0,146,18),listOf(1,146,97)));assertEquals(container.layout.machineSlots,2)
                assertFalse(control.toggleOverride(container));deliver(record["unowned"]);assertFalse(control.selectMode(container,MachineAccessMode.PRIVATE));assertNull(network.take())
                var requests=0
                fun sent(receipt: JsonNode,channel: String="mekanism:gui_interact"){val value=network.take() as ChannelC2SP;assertEquals(value.channel.toString(),channel);assertEquals(value.data,packet(receipt));requests++}
                for(sample in record["states"]) {
                    deliver(sample["packet"]);val state=container.machineState.snapshot;val policy=requireNotNull(state.access)
                    assertNull(state.security);assertEquals(policy.mode.name,sample["mode"].asText());assertEquals(policy.overridden,sample["override"].asBoolean());assertEquals(policy.owner,owner.uuid)
                    for(mode in MachineAccessMode.entries) {
                        assertEquals(control.selectMode(container,mode),mode!=policy.mode)
                        if(mode!=policy.mode)sent(record["commands"]["SECURITY_DESK_MODE"][mode.ordinal]) else assertNull(network.take())
                        assertSame(container.machineState.snapshot,state)
                    }
                    assertTrue(control.toggleOverride(container));sent(record["commands"]["OVERRIDE_BUTTON"][0]);assertSame(container.machineState.snapshot,state)
                    session::account.forceSet(outsider);assertFalse(control.toggleOverride(container));assertFalse(control.selectMode(container,MachineAccessMode.PRIVATE));assertFalse(control.addTrusted(container,"AccessVisitor"));assertNull(network.take());session::account.forceSet(owner)
                }
                for(name in listOf("","a b","a-b","ä","a".repeat(17))) {assertFalse(control.acceptsName(name));assertFalse(control.addTrusted(container,name));assertNull(network.take())}
                assertTrue(control.addTrusted(container,"AccessVisitor"));sent(record["commands"]["ADD_TRUSTED"],"mekanism:add_trusted")
                assertFalse(control.removeTrusted(container,0,"AccessVisitor"));deliver(record["trusted"]);assertEquals(container.machineState.snapshot.access?.trustedPlayers,listOf("AccessVisitor"))
                assertFalse(control.removeTrusted(container,0,"Other"));assertFalse(control.removeTrusted(container,-1,"AccessVisitor"));assertNull(network.take())
                assertTrue(control.removeTrusted(container,0,"AccessVisitor"));sent(record["commands"]["REMOVE_TRUSTED"][0]);assertEquals(container.machineState.snapshot.access?.trustedPlayers,listOf("AccessVisitor"))
                deliver(record["paged"]);assertEquals(container.machineState.snapshot.access?.trustedPlayers?.size,9)
                assertTrue(control.removeTrusted(container,8,"Visitor8"));sent(record["commands"]["REMOVE_TRUSTED"][8])
                deliver(record["removed"]);assertTrue(requireNotNull(container.machineState.snapshot.access).trustedPlayers.isEmpty());assertFalse(control.removeTrusted(container,0,"AccessVisitor"));assertEquals(requests,21)
                val accepted=container.machineState.snapshot
                val bad=OutByteBuffer().apply {writeByte(1);writeVarInt(1);writeVarInt(4);writeShort(1);writeVarInt(3)}.toArray()
                expectThrows(IllegalArgumentException::class.java) {ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),bad)};assertSame(container.machineState.snapshot,accepted)
                container.machineState.update(accepted.copy(revision=accepted.revision+1,access=de.bixilon.minosoft.data.container.machine.MachineAccessState(owner.uuid,"Owner",MachineAccessMode.PUBLIC,false,List(1024){"Visitor$it"})))
                assertFalse(control.addTrusted(container,"NewVisitor"));assertNull(network.take())
                session.world[position]=requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default;assertFalse(control.toggleOverride(container));assertNull(network.take())
            }
            val retired=requireNotNull(container.accessPolicyControl);assertFalse(retired.toggleOverride(container));assertFalse(retired.addTrusted(container,"AccessVisitor"));assertNull(session.player.items.opened)
        }
    }
}
