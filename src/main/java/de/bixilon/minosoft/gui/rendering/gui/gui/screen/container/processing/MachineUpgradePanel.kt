/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachineUpgradeEntry
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasArea
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.gauge.GaugeElement
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.items.ContainerItemsElement
import de.bixilon.minosoft.gui.rendering.gui.elements.primitive.BoxElement
import de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap

/** Optional native upgrade panel. Counts, commands and real slot identities come from the common contract. */
class MachineUpgradePanel(gui: GUIRenderer, private val container: MachineContainer) : Element(gui) {
    private val control = requireNotNull(container.upgradeControl)
    private val open = ButtonElement(gui, "Upgrades") { control.open(container); update() }.also { it.parent = this }
    private val heading = TextElement(gui, "Upgrades", background = null).also { it.parent = this }
    private val background = BoxElement(gui, Vec2f(112f, 70f)).also { it.parent = this }
    private val border = BoxElement.field(gui, Vec2f(18f)).also { it.parent = this }
    private val interior = ColorElement(gui, Vec2f(16f), RGBAColor(18, 22, 30, 255)).also { it.parent = this }
    private val progress = GaugeElement(gui, Vec2f(36f, 6f)).also { it.parent = this }
    private val slots = Int2ObjectOpenHashMap<AtlasArea>().apply {
        put(control.inputSlot, AtlasArea(Vec2f(8f, 28f), Vec2f(24f, 44f)))
        put(control.outputSlot, AtlasArea(Vec2f(84f, 28f), Vec2f(100f, 44f)))
    }
    private val items = ContainerItemsElement(gui, container, slots).also { it.parent = this }
    private data class Row(val entry: MachineUpgradeEntry, val label: TextElement, val one: ButtonElement, val all: ButtonElement)
    private var rows: List<Row> = emptyList()
    private var page = 0
    private val previous = ButtonElement(gui, "Previous") { page--; revision = -1L; update() }.also { it.parent = this }
    private val next = ButtonElement(gui, "Next") { page++; revision = -1L; update() }.also { it.parent = this }
    private var revision = -1L
    private var waiting = false

    init { _size = open.size }

    fun update(): Boolean {
        val state = container.machineState.snapshot
        val pending = control.pending(container)
        if (revision == state.revision && waiting == pending) return false
        revision = state.revision
        waiting = pending
        val upgrades = state.upgrades
        if (upgrades == null) {
            open.disabled = pending
            open.text = if (pending) "Waiting..." else "Upgrades"
            _size = open.size
            return true
        }
        page = page.coerceIn(0, (upgrades.entries.size - 1) / 4)
        val visible = upgrades.entries.drop(page * 4).take(4)
        if (rows.map { it.entry } != visible) {
            for (row in rows) { row.one.onClose(); row.all.onClose() }
            rows = visible.map { entry ->
                Row(entry, TextElement(guiRenderer, "${entry.id.path.replace('_', ' ')} ${entry.installed}/${entry.maximum}", background = null).also { it.parent = this },
                ButtonElement(guiRenderer, "Remove 1", disabled = entry.installed == 0) { control.remove(container, entry.id, false) }.also { it.parent = this },
                ButtonElement(guiRenderer, "All", disabled = entry.installed == 0) { control.remove(container, entry.id, true) }.also { it.parent = this })
            }
        }
        previous.disabled = page == 0
        next.disabled = (page + 1) * 4 >= upgrades.entries.size
        progress.maximum = upgrades.progress.capacity
        progress.value = upgrades.progress.value
        background.size = Vec2f(112f, 70f + rows.size * 36f + if (upgrades.entries.size > 4) 24f else 0f)
        _size = background.size
        forceApply()
        return true
    }

    override fun forceSilentApply() { cacheUpToDate = false }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (container.machineState.snapshot.upgrades == null) { open.render(offset, consumer, options); return }
        background.render(offset, consumer, options)
        heading.render(offset + Vec2f(8f, 6f), consumer, options)
        for (area in slots.values) {
            border.render(offset + area.start - Vec2f(1f), consumer, options)
            interior.render(offset + area.start, consumer, options)
        }
        items.render(offset, consumer, options)
        progress.render(offset + Vec2f(40f, 33f), consumer, options)
        if (container.machineState.snapshot.upgrades!!.entries.size > 4) {
            previous.render(offset + Vec2f(8f, 70f + rows.size * 36f), consumer, options)
            next.render(offset + Vec2f(74f, 70f + rows.size * 36f), consumer, options)
        }
        rows.forEachIndexed { index, row ->
            val start = offset + Vec2f(8f, 56f + 36f * index)
            row.label.render(start, consumer, options)
            row.one.render(start + Vec2f(0f, 12f), consumer, options)
            row.all.render(start + Vec2f(66f, 12f), consumer, options)
        }
    }

    fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        fun hit(element: Element, origin: Vec2f): Pair<Element, Vec2f>? {
            val local = position - origin
            return if (local.x >= 0f && local.y >= 0f && local.x < element.size.x && local.y < element.size.y) element to local else null
        }
        if (container.machineState.snapshot.upgrades == null) return hit(open, Vec2f.EMPTY)
        if (items.getAt(position) != null) return items to position
        hit(progress, Vec2f(40f, 33f))?.let { return it }
        if (container.machineState.snapshot.upgrades!!.entries.size > 4) {
            hit(previous, Vec2f(8f, 70f + rows.size * 36f))?.let { return it }
            hit(next, Vec2f(74f, 70f + rows.size * 36f))?.let { return it }
        }
        rows.forEachIndexed { index, row ->
            val start = Vec2f(8f, 68f + 36f * index)
            hit(row.one, start)?.let { return it }
            hit(row.all, start + Vec2f(66f, 0f))?.let { return it }
        }
        return null
    }

    override fun onClose() {
        progress.onClose()
        items.onClose()
        for (row in rows) { row.one.onClose(); row.all.onClose() }
        super.onClose()
    }
}
