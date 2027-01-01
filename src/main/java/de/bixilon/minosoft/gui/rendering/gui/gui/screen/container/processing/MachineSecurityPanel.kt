/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

/** Native access controls display accepted local mode; remote policy and permission stay authoritative. */
class MachineSecurityPanel(gui: GUIRenderer, private val container: MachineContainer) : Element(gui) {
    private val owner = TextElement(gui,"Owner: waiting",background = null).also { it.parent = this }
    private val effective = TextElement(gui,"Effective: waiting",background = null).also { it.parent = this }
    private val next = ButtonElement(gui,"Access: waiting",disabled = true) { container.cycleSecurity() }.also { it.parent = this }
    private val previous = ButtonElement(gui,"Previous",disabled = true) { container.cycleSecurity(reverse = true) }.also { it.parent = this }
    init { size = Vec2f(144f,88f);next.size = Vec2f(144f,18f);previous.size = Vec2f(80f,18f) }
    fun update() {
        val state = container.machineState.snapshot.security
        val name = state?.ownerName?.takeIf { it.isNotEmpty() } ?: if(state?.owner == null) "unowned" else "unknown"
        owner.text = "Owner: " + if(name.length <= 16) name else name.take(15) + "…"
        next.text = state?.let { "Local: " + it.mode.name.lowercase() } ?: "Access: waiting"
        effective.text = when {
            state?.protectionEnabled == false -> "Protection: off"
            state?.policyOverridden == true -> "Owner policy: " + requireNotNull(state.effectiveMode).name.lowercase()
            else -> state?.effectiveMode?.let { "Effective: " + it.name.lowercase() } ?: "Effective: waiting"
        }
        val enabled = state?.canConfigure(container.session.player.uuid) == true
        next.disabled = !enabled;previous.disabled = !enabled
        forceApply()
    }
    override fun forceSilentApply() { cacheUpToDate = false }
    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        owner.render(offset,consumer,options);next.render(offset+Vec2f(0f,22f),consumer,options);previous.render(offset+Vec2f(0f,46f),consumer,options);effective.render(offset+Vec2f(0f,70f),consumer,options)
    }
    fun getAt(position: Vec2f): Pair<Element,Vec2f>? {
        fun hit(element: Element,y: Float): Pair<Element,Vec2f>? {
            val local = position - Vec2f(0f,y)
            return if(local.x >= 0f && local.y >= 0f && local.x < element.size.x && local.y < element.size.y) element to local else null
        }
        return hit(next,22f) ?: hit(previous,46f)
    }
}
