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

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.config.key.KeyActions
import de.bixilon.minosoft.config.key.KeyBinding
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.data.container.equipment.EquipmentSlots
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.elements.HorizontalAlignments
import de.bixilon.minosoft.gui.rendering.gui.elements.VerticalAlignments
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.modding.api.ui.UiCanvas
import de.bixilon.minosoft.modding.api.ui.UiPlacement
import de.bixilon.minosoft.modding.api.ui.UiView
import de.bixilon.minosoft.modding.api.input.ModKeys
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.PlaySessionStates
import java.nio.ByteBuffer
import java.util.Collections
import java.util.WeakHashMap

internal data class JetpackStatus(val worn: Boolean, val hover: Boolean, val ticks: Int, val capacity: Int) {
    val fraction: Float get() = ticks.toFloat() / capacity
    val seconds: String get() = "${ticks / TICKS_PER_SECOND}.${ticks % TICKS_PER_SECOND / 2} s"

    companion object {
        private const val TICKS_PER_SECOND = 20
        private const val VERSION = 1
        private const val SIZE = 10

        fun decode(payload: ByteArray): JetpackStatus {
            require(payload.size == SIZE) { "A jetpack status has $SIZE bytes, not ${payload.size}." }
            val buffer = ByteBuffer.wrap(payload)
            val version = buffer.get().toInt()
            require(version == VERSION) { "Unknown jetpack status version: $version" }
            val flags = buffer.get().toInt()
            require(flags in 0..3) { "Unknown jetpack status flags: $flags" }
            val ticks = buffer.getInt()
            val capacity = buffer.getInt()
            require(capacity > 0 && ticks in 0..capacity) { "Impossible jetpack fuel: $ticks of $capacity" }
            return JetpackStatus(flags and 1 != 0, flags and 2 != 0, ticks, capacity)
        }
    }
}

/** Fuel and mode of the worn jetpack. The server owns both; the key only asks it to switch. */
internal object ContentForgeJetpack {
    private val STATUS = ResourceLocation.of("forge_utilities:jetpack")
    private val HOVER = ResourceLocation.of("forge_utilities:jetpack_hover")
    private val states = Collections.synchronizedMap(WeakHashMap<PlaySession, JetpackStatus>())

    fun install(owner: String, scope: FabricRegistrationScope) {
        scope.own(FabricClientPayloadChannels.register(owner, STATUS) { states[it.session] = JetpackStatus.decode(it.copyPayload()) })
        scope.own(FabricClientPayloadChannels.announce(owner, STATUS))
        scope.own(FabricHudLayers.register(owner, STATUS, PLACEMENT) { session ->
            JetpackView({ states[session] }, { ModKeys.label(session, HOVER) }) { session.player.items.inventory[EquipmentSlots.CHEST] }
        })
        scope.own(ModKeys.register("Jetpack", HOVER, "Hover on or off", KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_H)), owner) { toggleHover() })
    }

    private fun toggleHover() {
        val sessions = synchronized(states) { states.filterValues(JetpackStatus::worn).keys.toList() }
        for (session in sessions) {
            if (session.state != PlaySessionStates.PLAYING) continue
            FabricClientPayloadChannels.send(session, HOVER, ByteArray(0))
        }
    }

    private val PLACEMENT = UiPlacement(HorizontalAlignments.RIGHT, VerticalAlignments.BOTTOM, Vec2f(4.0f, 4.0f))
}

internal class JetpackView(
    private val status: () -> JetpackStatus?,
    private val key: () -> String? = { null },
    private val stack: () -> ItemStack?,
) : UiView {
    private var shown: JetpackStatus? = null
    private var icon: ItemStack? = null
    private var hint: String? = null

    override val size: Vec2f get() = if (shown == null) Vec2f.EMPTY else SIZE

    override fun update(): Boolean {
        val next = status()?.takeIf(JetpackStatus::worn)
        val nextIcon = if (next == null) null else stack()
        val nextHint = if (next == null) null else key()
        if (next == shown && nextIcon === icon && nextHint == hint) return false
        shown = next
        icon = nextIcon
        hint = nextHint
        return true
    }

    override fun draw(canvas: UiCanvas) {
        val status = shown ?: return
        canvas.fill(0.0f, 0.0f, SIZE.x, SIZE.y, GuiTheme.PANEL)
        canvas.outline(0.0f, 0.0f, SIZE.x, SIZE.y, if (status.hover) GuiTheme.ACCENT else GuiTheme.BORDER)
        icon?.let { canvas.item(it, 4.0f, 5.0f) }

        val empty = status.ticks == 0
        val time = if (empty) "Empty" else status.seconds
        canvas.text(time, TEXT_X, 4.0f, if (empty) GuiTheme.DANGER else GuiTheme.TEXT)
        val mode = if (status.hover) "Hover" else "Thrust"
        val left = SIZE.x - 4.0f - canvas.textSize(mode).x
        canvas.text(mode, left, 4.0f, if (status.hover) GuiTheme.ACCENT else GuiTheme.TEXT_MUTED)
        hint?.let { "[$it]" }?.let {
            val start = left - 3.0f - canvas.textSize(it).x
            // Long names of keys do not fit
            if (start > TEXT_X + canvas.textSize(time).x + 2.0f) canvas.text(it, start, 4.0f, GuiTheme.TEXT_MUTED)
        }

        val width = SIZE.x - TEXT_X - 4.0f
        canvas.fill(TEXT_X, 17.0f, width, 5.0f, GuiTheme.TRACK)
        canvas.fill(TEXT_X, 17.0f, width * status.fraction, 5.0f, if (status.fraction < LOW_FUEL) GuiTheme.DANGER else GuiTheme.INFO)
    }

    private companion object {
        val SIZE = Vec2f(136.0f, 26.0f)
        const val TEXT_X = 25.0f
        const val LOW_FUEL = 0.15f
    }
}
