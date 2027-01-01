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

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.row

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.gui.dragged.Dragged
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.ActionSetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.ChoiceSetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.KeySetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.RangeSetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.Setting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.ToggleSetting
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseActions
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseButtons
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.gui.rendering.gui.theme.ThemePainter

class ToggleRow(guiRenderer: GUIRenderer, setting: ToggleSetting, host: SettingRowHost) : SettingRow<ToggleSetting>(guiRenderer, setting, host) {

    override fun renderControl(offset: Vec2f, painter: ThemePainter, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val on = setting.value
        val start = offset + Vec2f(CONTROL_WIDTH - WIDTH, 1.0f)
        val size = Vec2f(WIDTH, CONTROL_HEIGHT - 2.0f)
        if (on) {
            painter.box(start, size, GuiTheme.ACCENT_TOP, GuiTheme.ACCENT_BOTTOM, GuiTheme.ACCENT, 1.0f)
        } else {
            painter.box(start, size, GuiTheme.CONTROL_BOTTOM, GuiTheme.TRACK, GuiTheme.BORDER, 1.0f)
        }
        val knob = start + Vec2f(if (on) WIDTH - KNOB - 2.0f else 2.0f, 2.0f)
        painter.fill(knob, Vec2f(KNOB, size.y - 4.0f), if (on) GuiTheme.TEXT else GuiTheme.TEXT_MUTED)
    }

    override fun activate() = setting.toggle()
    override fun move(steps: Int) {
        if (setting.value != steps > 0) setting.toggle()
    }

    private companion object {
        const val WIDTH = 28.0f
        const val KNOB = 11.0f
    }
}

class RangeRow(guiRenderer: GUIRenderer, setting: RangeSetting, private val host: SettingRowHost) : SettingRow<RangeSetting>(guiRenderer, setting, host) {

    override fun renderControl(offset: Vec2f, painter: ThemePainter, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val track = offset + Vec2f(0.0f, CONTROL_HEIGHT / 2 - 2.0f)
        val handle = setting.fraction * (TRACK_WIDTH - HANDLE_WIDTH)
        painter.fill(track, Vec2f(TRACK_WIDTH, 4.0f), GuiTheme.TRACK)
        painter.fill(track, Vec2f(handle, 4.0f), GuiTheme.ACCENT)
        painter.box(offset + Vec2f(handle, 1.0f), Vec2f(HANDLE_WIDTH, CONTROL_HEIGHT - 2.0f), GuiTheme.CONTROL_TOP, GuiTheme.CONTROL_BOTTOM, GuiTheme.BORDER.mix(GuiTheme.ACCENT, light.level), 1.0f)
        renderText(setting.value, offset, TRACK_WIDTH, CONTROL_WIDTH - TRACK_WIDTH, consumer, options)
    }

    override fun activate() = Unit
    override fun move(steps: Int) = setting.move(steps)

    private fun set(x: Float) {
        setting.fraction = (x - HANDLE_WIDTH / 2) / (TRACK_WIDTH - HANDLE_WIDTH)
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        val x = position.x - (size.x - CONTROL_WIDTH - PADDING)
        if (button != MouseButtons.LEFT || action != MouseActions.PRESS) return super.onMouseAction(position, button, action, count)
        if (x < 0.0f || x > TRACK_WIDTH) return true
        set(x)
        refresh()
        Drag(guiRenderer.currentMousePosition.x - x).show()
        return true
    }

    /** Keeps following the pointer when it leaves the row. */
    private inner class Drag(private val origin: Float) : Dragged(guiRenderer) {
        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = Unit
        override fun forceSilentApply() = Unit

        override fun onDragMove(position: Vec2f, target: Element?) {
            set(position.x - origin)
            refresh()
        }

        override fun onDragMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int, target: Element?) {
            if (button != MouseButtons.LEFT || action != MouseActions.RELEASE) return
            close()
            host.onChange()
        }
    }

    private companion object {
        const val TRACK_WIDTH = CONTROL_WIDTH - 36.0f
        const val HANDLE_WIDTH = 6.0f
    }
}

class ChoiceRow(guiRenderer: GUIRenderer, setting: ChoiceSetting<*>, host: SettingRowHost) : SettingRow<ChoiceSetting<*>>(guiRenderer, setting, host) {

    override fun renderControl(offset: Vec2f, painter: ThemePainter, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        painter.box(offset, Vec2f(CONTROL_WIDTH, CONTROL_HEIGHT), GuiTheme.CONTROL_TOP, GuiTheme.CONTROL_BOTTOM, GuiTheme.BORDER.mix(GuiTheme.ACCENT, light.level), 1.0f)
        renderText("<", offset, 0.0f, ARROW_WIDTH, consumer, options, TextColor.ACCENT)
        renderText(setting.value, offset, ARROW_WIDTH, CONTROL_WIDTH - 2 * ARROW_WIDTH, consumer, options)
        renderText(">", offset, CONTROL_WIDTH - ARROW_WIDTH, ARROW_WIDTH, consumer, options, TextColor.ACCENT)
    }

    override fun activate() = setting.move(1)
    override fun press(x: Float) = setting.move(if (x < CONTROL_WIDTH / 2) -1 else 1)
    override fun move(steps: Int) = setting.move(steps)

    private companion object {
        const val ARROW_WIDTH = 16.0f
    }
}

class KeyRow(guiRenderer: GUIRenderer, setting: KeySetting, private val host: SettingRowHost) : SettingRow<KeySetting>(guiRenderer, setting, host) {

    override fun renderControl(offset: Vec2f, painter: ThemePainter, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val capturing = host.isCapturing(this)
        val conflict = !capturing && host.hasConflict(this)
        val border = when {
            capturing -> GuiTheme.ACCENT
            conflict -> GuiTheme.DANGER
            else -> GuiTheme.BORDER.mix(GuiTheme.ACCENT, light.level)
        }
        painter.box(offset, Vec2f(CONTROL_WIDTH, CONTROL_HEIGHT), GuiTheme.CONTROL_TOP, GuiTheme.CONTROL_BOTTOM, border, 1.0f)
        val text = if (capturing) Setting.text("key.press") ?: "..." else setting.value
        renderText(text, offset, 0.0f, CONTROL_WIDTH, consumer, options, if (capturing) TextColor.ACCENT else if (conflict) TextColor.DANGER else TextColor.NORMAL)
    }

    override fun activate() = host.capture(this)
}

class ActionRow(guiRenderer: GUIRenderer, setting: ActionSetting, host: SettingRowHost) : SettingRow<ActionSetting>(guiRenderer, setting, host) {

    override fun renderControl(offset: Vec2f, painter: ThemePainter, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val start = offset + Vec2f(CONTROL_WIDTH - WIDTH, 0.0f)
        painter.box(start, Vec2f(WIDTH, CONTROL_HEIGHT), GuiTheme.CONTROL_TOP, GuiTheme.CONTROL_BOTTOM, GuiTheme.BORDER.mix(GuiTheme.ACCENT, light.level), 1.0f)
        renderText(">", start, 0.0f, WIDTH, consumer, options, TextColor.ACCENT)
    }

    override fun activate() = setting.action()

    private companion object {
        const val WIDTH = 28.0f
    }
}
