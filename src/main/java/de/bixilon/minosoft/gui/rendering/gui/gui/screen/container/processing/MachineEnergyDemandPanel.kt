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
import de.bixilon.minosoft.gui.rendering.gui.gui.elements.input.TextInputElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import java.math.BigDecimal
import java.math.BigInteger

/** A native demand editor whose acknowledged label stays separate from the input draft. */
class MachineEnergyDemandPanel(gui: GUIRenderer, private val container: MachineContainer) : Element(gui) {
    private val label = TextElement(gui, "Demand: waiting", background = null).also { it.parent = this }
    private val input = TextInputElement(gui, maxLength = 48, parent = this,
        properties = de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties.DEFAULT.copy(scale = .7f, allowNewLine = false)).also {
        it.prefSize = Vec2f(100f, 16f); it.prefMaxSize = Vec2f(100f, 16f); it.forceApply()
    }
    private fun parsed(): BigInteger? = container.machineState.snapshot.let { it.energyDemand?.parse(input.value, it.energyDecimalPlaces) }
    private val apply = ButtonElement(gui, "Set", disabled = true) { parsed()?.let(container::setEnergyDemand) }.also { it.parent = this; it.size = Vec2f(40f, 16f) }
    private var acknowledged: BigInteger? = null
    init {
        size = Vec2f(144f, 32f)
        input.onChangeCallback = { buttons(); forceApply() }
    }
    private fun buttons() {
        input.editable = container.machineState.snapshot.energyDemand != null
        apply.disabled = parsed() == null
    }
    fun update() {
        val state = container.machineState.snapshot
        val demand = state.energyDemand
        if (acknowledged != demand?.value) {
            acknowledged = demand?.value
            input.value = demand?.let { BigDecimal(it.value, state.energyDecimalPlaces).toPlainString() }.orEmpty()
        }
        label.text = demand?.let { "Demand: ${MachineQuantityLabels.format(it.value, state.energyDecimalPlaces)} ${state.energyUnit?.path.orEmpty()}/t" } ?: "Demand: waiting"
        buttons(); forceApply()
    }
    override fun tick() { input.tick() }
    override fun forceSilentApply() { cacheUpToDate = false }
    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        label.render(offset, consumer, options)
        input.render(offset + Vec2f(0f, 14f), consumer, options)
        apply.render(offset + Vec2f(104f, 14f), consumer, options)
    }
    fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        for ((element, x) in listOf(input to 0f, apply to 104f)) {
            val local = position - Vec2f(x, 14f)
            if (local.x >= 0f && local.y >= 0f && local.x < element.size.x && local.y < element.size.y) return element to local
        }
        return null
    }
    override fun onClose() { input.onClose(); super.onClose() }
}
