/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.minosoft.protocol.network.session.play.channel

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.loader.fabric.FabricClientPayloadChannels
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.protocol.buffers.play.PacketDecoderRegistry
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.annotations.Test

/** Controlled native callbacks establish execution visibility, not packet compatibility or graphics behavior. */
class ProtocolPublicationIntegrationTest {
    @Test
    fun `named decoders retain resource identity and legacy callers remain unnamed`() {
        IT.VERSION
        val session=createSession(version="1.20.4")
        val registry=PacketDecoderRegistry<String>()
        val type=ResourceLocation.of("test:named_type")
        val identity=ResourceLocation.of("test:recipe_one")
        val before=ContributionPublication.shared.view()
        registry.registerNamed("test:named") { receivedType,receivedId,buffer ->
            assertEquals(receivedType,type);assertEquals(buffer.offset,0)
            receivedId?.toString() ?: "unnamed"
        }.use {
            fun buffer()=PlayInByteBuffer(byteArrayOf(),session)
            assertEquals(registry.decodeNamed(type,identity,buffer()),identity.toString())
            assertEquals(registry.decode(type,buffer()),"unnamed")
            assertNull(registry.decodeNamed(type,identity,buffer(),before))
        }
        assertNull(registry.decodeNamed(type,identity,PlayInByteBuffer(byteArrayOf(),session)))
    }

    @Test
    fun `configuration play and three decoder registries publish and retire together`() {
        IT.VERSION
        val session = createSession(version="1.20.4")
        val publication = ContributionPublication.shared
        val configuration = ConfigurationPayloadRegistry<Int>()
        val text = PacketDecoderRegistry<String>()
        val number = PacketDecoderRegistry<Int>()
        val flag = PacketDecoderRegistry<Boolean>()
        val id = ResourceLocation.of("test:protocol_publication")
        val counts = IntArray(5)
        val before = publication.view()
        fun invoke(): List<Any?> = listOf(configuration.handle(1,id,byteArrayOf(1)),
            ClientPayloadChannels.dispatch(session,id,byteArrayOf(1)),text.decode(id,PlayInByteBuffer(byteArrayOf(),session)),
            number.decode(id,PlayInByteBuffer(byteArrayOf(),session)),flag.decode(id,PlayInByteBuffer(byteArrayOf(),session)))
        val leases = publication.prepare {
            listOf(configuration.register("test:configuration") { context,channel,bytes ->
                assertEquals(context,1);assertEquals(channel,id);assertEquals(bytes[0],1.toByte());counts[0]++;true
            },ClientPayloadChannels.register("test:play",id) { counts[1]++ },
                text.register("test:text") { _,_ -> counts[2]++;"decoded" },
                number.register("test:number") { _,_ -> counts[3]++;7 },
                flag.register("test:flag") { _,_ -> counts[4]++;true }).also {
                assertEquals(invoke(),listOf(false,false,null,null,null))
                assertEquals(counts.toList(),List(5) { 0 })
            }
        }
        try {
            val active = publication.view()
            assertEquals(active.revision,before.revision+1)
            assertEquals(invoke(),listOf(true,true,"decoded",7,true))
            assertEquals(counts.toList(),List(5) { 1 })
            assertTrue(configuration.owners(before).isEmpty())
            assertTrue(text.owners(before).isEmpty())
            assertFalse(ClientPayloadChannels.registrations(before).containsKey(id))
            publication.withdraw {
                leases.asReversed().forEach(AutoCloseable::close)
                assertEquals(invoke(),listOf(true,true,"decoded",7,true))
            }
            assertEquals(invoke(),listOf(false,false,null,null,null))
            assertEquals(counts.toList(),List(5) { 2 })
            assertEquals(configuration.owners(active),listOf("test:configuration"))
        } finally { leases.asReversed().forEach(AutoCloseable::close) }
    }

    @Test
    fun `failed protocol replacement keeps old handlers callable and discards new ones`() {
        IT.VERSION
        val session = createSession(version="1.20.4")
        val publication = ContributionPublication.shared
        val configuration = ConfigurationPayloadRegistry<Unit>()
        val decoder = PacketDecoderRegistry<String>()
        val id = ResourceLocation.of("test:protocol_rejection")
        var oldCalls = 0;var newCalls = 0
        val old = listOf(configuration.register("test:old") { _,_,_ -> oldCalls++;true },
            ClientPayloadChannels.register("test:old",id) { oldCalls++ },decoder.register("test:old") { _,_ -> oldCalls++;"old" })
        fun invoke() {
            assertTrue(configuration.handle(Unit,id,byteArrayOf()))
            assertTrue(ClientPayloadChannels.dispatch(session,id,byteArrayOf()))
            assertEquals(decoder.decode(id,PlayInByteBuffer(byteArrayOf(),session)),"old")
        }
        try {
            invoke() // warm the play channel index before a rejected replacement
            expectThrows(IllegalStateException::class.java) {
                publication.prepare {
                    old.asReversed().forEach(AutoCloseable::close)
                    configuration.register("test:new") { _,_,_ -> newCalls++;true }
                    ClientPayloadChannels.register("test:new",id) { newCalls++ }
                    decoder.register("test:new") { _,_ -> newCalls++;"new" }
                    invoke()
                    error("reject candidate")
                }
            }
            invoke()
            assertEquals(newCalls,0)
            assertEquals(oldCalls,9)
            assertEquals(configuration.owners(),listOf("test:old"))
            assertEquals(decoder.owners(),listOf("test:old"))
            assertEquals(ClientPayloadChannels.registrations()[id],listOf("test:old"))
        } finally { publication.withdraw { old.asReversed().forEach(AutoCloseable::close) } }
    }

    @Test
    fun `play index preserves duplicate owner order detached bytes and foreign view rejection`() {
        IT.VERSION
        val session = createSession(version="1.20.4")
        val id = ResourceLocation.of("test:protocol_order")
        val calls = mutableListOf<Int>()
        val bytes = byteArrayOf(1)
        val first = ClientPayloadChannels.register("test:duplicate",id) { context ->
            calls += 1
            val copy = context.copyPayload();copy[0]=9
            assertEquals(context.copyPayload()[0],1.toByte())
        }
        try {
            ClientPayloadChannels.register("test:duplicate",id) { context -> calls += 2;assertEquals(context.copyPayload()[0],1.toByte()) }.use {
                assertEquals(ClientPayloadChannels.registrations()[id],listOf("test:duplicate","test:duplicate"))
                assertTrue(ClientPayloadChannels.dispatch(session,id,bytes))
                assertEquals(calls,listOf(1,2));assertEquals(bytes[0],1.toByte())
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.registrations(ContributionPublication().view()) }
                first.close()
                ClientPayloadChannels.register("test:replacement",id) { calls += 3 }.use {
                    first.close();calls.clear()
                    assertTrue(ClientPayloadChannels.dispatch(session,id,bytes))
                    assertEquals(calls,listOf(2,3))
                }
            }
        } finally { first.close() }
        assertFalse(ClientPayloadChannels.dispatch(session,id,bytes))
    }
    @Test
    fun `Fabric receivers stage on existing routes preserve isolation and retire in one revision`() {
        IT.VERSION
        val session = createSession(version="1.20.4")
        val publication = ContributionPublication.shared
        val id = ResourceLocation.of("test:fabric_protocol_publication")
        val calls = mutableListOf<String>()
        val first = FabricClientPayloadChannels.register("test:fabric-first",id) { calls += "first";error("isolated source callback failure") }
        val native = ClientPayloadChannels.register("test:native",id) { calls += "native" }
        val second = FabricClientPayloadChannels.register("test:fabric-second",id) { calls += "second" }
        fun invoke() {
            calls.clear()
            assertTrue(ClientPayloadChannels.dispatch(session,id,byteArrayOf()))
            assertEquals(calls,listOf("first","second","native"))
        }
        try {
            invoke()
            val before = publication.view()
            expectThrows(IllegalStateException::class.java) {
                publication.prepare {
                    FabricClientPayloadChannels.register("test:fabric-candidate",id) { error("Unpublished receiver executed") }
                    invoke()
                    assertEquals(FabricClientPayloadChannels.registrations()[id],listOf("test:fabric-first","test:fabric-second"))
                    error("reject source candidate")
                }
            }
            assertEquals(publication.view().revision,before.revision)
            invoke()
            publication.withdraw { second.close();first.close();invoke() }
            assertEquals(publication.view().revision,before.revision+1)
            assertFalse(FabricClientPayloadChannels.registrations().containsKey(id))
            calls.clear()
            assertFalse(FabricClientPayloadChannels.dispatch(session,id,byteArrayOf()))
            assertTrue(calls.isEmpty())
            assertTrue(ClientPayloadChannels.dispatch(session,id,byteArrayOf()))
            assertEquals(calls,listOf("native"))
        } finally { second.close();native.close();first.close() }
    }

    @Test
    fun `opaque receiver group observes once per grouped delivery and retires with receivers`() {
        IT.VERSION
        val session = createSession(version="1.20.4")
        val id = ResourceLocation.of("test:grouped_delivery")
        var observed = 0;var calls = 0
        val group = ClientPayloadChannels.ReceiverGroup { observed++ }
        val first = group.register("test:first",id) { calls++ }
        val second = group.register("test:second",id) { calls++ }
        try {
            assertTrue(ClientPayloadChannels.dispatch(session,id,byteArrayOf()))
            assertEquals(observed,1);assertEquals(calls,2)
            assertTrue(group.dispatch(session,id,byteArrayOf()))
            assertEquals(observed,2);assertEquals(calls,4)
        } finally { ContributionPublication.shared.withdraw { second.close();first.close() } }
        assertFalse(ClientPayloadChannels.dispatch(session,id,byteArrayOf()))
        assertEquals(observed,2)
    }

}
