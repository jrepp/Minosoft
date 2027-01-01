/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.machine.MachineTankState
import de.bixilon.minosoft.data.container.machine.MachineThermalState
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.gauge.GaugeElement
import de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import java.math.BigInteger

/** Native replicated fluid amounts and thermal readings; no source machine classes or electrical conversion. */
class MachineEnvironmentPanel(gui: GUIRenderer) : Element(gui) {
    private data class Tank(val name: TextElement, val amount: TextElement, val gauge: GaugeElement)
    private var target: de.bixilon.minosoft.data.container.machine.MachineResourceTarget? = null
    private var operating: Boolean? = null
    private var scanComplete: Boolean? = null
    private val scanText = TextElement(gui,"",background = null).also { it.parent = this }
    private val targetText = TextElement(gui,"",background = null).also { it.parent = this }
    private val activityText = TextElement(gui,"",background = null).also { it.parent = this }
    private fun selectionOffset() = fuelOffset() + if (fuel == null) 0f else 30f
    private val tanks = mutableListOf<Tank>()
    private var states: List<MachineTankState> = emptyList()
    private var fuel: de.bixilon.minosoft.data.container.machine.MachineGaugeState? = null
    private val fuelText = TextElement(gui,"",background = null).also { it.parent = this }
    private val fuelGauge = GaugeElement(gui,Vec2f(136f,4f),tooltip = { value,capacity -> "Fuel: $value / $capacity ticks" }).also { it.parent = this }
    private fun fuelOffset() = states.size * 30f + if (thermal == null) 0f else 34f
    private var thermal: MachineThermalState? = null
    private val background = ColorElement(gui,Vec2f.EMPTY,RGBAColor(28,31,39,255)).also { it.parent = this }
    private val readings = List(3) { TextElement(gui,"",background = null).also { it.parent = this } }

    fun update(fluids: List<MachineTankState>, heat: MachineThermalState?, fuel: de.bixilon.minosoft.data.container.machine.MachineGaugeState? = null, target: de.bixilon.minosoft.data.container.machine.MachineResourceTarget? = null, operating: Boolean? = null, scanComplete: Boolean? = null) {
        require(fluids.size <= de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot.MAX_TANKS)
        if (states == fluids && thermal == heat && this.fuel == fuel && this.target == target && this.operating == operating && this.scanComplete == scanComplete) return
        this.target = target; this.operating = operating; this.scanComplete = scanComplete
        scanText.text = scanComplete?.let { if (it) "Search: complete" else "Search: exploring" } ?: ""
        targetText.text = target?.let { "Target: ${it.resource?.path?.replace('_',' ') ?: "None"}" } ?: ""
        activityText.text = operating?.let { if (it) "Operating" else "Idle" } ?: ""
        this.fuel = fuel
        states = fluids.toList()
        thermal = heat
        while (tanks.size < states.size) {
            val index = tanks.size
            tanks += Tank(TextElement(guiRenderer,"",background = null),TextElement(guiRenderer,"",background = null),
                GaugeElement(guiRenderer,Vec2f(136f,4f),tooltip = { value,capacity -> "${states.getOrNull(index)?.fluid ?: "Empty"} — $value / $capacity mB" })).also {
                it.name.parent = this; it.amount.parent = this; it.gauge.parent = this
            }
        }
        for ((index,state) in states.withIndex()) {
            val row = tanks[index]
            row.name.text = (state.fluid?.path?.replace('_',' ') ?: "Empty").take(22)
            row.amount.text = "${state.amount} / ${state.capacity} mB"
            row.gauge.maximum = BigInteger.valueOf(state.capacity)
            row.gauge.value = BigInteger.valueOf(state.amount)
        }
        fun number(value: Double) = String.format(java.util.Locale.ROOT,"%.4g",value)
        if (heat != null) {
            readings[0].text = "Temp: ${number(heat.temperatureKelvin)} K"
            readings[1].text = "Transfer: ${number(heat.transferKelvinPerTick)} K/t"
            readings[2].text = "Env: ${number(heat.environmentKelvinPerTick)} K/t"
        }
        if (fuel != null) {
            fuelText.text = "Fuel: ${fuel.value} / ${fuel.capacity} ticks"
            fuelGauge.maximum = fuel.capacity; fuelGauge.value = fuel.value
        }
        _size = if (states.isEmpty() && heat == null && fuel == null && target == null && operating == null && scanComplete == null) Vec2f.EMPTY else Vec2f(144f, selectionOffset() + 8f + (if (target == null) 0f else 12f) + (if (operating == null) 0f else 12f) + (if (scanComplete == null) 0f else 12f))
        background.size = size
        forceApply()
    }

    override fun forceSilentApply() { cacheUpToDate = false }
    override fun forceRender(offset: Vec2f,consumer: GuiVertexConsumer,options: GUIVertexOptions?) {
        if (size == Vec2f.EMPTY) return
        background.render(offset,consumer,options)
        for (index in states.indices) {
            val row = tanks[index]; val origin = offset + Vec2f(4f,4f + index*30f)
            row.name.render(origin,consumer,options)
            row.amount.render(origin + Vec2f(0f,10f),consumer,options)
            row.gauge.render(origin + Vec2f(0f,22f),consumer,options)
        }
        if (fuel != null) {
            fuelText.render(offset + Vec2f(4f, fuelOffset() + 4f), consumer, options)
            fuelGauge.render(offset + Vec2f(4f, fuelOffset() + 22f), consumer, options)
        }
        if (target != null) targetText.render(offset + Vec2f(4f, selectionOffset() + 4f), consumer, options)
        if (operating != null) activityText.render(offset + Vec2f(4f, selectionOffset() + 4f + if (target == null) 0f else 12f), consumer, options)
        if (scanComplete != null) scanText.render(offset + Vec2f(4f, selectionOffset() + 4f + (if (target == null) 0f else 12f) + (if (operating == null) 0f else 12f)), consumer, options)
        if (thermal != null) for ((index,line) in readings.withIndex()) line.render(offset + Vec2f(4f,states.size*30f + 4f + index*11f),consumer,options)
    }

    fun getAt(position: Vec2f): Pair<Element,Vec2f>? {
        if (position.x !in 0f..size.x || position.y !in 0f..size.y || size == Vec2f.EMPTY) return null
        for (index in states.indices) {
            val local = position - Vec2f(4f,26f + index*30f)
            if (local.x in 0f..136f && local.y in 0f..4f) return tanks[index].gauge to local
        }
        val fuelLocal = position - Vec2f(4f, fuelOffset() + 22f)
        if (fuel != null && fuelLocal.x in 0f..136f && fuelLocal.y in 0f..4f) return fuelGauge to fuelLocal
        return this to position
    }
    override fun onClose() { fuelGauge.onClose(); tanks.forEach { it.gauge.onClose() }; super.onClose() }
}
