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

import de.bixilon.minosoft.data.language.IntegratedLanguage
import de.bixilon.minosoft.data.registries.identified.Namespaces.minosoft
import kotlin.math.roundToInt
import kotlin.reflect.KMutableProperty0

/** Something one can change on the settings screen. Its texts are `settings.<id>` and `settings.<id>.info`. */
sealed class Setting(val id: String) {
    open val name: String get() = text(id) ?: id
    open val info: String? get() = text("$id.info")

    /** Differs from what a new player gets */
    abstract val changed: Boolean
    abstract fun reset()

    fun matches(terms: List<String>, group: String = ""): Boolean {
        val searchable = "$group $name ${info ?: ""}".lowercase()
        return terms.all { it in searchable }
    }

    companion object {
        fun text(id: String): String? = IntegratedLanguage.LANGUAGE.translate(minosoft("settings.$id"))?.message
    }
}

class ToggleSetting(id: String, private val property: KMutableProperty0<Boolean>, private val default: Boolean, private val title: String? = null, private val description: String? = null) : Setting(id) {
    override val name get() = title ?: super.name
    override val info get() = description ?: super.info
    override val changed get() = value != default
    val value: Boolean get() = property.get()

    fun toggle() = property.set(!value)

    override fun reset() = property.set(default)
}

/** A number between [minimum] and [maximum], that is a multiple of [step] away from [minimum]. */
class RangeSetting(
    id: String,
    private val minimum: Float,
    private val maximum: Float,
    private val step: Float,
    private val get: () -> Float,
    private val set: (Float) -> Unit,
    private val default: Float,
    private val format: (Float) -> String,
) : Setting(id) {
    private val steps = ((maximum - minimum) / step).roundToInt()
    override val changed get() = get() != default
    val value: String get() = format(get())

    /** How far the handle is, from 0 to 1. Values from outside (the configuration file) may be out of range. */
    var fraction: Float
        get() = ((get() - minimum) / (maximum - minimum)).coerceIn(0.0f, 1.0f)
        set(value) = apply((value.coerceIn(0.0f, 1.0f) * steps).roundToInt())

    fun move(steps: Int) = apply((fraction * this.steps).roundToInt() + steps)

    private fun apply(index: Int) {
        val next = if (index >= steps) maximum else minimum + index.coerceAtLeast(0) * step
        if (next != get()) set(next)
    }

    override fun reset() = set(default)
}

class ChoiceSetting<T>(
    id: String,
    private val options: List<T>,
    private val property: KMutableProperty0<T>,
    private val default: T,
    private val title: String? = null,
    private val description: String? = null,
    private val format: (T) -> String,
) : Setting(id) {
    override val name get() = title ?: super.name
    override val info get() = description ?: super.info
    override val changed get() = property.get() != default
    val value: String get() = format(property.get())

    fun move(steps: Int) {
        val index = options.indexOf(property.get()) // an unknown one continues with the first
        property.set(options[(index + steps).mod(options.size)])
    }

    override fun reset() = property.set(default)
}

/** Runs something, there is nothing to set. */
class ActionSetting(
    id: String,
    private val title: String? = null,
    private val description: String? = null,
    val action: () -> Unit,
) : Setting(id) {
    override val name get() = title ?: super.name
    override val info get() = description ?: super.info
    override val changed get() = false

    override fun reset() = Unit
}
