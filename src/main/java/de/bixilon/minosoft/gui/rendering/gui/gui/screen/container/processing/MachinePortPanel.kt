/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachinePortAction
import de.bixilon.minosoft.data.container.machine.MachinePortConfiguration
import de.bixilon.minosoft.data.container.machine.MachinePortMode
import de.bixilon.minosoft.data.container.machine.MachinePortSide
import de.bixilon.minosoft.data.container.machine.MachinePortRole
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

/** Relative port names and replicated modes; all requests go through the owning container. */
class MachinePortPanel(gui: GUIRenderer, private val container: MachineContainer) : Element(gui) {
    private data class Button(val element: ButtonElement, val offset: Vec2f)
    private val background = ColorElement(gui, Vec2f(144f, 110f), RGBAColor(28,31,39,255)).also { it.parent = this }
    private val heading = TextElement(gui, "Ports: waiting", background = null).also { it.parent = this }
    private var available: List<MachinePortConfiguration> = emptyList()
    private var selectedDomain: ResourceLocation? = null
    private val selector = ButtonElement(gui, ">") {
        if(available.size > 1) {
            val index = available.indexOfFirst { it.domain == selectedDomain }
            selectedDomain = available[(index + 1) % available.size].domain
            poll()
        }
    }.also { it.parent = this; it.size = Vec2f(24f,10f) }
    private val buttons = MachinePortSide.entries.flatMapIndexed { index, side ->
        listOf(Triple(MachinePortAction.NEXT, 0f, 108f), Triple(MachinePortAction.PREVIOUS, 110f, 16f), Triple(MachinePortAction.DISABLE, 128f, 16f)).map { (action, x, width) ->
            val label = when (action) { MachinePortAction.NEXT -> side.name.lowercase(); MachinePortAction.PREVIOUS -> "<"; MachinePortAction.DISABLE -> "x" }
            Button(ButtonElement(gui, label, disabled = true) { selectedDomain?.let { domain -> container.portControl?.configure(container, domain, side, action) } }.also {
                it.parent = this
                it.size = Vec2f(width,16f)
            }, Vec2f(x, 12f + index * 16f))
        }
    }
    private var ejectionValue: Boolean? = null
    val panelHeight: Float get() = if(ejectionValue != null) 128f else 110f
    private val ejectionButton = ButtonElement(gui, "Auto output: waiting", disabled = true) {
        selectedDomain?.let { container.portControl?.toggleEjection(container,it) }
    }.also { it.parent = this;it.size = Vec2f(144f,18f) }
    private var previous: MachinePortConfiguration? = null
    private var initialized = false

    fun poll(): Boolean {
        if (container.portControl == null) return false
        container.portControl.open(container)
        val next = container.portControl.configurations(container)
        require(next.size <= 8 && next.map { it.domain }.distinct().size == next.size)
        val domainsChanged = next.map { it.domain } != available.map { it.domain }
        available = next
        if(available.none { it.domain == selectedDomain }) selectedDomain = available.firstOrNull()?.domain
        val state = available.firstOrNull { it.domain == selectedDomain }
        val ejection = state?.let { container.portControl.ejection(container,it.domain) }
        if (initialized && ejection == ejectionValue && !domainsChanged && state?.domain == previous?.domain && state?.modes == previous?.modes && state?.roles == previous?.roles && state?.kind == previous?.kind && state?.configurableSides == previous?.configurableSides) return false
        ejectionValue = ejection
        background.size = Vec2f(144f,panelHeight)
        ejectionButton.text = "Auto output: " + if(ejection == true) "on" else "off"
        ejectionButton.disabled = ejection == null
        previous = state
        initialized = true
        val name = if(state != null && available.count { it.kind == state.kind } > 1) state.domain.path.replace('_',' ') else state?.kind?.name?.lowercase()
        heading.text = name?.take(12)?.replaceFirstChar(Char::uppercaseChar)?.plus(" ports") ?: "Ports: waiting"
        for ((index, side) in MachinePortSide.entries.withIndex()) {
            val label = if(state?.modes?.get(index) == MachinePortMode.DISABLED) "off" else when (state?.roles?.get(index)) {
                MachinePortRole.INPUT -> "input"
                MachinePortRole.PRIMARY_INPUT -> "input 1"
                MachinePortRole.SECONDARY_INPUT -> "input 2"
                MachinePortRole.OUTPUT -> "output"
                MachinePortRole.PRIMARY_OUTPUT -> "output 1"
                MachinePortRole.SECONDARY_OUTPUT -> "output 2"
                MachinePortRole.COMBINED -> "in/out"
                MachinePortRole.POWER_ITEM -> "power item"
                MachinePortRole.AUXILIARY -> "auxiliary"
                else -> when (state?.modes?.get(index)) {
                MachinePortMode.DISABLED -> "off"
                MachinePortMode.INPUT -> "input"
                MachinePortMode.OUTPUT -> "output"
                MachinePortMode.BIDIRECTIONAL -> "in/out"
                null -> "waiting"
                }
            }
            buttons[index * 3].element.text = "${side.name.lowercase()}: $label"
        }
        for ((index, button) in buttons.withIndex()) button.element.disabled = state == null || MachinePortSide.entries[index / 3] !in state.configurableSides
        forceApply()
        return true
    }

    override fun forceSilentApply() { cacheUpToDate = false }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (container.portControl == null) return
        background.render(offset, consumer, options)
        heading.render(offset + Vec2f(2f, 1f), consumer, options)
        if(available.size > 1) selector.render(offset + Vec2f(120f,0f),consumer,options)
        for (button in buttons) button.element.render(offset + button.offset, consumer, options)
        if(ejectionValue != null) ejectionButton.render(offset + Vec2f(0f,110f),consumer,options)
    }

    fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        if (container.portControl == null) return null
        if(available.size > 1) {
            val local = position - Vec2f(120f,0f)
            if(local.x >= 0f && local.y >= 0f && local.x < selector.size.x && local.y < selector.size.y) return selector to local
        }
        if(ejectionValue != null && position.x >= 0f && position.x < 144f && position.y >= 110f && position.y < 128f) return ejectionButton to position - Vec2f(0f,110f)
        for (button in buttons) {
            val local = position - button.offset
            if (local.x >= 0f && local.y >= 0f && local.x < button.element.size.x && local.y < button.element.size.y) return button.element to local
        }
        return null
    }
}
