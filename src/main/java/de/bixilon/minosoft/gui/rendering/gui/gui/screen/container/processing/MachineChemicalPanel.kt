/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.machine.MachineChemicalState
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.gauge.GaugeElement
import de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import java.math.BigInteger

/** Domain-neutral chemical quantities; no source packet IDs, fluid assumptions or conversion. */
class MachineChemicalPanel(gui: GUIRenderer) : Element(gui) {
    private data class Row(val name: TextElement,val amount: TextElement,val gauge: GaugeElement)
    private val rows=mutableListOf<Row>()
    private var states: List<MachineChemicalState> = emptyList()
    private val background=ColorElement(gui,Vec2f.EMPTY,RGBAColor(28,31,39,255)).also { it.parent=this }

    fun update(chemicals: List<MachineChemicalState>) {
        require(chemicals.size<=de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot.MAX_CHEMICALS)
        if(states==chemicals) return
        states=chemicals.toList()
        while(rows.size<states.size) {
            val index=rows.size
            rows+=Row(TextElement(guiRenderer,"",background=null),TextElement(guiRenderer,"",background=null),
                GaugeElement(guiRenderer,Vec2f(136f,4f),tooltip={ value,capacity ->
                    val state=states.getOrNull(index)
                    "${state?.domain}: ${state?.chemical ?: "Empty"} — $value / $capacity"
                })).also { it.name.parent=this; it.amount.parent=this; it.gauge.parent=this }
        }
        for((index,state) in states.withIndex()) {
            val row=rows[index]
            val name=state.chemical?.path?.replace('_',' ') ?: "${state.domain.path.replace('_',' ')}: Empty"
            row.name.text=if(name.length>22) name.take(21)+"…" else name
            row.amount.text="${MachineQuantityLabels.format(BigInteger.valueOf(state.amount))} / ${MachineQuantityLabels.format(BigInteger.valueOf(state.capacity))}"
            row.gauge.maximum=BigInteger.valueOf(state.capacity)
            row.gauge.value=BigInteger.valueOf(state.amount)
        }
        _size=if(states.isEmpty()) Vec2f.EMPTY else Vec2f(144f,states.size*30f+8f)
        background.size=size
        forceApply()
    }

    override fun forceSilentApply() { cacheUpToDate=false }
    override fun forceRender(offset: Vec2f,consumer: GuiVertexConsumer,options: GUIVertexOptions?) {
        if(states.isEmpty()) return
        background.render(offset,consumer,options)
        for(index in states.indices) {
            val row=rows[index]; val origin=offset+Vec2f(4f,4f+index*30f)
            row.name.render(origin,consumer,options)
            row.amount.render(origin+Vec2f(0f,10f),consumer,options)
            row.gauge.render(origin+Vec2f(0f,22f),consumer,options)
        }
    }

    fun getAt(position: Vec2f): Pair<Element,Vec2f>? {
        if(position.x !in 0f..size.x || position.y !in 0f..size.y) return null
        for(index in states.indices) {
            val local=position-Vec2f(4f,26f+index*30f)
            if(local.x in 0f..136f && local.y in 0f..4f) return rows[index].gauge to local
        }
        return this to position
    }
    override fun onClose() { rows.forEach { it.gauge.onClose() }; super.onClose() }
}
