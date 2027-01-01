/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.input.key.manager.binding

import de.bixilon.kutil.collections.CollectionUtil.synchronizedMapOf
import de.bixilon.kutil.collections.map.SynchronizedMap
import de.bixilon.kutil.observer.map.MapObserver.Companion.observeMap
import de.bixilon.minosoft.config.key.KeyActions
import de.bixilon.minosoft.config.key.KeyBinding
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.input.InputHandler
import de.bixilon.minosoft.gui.rendering.input.key.manager.InputManager
import de.bixilon.minosoft.gui.rendering.input.key.manager.binding.actions.KeyActionFilter.Companion.filter
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

class BindingsManager(
    val input: InputManager,
) {
    private val session = input.context.session
    private val profile = session.profiles.controls

    private val bindings: SynchronizedMap<ResourceLocation, KeyBindingState> = synchronizedMapOf()
    private val pressed: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()


    init {
        observe()
    }

    /** A key that was replaced is removed and added, so what was added counts. */
    private fun observe() = profile::bindings.observeMap(this) {
        for ((key, _) in it.removes) {
            val binding = bindings[key] ?: continue
            binding.binding = binding.default
        }
        for ((key, value) in it.adds) {
            val binding = bindings[key] ?: continue
            binding.binding = value
        }
    }

    /** Everything that can be bound, and the keys it has without a configuration */
    val defaults: Map<ResourceLocation, KeyBinding>
        get() = synchronized(bindings) { bindings.mapValues { it.value.default } }

    fun clear() {
        for ((name, pair) in bindings) {
            val down = name in pressed
            if (!down || pair.pressed) {
                continue
            }

            // ToDo
            if (pair.binding.action[KeyActions.DOUBLE_PRESS] != null) {
                continue
            }
            if (pair.binding.action[KeyActions.STICKY] != null) {
                continue
            }


            for (callback in pair.callback) {
                callback(false)
            }
            pressed -= name
        }
    }

    private fun onKey(name: ResourceLocation, state: KeyBindingState, pressed: Boolean, code: KeyCodes, time: ValueTimeMark) {
        val filterState = KeyBindingFilterState(pressed)

        val binding = state.binding

        if (binding.action.isEmpty()) return

        for ((action, keys) in binding.action) {
            val filter = action.filter()
            filter.check(filterState, keys, input, name, state, code, pressed, time)
        }
        if (!filterState.satisfied) return

        val previous = name in this
        if (previous == filterState.result) return

        for (callback in state.callback) {
            callback(filterState.result)
        }

        state.lastChange = time

        if (!filterState.store) return

        if (filterState.result) {
            this.pressed += name
        } else {
            this.pressed -= name
        }
    }

    /** The keys that are held complete a combination with [code]: F3 + B is not B. */
    private fun isCombination(code: KeyCodes, handler: InputHandler?) = bindings.values.any { state ->
        val modifier = state.binding.action[KeyActions.MODIFIER] ?: return@any false
        if (state.callback.isEmpty() || (handler != null && !state.binding.ignoreConsumer)) return@any false
        state.binding.action.any { (action, keys) -> action != KeyActions.MODIFIER && code in keys } && input.areKeysDown(modifier)
    }

    /** Only what happens once. Keys that are held (moving) do not stop for a combination. */
    private fun isPlain(binding: KeyBinding, code: KeyCodes): Boolean {
        if (KeyActions.MODIFIER in binding.action) return false
        return binding.action.any { (action, keys) -> (action == KeyActions.PRESS || action == KeyActions.STICKY) && code in keys }
    }

    fun onKey(code: KeyCodes, pressed: Boolean, handler: InputHandler?, time: ValueTimeMark) {
        val combination = pressed && isCombination(code, handler)
        for ((name, state) in bindings) {
            if (handler != null && !state.binding.ignoreConsumer) {
                continue
            }
            if (combination && isPlain(state.binding, code)) continue
            onKey(name, state, pressed, code, time)
        }
    }

    fun register(name: ResourceLocation, default: KeyBinding, pressed: Boolean = false, callback: KeyBindingCallback): AutoCloseable {
        val keyBinding = profile.bindings.getOrPut(name) { default }
        val callbackPair = bindings.synchronizedGetOrPut(name) { KeyBindingState(keyBinding, default, pressed) }
        synchronized(callbackPair) {
            callbackPair.callback += callback
            if (keyBinding.action.containsKey(KeyActions.STICKY) && pressed) {
                this.pressed += name
            }
        }

        return AutoCloseable {
            synchronized(callbackPair) {
                val current = bindings[name]
                if (current === callbackPair && current.callback.remove(callback) && current.callback.isEmpty()) {
                    this.pressed.remove(name)
                }
            }
        }
    }

    fun registerCheck(vararg checks: Pair<ResourceLocation, KeyBinding>) {
        for ((name, binding) in checks) {
            bindings.synchronizedGetOrPut(name) { KeyBindingState(profile.bindings.getOrPut(name) { binding }, binding) }
        }
    }

    fun isDown(name: ResourceLocation): Boolean {
        return name in pressed
    }

    operator fun contains(name: ResourceLocation) = isDown(name)

    fun unregister(name: ResourceLocation) {
        bindings.remove(name)
    }

    operator fun minusAssign(name: ResourceLocation) = unregister(name)
}
