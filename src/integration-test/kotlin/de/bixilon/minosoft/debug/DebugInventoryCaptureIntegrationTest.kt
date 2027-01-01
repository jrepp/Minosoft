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
package de.bixilon.minosoft.debug

import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachineLayout
import de.bixilon.minosoft.data.container.machine.MachineSlot
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import de.bixilon.minosoft.test.ITUtil.allocate
import de.bixilon.minosoft.gui.rendering.RenderContext
import org.testng.Assert.*
import org.testng.annotations.Test

class DebugInventoryCaptureIntegrationTest {
    @Test fun `native inventory evidence snapshots exact hotbar bindings without changing contents or revisions`() {
        IT.VERSION
        val session=createSession(version="1.20.4")
        val layout=MachineLayout(3,listOf(MachineSlot(2,10,51)))
        val container=MachineContainer(session,MachineContainer.type(ResourceLocation.of("test:machine"),layout),null,5,layout)
        val item=requireNotNull(session.registries.item[ResourceLocation.of("minecraft:iron_ingot")])
        container.items[32]=ItemStack(item)
        val revision=container.serverRevision
        val evidence=DebugInventoryCapture.container(container)
        assertEquals(evidence.path("occupiedSlots").asInt(),1)
        assertFalse(evidence.path("truncated").asBoolean())
        assertEquals(evidence.path("slots")[0].path("slot").asInt(),32)
        assertEquals(evidence.path("hotbar")[2].path("slot").asInt(),32)
        assertEquals(evidence.path("hotbar")[2].path("target").asText(),"HOTBAR_3")
        assertEquals(container.serverRevision,revision)
        assertEquals(container.items[32]?.count,1)
        container.items[32]=ItemStack(item,4)
        assertEquals(evidence.path("slots")[0].path("count").asInt(),1,"Snapshot must not alias live stack state")
        repeat(130) { container.items[it]=ItemStack(item) }
        val bounded=DebugInventoryCapture.container(container)
        assertEquals(bounded.path("slots").size(),128)
        assertTrue(bounded.path("truncated").asBoolean())
        assertEquals(bounded.path("occupiedSlots").asInt(),130)
    }
    @Test fun `inspection rejects fields and nonobject requests before accessing a render context`() {
        val context=RenderContext::class.java.allocate()
        val mapper=com.fasterxml.jackson.databind.ObjectMapper()
        for(body in listOf("[]","null","1","{\"slot\":1}")) {
            expectThrows(DebugOperationException::class.java) { DebugInventoryCapture.capture(context,mapper.readTree(body)) }
        }
    }

    @Test fun `inventory registration owns both queries and rolls back a failed candidate`() {
        val registry=DebugOperationRegistry()
        val render: ((RenderContext)->DebugOperationResult)->java.util.concurrent.CompletableFuture<DebugOperationResult> = {
            error("Registration must not execute a render callback")
        }
        val occupied=registry.register("test:existing","mods.inventory") { _,_ -> error("Not called") }
        expectThrows(IllegalStateException::class.java) { InventoryDebugOperations.register(registry,render) }
        assertNull(registry.find("inventory.inspect"))
        assertEquals(registry.find("mods.inventory").owner(),"test:existing")
        occupied.close()
        val handle=InventoryDebugOperations.register(registry,render)
        assertEquals(registry.snapshot().map { it.name() },listOf("inventory.inspect","mods.inventory"))
        assertEquals(registry.find("inventory.inspect").descriptor().orElseThrow().effect(),DebugOperationDescriptor.Effect.READ_ONLY)
        handle.close(); handle.close()
        assertTrue(registry.snapshot().isEmpty())
    }

}
