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

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model

import de.bixilon.minosoft.config.key.KeyActions
import de.bixilon.minosoft.config.key.KeyBinding
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.data.registries.identified.ResourceLocation

class KeySetting(
    val binding: ResourceLocation,
    val default: KeyBinding,
    private val get: () -> KeyBinding,
    private val set: (KeyBinding?) -> Unit,
    private val title: String? = null,
) : Setting("key.${binding.path}") {
    override val name get() = title ?: text(id) ?: binding.path.replace('_', ' ').replaceFirstChar(Char::uppercase)
    override val changed get() = current.action != default.action
    val current: KeyBinding get() = get()
    val value: String get() = current.label() ?: text("key.none") ?: "-"

    /** Keys that have to be held stay as they are. */
    fun bind(key: KeyCodes) {
        val action = default.action.mapValues { (action, keys) -> if (action == KeyActions.MODIFIER) keys.toSet() else setOf(key) }
        set(KeyBinding(action, default.ignoreConsumer))
    }

    fun unbind() = set(KeyBinding(emptyMap(), default.ignoreConsumer))

    override fun reset() = set(null)

    /**
     * The same keys do both. Some share their key on purpose (jump and fly up), that is fine as long as both are as they came.
     */
    fun conflicts(other: KeySetting): Boolean {
        if (other.binding == binding || current.keys().isEmpty()) return false
        if (current.keys() != other.current.keys()) return false
        return default.keys() != other.default.keys()
    }

    companion object {
        private val ORDER = compareBy<Pair<KeyActions, KeyCodes>> { it.first != KeyActions.MODIFIER }

        private fun KeyBinding.keys(): Set<Pair<Boolean, KeyCodes>> {
            return action.flatMapTo(mutableSetOf()) { (action, keys) -> keys.map { (action == KeyActions.MODIFIER) to it } }
        }

        fun KeyBinding.label(): String? {
            val keys = action.flatMap { (action, keys) -> keys.map { action to it } }.sortedWith(ORDER)
            if (keys.isEmpty()) return null
            return keys.joinToString(" + ") { (action, key) -> if (action == KeyActions.DOUBLE_PRESS) "2x ${key.label()}" else key.label() }
        }

        fun KeyCodes.label(): String = when (this) {
            KeyCodes.MOUSE_BUTTON_LEFT -> "Left mouse"
            KeyCodes.MOUSE_BUTTON_RIGHT -> "Right mouse"
            KeyCodes.MOUSE_BUTTON_MIDDLE -> "Middle mouse"
            else -> name.removePrefix("KEY_").replace("MOUSE_BUTTON", "MOUSE").replace("KP_", "NUMPAD_").replace('_', ' ').lowercase().replaceFirstChar(Char::uppercase)
        }
    }
}
