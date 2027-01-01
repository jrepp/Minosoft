/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonStyles
import de.bixilon.minosoft.gui.rendering.gui.elements.scroll.ClippedScrollPanelElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.gui.AbstractLayout
import de.bixilon.minosoft.gui.rendering.gui.gui.elements.input.TextInputElement
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.Screen
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.ActionSetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.ChoiceSetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.KeySetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.RangeSetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.Setting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.SettingsSection
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.SettingsTab
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.ToggleSetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.row.ActionRow
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.row.ChoiceRow
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.row.HeadingRow
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.row.KeyRow
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.row.RangeRow
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.row.SettingRow
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.row.SettingRowHost
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.row.ToggleRow
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseActions
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseButtons
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.gui.rendering.gui.theme.ThemePainter
import de.bixilon.minosoft.gui.rendering.renderer.drawable.AsyncDrawable
import de.bixilon.minosoft.gui.rendering.system.window.KeyChangeTypes

/**
 * Everything one can set while playing: tabs on the left, a search for all of them on top.
 * Typing always searches; enter and the arrow keys change the setting that was reached with tab or the pointer.
 */
class SettingsScreen(
    guiRenderer: GUIRenderer,
    initial: String = GameSettings.VIDEO,
) : Screen(guiRenderer), AbstractLayout<Element>, AsyncDrawable, SettingRowHost {
    override val hidesHud get() = true
    private val tabs = GameSettings.create(context) + ModSettings.create(guiRenderer)
    private val keys = tabs.flatMap { it.sections }.flatMap { it.settings }.filterIsInstance<KeySetting>()
    private var tab = tabs.firstOrNull { it.id == initial } ?: tabs.first()

    private val title = TextElement(guiRenderer, Setting.text("title") ?: "", background = null, properties = TextRenderProperties(scale = 2.0f))
    private val hint = TextElement(guiRenderer, Setting.text("search") ?: "", background = null, properties = MUTED)
    private val info = TextElement(guiRenderer, "", background = null, properties = MUTED)
    private val search = TextInputElement(guiRenderer, maxLength = 64, background = null, cutAtSize = true)
    private val tabButtons = mutableMapOf<SettingsTab, ButtonElement>()
    private val back = ButtonElement(guiRenderer, Setting.text("back") ?: "", style = ButtonStyles.PRIMARY) { guiRenderer.gui.pop() }
    private val reset = ButtonElement(guiRenderer, Setting.text("reset") ?: "", style = ButtonStyles.DANGER) { reset() }
    private val rows = ClippedScrollPanelElement(guiRenderer, Vec2f(1.0f, 1.0f), spacing = 0.0f)
    private var settingRows: List<SettingRow<*>> = emptyList()
    private var placed: List<Placed> = emptyList()
    private var panelStart = Vec2f.EMPTY
    private var panelSize = Vec2f.EMPTY
    private var searchStart = Vec2f.EMPTY
    private var pointer: Vec2f? = null

    private var capturing: KeyRow? = null
    /** The key that was just bound is still held. Until it is released it must not do anything else. */
    private var captured = false
    private var released = false

    override var activeElement: Element? = null
    override var activeDragElement: Element? = null

    init {
        search.parent = this
        search.onChangeCallback = { showRows() }
        for (element in listOf(back, reset, rows)) element.parent = this
        showTabs()
        showRows()
    }

    private fun showTabs() {
        tabButtons.clear()
        for (tab in tabs) {
            val style = if (tab === this.tab && search.value.isBlank()) ButtonStyles.PRIMARY else ButtonStyles.NORMAL
            tabButtons[tab] = ButtonElement(guiRenderer, tab.name, style = style) { open(tab) }.apply { parent = this@SettingsScreen }
        }
        activeElement = null
        forceSilentApply()
    }

    private fun open(tab: SettingsTab) {
        this.tab = tab
        if (search.value.isEmpty()) showRows() else search.value = "" // shows them as well
        rows.scroll.scrollTo(0.0f)
    }

    private fun showRows() {
        capturing = null
        val query = search.value
        val sections = if (query.isBlank()) tab.sections else SettingsTab.search(tabs, query)
        val elements = mutableListOf<Element>()
        val rows = mutableListOf<SettingRow<*>>()
        for (section in sections) {
            elements += HeadingRow(guiRenderer, section.name, GuiTheme.ACCENT)
            for (setting in section.settings) rows += row(setting).also { elements += it }
        }
        if (elements.isEmpty()) elements += HeadingRow(guiRenderer, Setting.text("nothing") ?: "", GuiTheme.TEXT_MUTED)
        settingRows = rows
        this.rows.setRows(elements)
        showTabs()
    }

    private fun row(setting: Setting): SettingRow<*> = when (setting) {
        is ToggleSetting -> ToggleRow(guiRenderer, setting, this)
        is RangeSetting -> RangeRow(guiRenderer, setting, this)
        is ChoiceSetting<*> -> ChoiceRow(guiRenderer, setting, this)
        is KeySetting -> KeyRow(guiRenderer, setting, this)
        is ActionSetting -> ActionRow(guiRenderer, setting, this)
    }

    /** Only what is visible: a tab, or what was searched for */
    private fun reset() {
        for (row in settingRows) row.setting.reset()
        onChange()
    }

    override fun onHover(setting: Setting?) {
        info.text = setting?.info ?: ""
        cacheUpToDate = false
    }

    override fun onChange() {
        for (row in settingRows) row.refresh()
        cacheUpToDate = false
    }

    override fun isCapturing(row: KeyRow) = capturing === row
    override fun hasConflict(row: KeyRow) = keys.any { row.setting.conflicts(it) }

    override fun capture(row: KeyRow) {
        capturing = row
        canPop = false // escape stops waiting for a key and must not close the screen as well
        onChange()
    }

    private fun capture(key: KeyCodes?) {
        val row = capturing ?: return
        when (key) {
            null, KeyCodes.KEY_ESCAPE -> Unit
            KeyCodes.KEY_DELETE -> row.setting.unbind()
            else -> row.setting.bind(key)
        }
        capturing = null
        captured = true
        onChange()
    }

    override fun forceSilentApply() {
        super.forceSilentApply()
        panelSize = Vec2f(minOf(MAX_WIDTH, size.x - 2 * MARGIN), minOf(MAX_HEIGHT, size.y - 2 * MARGIN))
        panelStart = (size - panelSize) / 2.0f
        val contentX = PADDING + TAB_WIDTH + PADDING
        val contentWidth = panelSize.x - contentX - PADDING
        val bottom = panelSize.y - PADDING - BUTTON_HEIGHT

        searchStart = Vec2f(panelSize.x - PADDING - SEARCH_WIDTH, PADDING)
        search.prefMaxSize = Vec2f(SEARCH_WIDTH - 2 * SEARCH_PADDING, SEARCH_HEIGHT)
        info.prefMaxSize = Vec2f(contentWidth, INFO_HEIGHT)
        rows.size = Vec2f(contentWidth, bottom - INFO_HEIGHT - HEADER_HEIGHT)
        rows.forceSilentApply()

        val placed = mutableListOf<Placed>()
        fun place(element: Element, x: Float, y: Float, width: Float) {
            element.size = Vec2f(width, BUTTON_HEIGHT)
            placed += Placed(element, panelStart + Vec2f(x, y))
        }
        for ((index, button) in tabButtons.values.withIndex()) place(button, PADDING, HEADER_HEIGHT + index * (BUTTON_HEIGHT + TAB_SPACING), TAB_WIDTH)
        place(back, PADDING, bottom, TAB_WIDTH)
        place(reset, panelSize.x - PADDING - RESET_WIDTH, bottom, RESET_WIDTH)
        placed += Placed(rows, panelStart + Vec2f(contentX, HEADER_HEIGHT))
        this.placed = placed
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        val painter = ThemePainter(consumer, options)
        val start = offset + panelStart
        painter.box(start, panelSize, GuiTheme.PANEL_TOP, GuiTheme.PANEL_BOTTOM, GuiTheme.BORDER, 3.0f)
        pointer?.let { painter.pool(start, panelSize, offset + it) }
        title.render(start + Vec2f(PADDING, PADDING), consumer, options)

        painter.box(start + searchStart, Vec2f(SEARCH_WIDTH, SEARCH_HEIGHT), GuiTheme.CONTROL_BOTTOM, GuiTheme.TRACK, GuiTheme.BORDER, 1.0f)
        val text = start + searchStart + Vec2f(SEARCH_PADDING, (SEARCH_HEIGHT - hint.size.y) / 2)
        if (search.value.isEmpty()) hint.render(text + Vec2f(3.0f, 0.0f), consumer, options)
        search.render(text, consumer, options)

        for ((element, position) in placed) element.render(offset + position, consumer, options)
        renderScrollbar(start, painter)
        info.render(start + Vec2f(2 * PADDING + TAB_WIDTH + SettingRow.PADDING, panelSize.y - PADDING - BUTTON_HEIGHT - INFO_HEIGHT + 3.0f), consumer, options)
    }

    private fun renderScrollbar(start: Vec2f, painter: ThemePainter) {
        val hidden = rows.scroll.maximumOffset
        if (hidden <= 0.0f) return
        val height = rows.size.y
        val bar = maxOf(height * height / (height + hidden), SCROLLBAR_MINIMUM)
        val top = start + Vec2f(panelSize.x - PADDING + 3.0f, HEADER_HEIGHT)
        painter.fill(top, Vec2f(SCROLLBAR_WIDTH, height), GuiTheme.TRACK)
        painter.fill(top + Vec2f(0.0f, (height - bar) * rows.scroll.offset / hidden), Vec2f(SCROLLBAR_WIDTH, bar), GuiTheme.TEXT_MUTED)
    }

    override fun drawAsync() {
        for ((element, _) in placed) if (element is AsyncDrawable) element.drawAsync()
        for (row in settingRows) row.drawAsync()
    }

    override fun tick() {
        super.tick()
        if (released) {
            captured = false
            released = false
            canPop = true
        }
        search.tick()
        rows.tick()
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        for ((element, start) in placed) {
            val inner = position - start
            if (inner.x < 0.0f || inner.y < 0.0f || inner.x >= element.size.x || inner.y >= element.size.y) continue
            return element to inner
        }
        return null
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        pointer = position
        super<AbstractLayout>.onMouseEnter(position, absolute)
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        pointer = position
        cacheUpToDate = false
        super<AbstractLayout>.onMouseMove(position, absolute)
        return true
    }

    override fun onMouseLeave(): Boolean {
        pointer = null
        super<AbstractLayout>.onMouseLeave()
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (capturing != null) {
            if (action == MouseActions.PRESS) capture(KeyCodes.VALUES.firstOrNull { MouseButtons[it] == button })
            return true
        }
        if (release(action == MouseActions.RELEASE)) return true
        super<AbstractLayout>.onMouseAction(position, button, action, count)
        return true
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        super<AbstractLayout>.onScroll(position, scrollOffset)
        return true
    }

    override fun onCharPress(char: Int): Boolean {
        if (capturing != null || captured) return true
        return search.onCharPress(char)
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (capturing != null) {
            if (type == KeyChangeTypes.PRESS) capture(key)
            return true
        }
        if (release(type == KeyChangeTypes.RELEASE) || type == KeyChangeTypes.RELEASE) return true
        val row = rows.activeElement as? SettingRow<*>
        when (key) {
            KeyCodes.KEY_TAB -> rows.focusNext()
            KeyCodes.KEY_PAGE_UP -> turn(-1)
            KeyCodes.KEY_PAGE_DOWN -> turn(1)
            KeyCodes.KEY_ENTER, KeyCodes.KEY_KP_ENTER -> row?.submit()
            KeyCodes.KEY_LEFT -> if (row != null) move(row, -1) else search.onKey(key, type)
            KeyCodes.KEY_RIGHT -> if (row != null) move(row, 1) else search.onKey(key, type)
            else -> search.onKey(key, type)
        }
        return true
    }

    private fun release(up: Boolean): Boolean {
        if (!captured) return false
        if (up) released = true // the binding for escape comes after this, so stay locked until the next tick
        return true
    }

    private fun move(row: SettingRow<*>, steps: Int) {
        row.move(steps)
        onChange()
    }

    private fun turn(steps: Int) = open(tabs[(tabs.indexOf(tab) + steps).mod(tabs.size)])

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
    }

    override fun onOpen() {
        super.onOpen()
        onChange()
    }

    override fun onHide() {
        super.onHide()
        rows.onHide()
        activeElement = null
    }

    override fun onClose() {
        super.onClose()
        rows.onClose()
        for (button in tabButtons.values) button.onClose()
        context.window.resetCursor()
    }

    private data class Placed(val element: Element, val offset: Vec2f)

    private companion object {
        const val MARGIN = 10.0f
        const val PADDING = 10.0f
        const val MAX_WIDTH = 460.0f
        const val MAX_HEIGHT = 320.0f
        const val HEADER_HEIGHT = 34.0f
        const val TAB_WIDTH = 84.0f
        const val TAB_SPACING = 4.0f
        const val BUTTON_HEIGHT = 18.0f
        const val RESET_WIDTH = 110.0f
        const val SEARCH_WIDTH = 150.0f
        const val SEARCH_HEIGHT = 16.0f
        const val SEARCH_PADDING = 5.0f
        const val INFO_HEIGHT = 16.0f
        val MUTED = TextRenderProperties(fallbackColor = GuiTheme.TEXT_MUTED)
        const val SCROLLBAR_WIDTH = 2.0f
        const val SCROLLBAR_MINIMUM = 12.0f
    }
}
