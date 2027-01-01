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

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.minosoft.data.container.Container
import de.bixilon.minosoft.data.container.actions.types.SlotSwapContainerAction
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.items.ItemElement
import de.bixilon.minosoft.gui.rendering.gui.gui.AbstractLayout
import de.bixilon.minosoft.gui.rendering.gui.gui.GUIMeshElement

/** Bounded, on-request native inventory/input evidence; no source-format dispatch or NBT dump. */
object DebugInventoryCapture {
    val DESCRIPTOR: DebugOperationDescriptor = DebugOperationDescriptor.builder("Read bounded native inventory contents, hotbar bindings and GUI input focus.")
        .role(DebugOperationDescriptor.Role.CLIENT)
        .ownerThread(DebugOperationDescriptor.OwnerThread.CLIENT_RENDER)
        .effect(DebugOperationDescriptor.Effect.READ_ONLY)
        .requestSchema(DebugJson.MAPPER.readTree("""{"type":"object","properties":{},"additionalProperties":false}""") as ObjectNode)
        .responseSchema(DebugJson.MAPPER.readTree("""{"type":"object","additionalProperties":true}""") as ObjectNode)
        .restoration(DebugOperationDescriptor.Restoration.none())
        .attachment(DebugOperationDescriptor.Attachment.none()).build()

    fun capture(context: RenderContext,body: JsonNode): ObjectNode {
        if(!body.isObject || body.size()!=0) throw DebugOperationException("invalid_request","Expected an empty object")
        val gui=context.renderer[GUIRenderer]
        return DebugJson.MAPPER.createObjectNode().apply {
            put("schema",1); put("frame",context.frameNumber)
            set<ObjectNode>("inventory",container(context.session.player.items.inventory))
            context.session.player.items.opened?.let { set<ObjectNode>("opened",container(it)) }
            putObject("input").apply {
                put("mouseX",context.input.mousePosition.x); put("mouseY",context.input.mousePosition.y)
                put("windowWidth",context.window.size.x); put("windowHeight",context.window.size.y)
                put("systemScaleX",context.window.systemScale.x); put("systemScaleY",context.window.systemScale.y)
                gui?.let { put("guiMouseX",it.currentMousePosition.x); put("guiMouseY",it.currentMousePosition.y); put("guiWidth",it.scaledSize.x); put("guiHeight",it.scaledSize.y) }
            }
            putArray("gui").apply {
                for(entry in gui?.gui?.elementOrder.orEmpty().take(16)) {
                    if(entry !is GUIMeshElement<*>) continue
                    addObject().apply {
                        put("element",entry.element.javaClass.simpleName); put("state",entry.state.name)
                        putArray("activePath").apply {
                            var element: Element?=entry.element
                            for(depth in 0 until 8) {
                                val current=element ?: break
                                addObject().apply { put("element",current.javaClass.simpleName); if(current is ItemElement) put("slot",current.slotId) }
                                element=(current as? AbstractLayout<*>)?.activeElement
                            }
                            if(element!=null) addObject().put("truncated",true)
                        }
                    }
                }
            }
        }
    }

    fun container(container: Container): ObjectNode {
        val snapshot=container.lock.locked { DebugJson.MAPPER.createObjectNode().apply {
            put("id",container.id); put("type",container.type.identifier.toString()); put("revision",container.serverRevision)
            val slots=container.items.slots
            put("occupiedSlots",slots.size); put("truncated",slots.size>128)
            putArray("slots").apply {
                for((index,stack) in slots.entries.asSequence().take(128).sortedBy { it.key }) addObject().apply {
                    put("slot",index); put("item",stack.item.identifier.toString()); put("count",stack.count)
                }
            }
            container.floating?.let { stack -> putObject("floating").apply { put("item",stack.item.identifier.toString()); put("count",stack.count) } }
        } }
        // Container behavior may be supplied by a contributor; invoke it outside the inventory lock.
        snapshot.putArray("hotbar").apply {
            for(target in SlotSwapContainerAction.SwapTargets.entries) addObject().apply { put("target",target.name); container.getSlotSwap(target)?.let { put("slot",it) } }
        }
        return snapshot
    }
}
