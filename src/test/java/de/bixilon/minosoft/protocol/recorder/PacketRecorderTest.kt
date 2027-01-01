/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.protocol.recorder

import de.bixilon.minosoft.util.json.Jackson
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.DeflaterOutputStream
import kotlin.concurrent.thread
import kotlin.io.path.readBytes
import kotlin.io.path.readLines
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PacketRecorderTest {
    private val report = PacketNames.ofReport(Jackson.MAPPER.readTree("""{
        "configuration": {"clientbound": {"minecraft:custom_payload": {"protocol_id": 1}, "minecraft:finish_configuration": {"protocol_id": 3}},
                          "serverbound": {"minecraft:finish_configuration": {"protocol_id": 3}}},
        "play": {"clientbound": {"minecraft:login": {"protocol_id": 43}, "minecraft:start_configuration": {"protocol_id": 105}},
                 "serverbound": {"minecraft:configuration_acknowledged": {"protocol_id": 12}}}}"""))

    private fun packet(id: Int, body: ByteArray = ByteArray(0)) = varInt(id) + body
    private fun text(value: String) = varInt(value.length) + value.toByteArray()
    private fun handshake(protocol: Int, next: Int) = packet(0, varInt(protocol) + text("localhost") + byteArrayOf(0, 1) + varInt(next))
    private fun deflated(data: ByteArray) = varInt(data.size) + ByteArrayOutputStream().also { out -> DeflaterOutputStream(out).use { it.write(data) } }.toByteArray()
    private fun plain(data: ByteArray) = varInt(0) + data

    @Test
    fun `each direction changes state on its own packets`() {
        val tracker = PacketTracker { report }
        fun names(clientbound: Boolean, frame: ByteArray) = tracker.read(clientbound, frame).let { it.state to it.name }

        assertEquals(RecordedState.HANDSHAKE to "handshake", names(false, handshake(767, 2)))
        assertEquals(RecordedState.LOGIN to "start", names(false, packet(0)))
        assertEquals(RecordedState.LOGIN to "compression", names(true, packet(3, varInt(64))))
        assertEquals(RecordedState.LOGIN to "success", names(true, plain(packet(2))))
        assertEquals(RecordedState.CONFIGURATION to "custom_payload", names(true, deflated(packet(1, ByteArray(100)))))
        assertEquals(RecordedState.LOGIN to "configure", names(false, plain(packet(3))))
        assertEquals(RecordedState.CONFIGURATION to "finish_configuration", names(true, plain(packet(3))))
        assertEquals(RecordedState.PLAY to "login", names(true, plain(packet(43))))
        assertEquals(RecordedState.CONFIGURATION to "finish_configuration", names(false, plain(packet(3))))
        assertEquals(RecordedState.PLAY to "start_configuration", names(true, plain(packet(105))))
        assertEquals(RecordedState.PLAY to "configuration_acknowledged", names(false, plain(packet(12))))
        assertEquals(RecordedState.CONFIGURATION to "custom_payload", names(true, plain(packet(1))))
        assertEquals(RecordedState.CONFIGURATION to null, names(false, plain(packet(90))))
    }

    @Test
    fun `login leads straight to play before 1_20_2`() {
        val tracker = PacketTracker { PacketNames.NONE }
        tracker.read(false, handshake(763, 2))
        tracker.read(true, packet(2))
        assertEquals(RecordedState.PLAY, tracker.read(true, packet(0)).state)
        assertEquals(RecordedState.PLAY, tracker.read(false, packet(0)).state)
    }

    @Test
    fun `compressed packets must have the size they give`() {
        val tracker = PacketTracker { PacketNames.NONE }
        tracker.read(false, handshake(767, 2))
        tracker.read(true, packet(3, varInt(64)))
        val short = deflated(packet(1))
        assertFailsWith<IllegalArgumentException> { tracker.read(true, varInt(50) + short.copyOfRange(1, short.size)) }
        assertFailsWith<IllegalArgumentException> { tracker.read(true, varInt(PacketTracker.MAX_PACKET + 1)) }
    }

    @Test
    fun `Minosoft's table names the packets of 1_20_4`() {
        val versions = Jackson.MAPPER.readTree(javaClass.getResourceAsStream("/assets/minosoft/mapping/versions.json"))
        val names = PacketNames.ofVersions(versions, 765)!!
        assertEquals("bundle", names[RecordedState.PLAY, true, 0])
        assertEquals("ready", names[RecordedState.CONFIGURATION, true, 2])
        assertEquals("settings", names[RecordedState.CONFIGURATION, false, 0])
        assertEquals("select_known_packs", PacketNames.ofVersions(versions, 767)!![RecordedState.CONFIGURATION, true, 14])
        assertEquals("recipe_book", names[RecordedState.PLAY, false, 0x25])
        assertEquals("recipe_book", PacketNames.ofVersions(versions, 767)!![RecordedState.PLAY, false, 0x28])
        assertNull(PacketNames.ofVersions(versions, 768))
    }

    private fun record(directory: Path, toServer: List<ByteArray>, toClient: List<ByteArray>) {
        val bytesToServer = toServer.map { varInt(it.size) + it }.reduce(ByteArray::plus)
        val bytesToClient = toClient.map { varInt(it.size) + it }.reduce(ByteArray::plus)
        val done = CountDownLatch(1)
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            PacketRecorder(0, InetSocketAddress(server.inetAddress, server.localPort), directory, { done.countDown() }) { report }.use { recorder ->
                thread(isDaemon = true) { recorder.run() }
                Socket(InetAddress.getLoopbackAddress(), recorder.port).use { client ->
                    server.accept().use { accepted ->
                        client.getOutputStream().write(bytesToServer)
                        assertContentEquals(bytesToServer, DataInputStream(accepted.getInputStream()).readNBytes(bytesToServer.size))
                        accepted.getOutputStream().write(bytesToClient)
                        assertContentEquals(bytesToClient, DataInputStream(client.getInputStream()).readNBytes(bytesToClient.size))
                    }
                }
                assertTrue(done.await(5, TimeUnit.SECONDS))
            }
        }
    }

    @Test
    fun `traffic passes unchanged and is recorded with its contents`(@TempDir directory: Path) {
        record(directory, listOf(handshake(767, 2), packet(0, text("Steve"))), listOf(packet(3, varInt(64)), plain(packet(2)), deflated(packet(1, text("test:hello") + ByteArray(80)))))
        val connection = directory.resolve("connection-001")
        val lines = connection.resolve("packets.jsonl").readLines().map { Jackson.MAPPER.readTree(it) }
        assertEquals(listOf("handshake", "start", "compression", "success", "custom_payload"), lines.map { it["name"].asText() })
        assertEquals("test:hello", lines.last()["channel"].asText())
        val bodies = connection.resolve("packets.bin").readBytes()
        val start = lines[1]["offset"].asInt()
        assertContentEquals(text("Steve"), bodies.copyOfRange(start, start + lines[1]["size"].asInt()))
    }

    @Test
    fun `an encrypted connection still passes`(@TempDir directory: Path) {
        record(directory, listOf(handshake(767, 2), packet(0)), listOf(packet(1), byteArrayOf(-1, -1, -1, -1, -1)))
        val lines = directory.resolve("connection-001/packets.jsonl").readLines()
        assertTrue(lines.any { "encrypted" in it })
        assertEquals(3, lines.count { "\"name\"" in it })
    }
}
