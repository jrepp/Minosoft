/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.machine.ContainerTransferMode
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

/** Source-independent container transfer controls show only accepted state, without predicting requests. */
class MachineContainerTransferPanel(gui: GUIRenderer, container: MachineContainer) : Element(gui) {
    private val next = ButtonElement(gui, "Containers: waiting", disabled = true) { container.cycleContainerTransfer() }.also { it.parent = this }
    private val previous = ButtonElement(gui, "Previous", disabled = true) { container.cycleContainerTransfer(reverse = true) }.also { it.parent = this }
    init { size = Vec2f(144f, 44f); next.size = Vec2f(144f, 18f); previous.size = Vec2f(80f, 18f) }
    fun update(mode: ContainerTransferMode?) {
        next.text = when (mode) {
            ContainerTransferMode.BOTH -> "Both directions"
            ContainerTransferMode.FILL_CONTAINERS -> "Fill containers"
            ContainerTransferMode.EMPTY_CONTAINERS -> "Empty containers"
            null -> "Containers: waiting"
        }
        next.disabled = mode == null; previous.disabled = mode == null
        forceApply()
    }
    override fun forceSilentApply() { cacheUpToDate = false }
    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        next.render(offset, consumer, options); previous.render(offset + Vec2f(0f, 24f), consumer, options)
    }
    fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        if (position.x >= 0 && position.y >= 0 && position.x < next.size.x && position.y < next.size.y) return next to position
        val local = position - Vec2f(0f, 24f)
        return if (local.x >= 0 && local.y >= 0 && local.x < previous.size.x && local.y < previous.size.y) previous to local else null
    }
}
