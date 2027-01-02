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

package de.bixilon.minosoft.modding.api.input

import de.bixilon.minosoft.config.key.KeyActions
import de.bixilon.minosoft.config.key.KeyBinding
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.KeySetting.Companion.label
import de.bixilon.minosoft.modding.loader.fabric.FabricKeyBindings
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A key that a mod uses.
 *
 * @property mod the name of the mod as the player knows it, for a mod of Minosoft the one in its manifest
 * @property title what the key does
 */
class ModKey(val mod: String, val id: ResourceLocation, val title: String, val default: KeyBinding)

/** The keys of all mods, whatever loaded them. The settings show them below the name of their mod, where the player can change them. */
object ModKeys {
    private val keys = ConcurrentHashMap<ResourceLocation, ModKey>()

    val all: List<ModKey> get() = keys.values.sortedWith(compareBy({ it.mod.lowercase() }, { it.title }))

    operator fun get(id: ResourceLocation): ModKey? = keys[id]

    fun register(mod: String, id: ResourceLocation, title: String, default: KeyCodes, action: () -> Unit): AutoCloseable {
        return register(mod, id, title, KeyBinding(KeyActions.PRESS to setOf(default))) { action() }
    }

    /** @param owner who installed it, if that is not the mod itself */
    fun register(mod: String, id: ResourceLocation, title: String, default: KeyBinding, owner: String = mod, callback: (Boolean) -> Unit): AutoCloseable {
        require(mod.isNotBlank() && title.isNotBlank()) { "The key $id needs a mod and a title." }
        val binding = FabricKeyBindings.register(owner, id, default, callback = callback)
        val key = ModKey(mod, id, title, default)
        keys[id] = key
        val closed = AtomicBoolean()
        return AutoCloseable {
            if (!closed.compareAndSet(false, true)) return@AutoCloseable
            keys.remove(id, key)
            binding.close()
        }
    }

    private fun current(session: PlaySession, id: ResourceLocation): KeyBinding? = session.profiles.controls.bindings[id] ?: keys[id]?.default

    /** The name of the key the player chose, for hints. Null if there is none. */
    fun label(session: PlaySession, id: ResourceLocation): String? = current(session, id)?.label()

    /** If [key] is the one the player chose, so that a screen can close with the key that opened it. */
    fun matches(session: PlaySession, id: ResourceLocation, key: KeyCodes): Boolean {
        val binding = current(session, id) ?: return false
        return binding.action.any { (action, keys) -> action != KeyActions.MODIFIER && key in keys }
    }
}
