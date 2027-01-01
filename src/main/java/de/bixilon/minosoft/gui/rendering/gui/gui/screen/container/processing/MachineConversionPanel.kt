/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachineConversionDirection
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

/** Source-independent direction control; only acknowledgements replace the displayed conversion. */
class MachineConversionPanel(gui: GUIRenderer,container: MachineContainer) : Element(gui) {
    private val button=ButtonElement(gui,"Conversion: waiting",disabled=true){container.cycleConversion()}.also {it.parent=this;it.size=Vec2f(144f,18f)}
    init {size=Vec2f(144f,18f)}
    fun update(direction: MachineConversionDirection?) {
        button.text=when(direction){MachineConversionDirection.FLUID_TO_CHEMICAL -> "Fluid to chemical";MachineConversionDirection.CHEMICAL_TO_FLUID -> "Chemical to fluid";null -> "Conversion: waiting"}
        button.disabled=direction==null;forceApply()
    }
    override fun forceSilentApply(){cacheUpToDate=false}
    override fun forceRender(offset: Vec2f,consumer: GuiVertexConsumer,options: GUIVertexOptions?){button.render(offset,consumer,options)}
    fun getAt(position: Vec2f): Pair<Element,Vec2f>? = if(position.x>=0f&&position.y>=0f&&position.x<button.size.x&&position.y<button.size.y)button to position else null
}
