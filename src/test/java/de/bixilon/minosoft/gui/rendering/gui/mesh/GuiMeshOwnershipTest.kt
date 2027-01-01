/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.mesh

import de.bixilon.minosoft.gui.rendering.gui.gui.GuiMeshOwnership
import de.bixilon.minosoft.gui.rendering.system.base.buffer.vertex.VertexBuffer
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy
import kotlin.test.*

class GuiMeshOwnershipTest {
    @Test fun `closing a GUI retires its live mesh rejects late work and queued cleanup stays idempotent`() {
        val queue=mutableListOf<()->Unit>()
        val owner=GuiMeshOwnership { queue+=it }
        val first=Fixture(); val second=Fixture(); val late=Fixture()
        val initial=owner.epoch()!!
        assertTrue(owner.publish(initial,first.mesh,1)); first.mesh.load()
        assertTrue(owner.publish(initial,second.mesh,2)); second.mesh.load()
        assertEquals(queue.size,1)
        owner.invalidate()
        assertNull(owner.current); assertEquals(owner.revision,0)
        assertEquals(queue.size,2)
        assertFalse(owner.publish(initial,late.mesh,3))
        assertEquals(late.mesh.state,MeshStates.UNLOADED); assertEquals(late.drops,1)
        owner.close(); queue.forEach { it() }; owner.close()
        assertEquals(first.unloads,1); assertEquals(second.unloads,1)
        assertNull(owner.epoch())
    }

    @Test fun `reopening has a fresh epoch while failed cleanup retains ownership for retry`() {
        val queue=mutableListOf<()->Unit>()
        val owner=GuiMeshOwnership { queue+=it }
        val mesh=Fixture()
        owner.publish(owner.epoch()!!,mesh.mesh,4); mesh.mesh.load()
        owner.invalidate()
        owner.resume()
        val replacement=Fixture()
        assertTrue(owner.publish(owner.epoch()!!,replacement.mesh,4)); replacement.mesh.load()
        mesh.failUnload=true
        assertFailsWith<IllegalStateException> { queue.removeAt(0)() }
        owner.close()
        assertEquals(mesh.unloads,1); assertEquals(replacement.unloads,1)
    }

    private class Fixture {
        var unloads=0
        var drops=0
        var failUnload=false
        val mesh=Mesh(Proxy.newProxyInstance(VertexBuffer::class.java.classLoader,arrayOf(VertexBuffer::class.java)) { _,method,_ ->
            when(method.name) {
                "init" -> Unit
                "unload" -> { if(failUnload) { failUnload=false; throw IllegalStateException("Injected cleanup failure") }; unloads++; Unit }
                "drop" -> { drops++; Unit }
                else -> error("Unexpected buffer call: ${method.name}")
            }
        } as VertexBuffer)
    }
}
