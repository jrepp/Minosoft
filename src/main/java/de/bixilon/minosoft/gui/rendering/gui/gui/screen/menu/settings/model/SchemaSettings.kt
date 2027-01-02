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

import de.bixilon.minosoft.config.settings.BooleanConfigControl
import de.bixilon.minosoft.config.settings.ConfigEntry
import de.bixilon.minosoft.config.settings.ConfigValues
import de.bixilon.minosoft.config.settings.CycleConfigControl
import de.bixilon.minosoft.config.settings.SettingsSchema
import de.bixilon.minosoft.config.settings.SteppedConfigControl
import de.bixilon.minosoft.data.text.ChatComponent

/** Shows simple options of a mod as rows, which count at once. Null if they need a form of their own. */
object SchemaSettings {
    private const val MAX_ROWS = 12

    private object Current : ConfigValues {
        override fun <T : Any> get(entry: ConfigEntry<T>): T = entry.read()
    }

    private class Value<T : Any>(private val entry: ConfigEntry<T>, private val persist: () -> Unit) {
        var value: T
            get() = entry.read()
            set(value) {
                if (!entry.enabledWhen(Current) || entry.validate(value, Current) != null) return
                entry.write(value)
                persist()
            }
    }

    private class Switch<T : Any>(private val entry: ConfigEntry<T>, persist: () -> Unit) {
        private val value = Value(entry, persist)
        var on: Boolean
            get() = entry.read() == true
            set(on) {
                entry.control.ofSwitch(on)?.let { value.value = it }
            }
    }

    fun create(schema: SettingsSchema): List<Setting>? {
        if (schema.entries.size > MAX_ROWS || schema.entries.any { it.restartRequired }) return null
        return schema.entries.map { row(it, schema.persist) ?: return null }
    }

    private fun <T : Any> row(entry: ConfigEntry<T>, persist: () -> Unit): Setting? = when (val control = entry.control) {
        is BooleanConfigControl -> ToggleSetting(entry.id, Switch(entry, persist)::on, entry.defaultValue == true, entry.label, entry.description)
        is CycleConfigControl<T> -> choice(entry, control.options, control.label, persist)
        is SteppedConfigControl<T> -> choice(entry, control.values, control.label, persist)
        else -> null
    }

    private fun <T : Any> choice(entry: ConfigEntry<T>, options: List<T>, label: (T) -> Any, persist: () -> Unit): Setting {
        return ChoiceSetting(entry.id, options, Value(entry, persist)::value, entry.defaultValue, entry.label, entry.description) { ChatComponent.of(label(it)).message }
    }
}
