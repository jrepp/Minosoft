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

package de.bixilon.minosoft.gui.rendering.input.key.manager.binding

import de.bixilon.minosoft.config.key.KeyActions
import de.bixilon.minosoft.config.key.KeyBinding
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.config.profile.profiles.controls.ControlsProfile
import de.bixilon.minosoft.data.registries.identified.Namespaces.minosoft
import de.bixilon.minosoft.gui.rendering.input.key.manager.InputTestUtil
import de.bixilon.minosoft.gui.rendering.input.key.manager.InputTestUtil.simulate
import de.bixilon.minosoft.gui.rendering.system.window.KeyChangeTypes
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["input"])
class KeyCombinationTest {
    private val input = InputTestUtil.create()
    private val calls = mutableListOf<String>()

    private fun bind(name: String, binding: KeyBinding) = input.bindings.register(minosoft(name), binding) { calls += "$name=$it" }

    private fun tap(key: KeyCodes) {
        input.simulate(key, KeyChangeTypes.PRESS)
        input.simulate(key, KeyChangeTypes.RELEASE)
    }

    private fun calls(action: () -> Unit): List<String> {
        calls.clear()
        action()
        return calls.toList()
    }

    private fun held(modifier: KeyCodes, key: KeyCodes) = calls {
        input.simulate(modifier, KeyChangeTypes.PRESS)
        tap(key)
        input.simulate(modifier, KeyChangeTypes.RELEASE)
    }

    fun `a combination does not press its plain key`() {
        bind("combination_plain", KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_B)))
        val boxes = bind("combination_boxes", KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.STICKY to setOf(KeyCodes.KEY_B)))

        assertEquals(calls { tap(KeyCodes.KEY_B) }, listOf("combination_plain=true"))
        assertEquals(held(KeyCodes.KEY_F3, KeyCodes.KEY_B), listOf("combination_boxes=true"))
        assertEquals(held(KeyCodes.KEY_F4, KeyCodes.KEY_B), listOf("combination_plain=true"), "nothing uses F4 + B")

        boxes.close()
        assertEquals(held(KeyCodes.KEY_F3, KeyCodes.KEY_B), listOf("combination_plain=true"))
    }

    fun `moving goes on during a combination`() {
        bind("combination_left", KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_A)))
        bind("combination_reload", KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_A)))
        assertEquals(held(KeyCodes.KEY_F3, KeyCodes.KEY_A).toSet(), setOf("combination_left=true", "combination_reload=true", "combination_left=false"))
    }

    fun `a new key replaces the old one and can go back`() {
        val map = minosoft("combination_map")
        bind("combination_map", KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_J)))
        val manager = input.bindings
        BindingsManager::class.java.getDeclaredMethod("observe").apply { isAccessible = true }.invoke(manager) // the constructor is skipped here
        val profile = BindingsManager::class.java.getDeclaredField("profile").apply { isAccessible = true }.get(manager) as ControlsProfile

        profile.bindings[map] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_K))
        assertEquals(calls { tap(KeyCodes.KEY_J) }, emptyList<String>())
        assertEquals(calls { tap(KeyCodes.KEY_K) }, listOf("combination_map=true"))

        profile.bindings -= map
        assertEquals(calls { tap(KeyCodes.KEY_J) }, listOf("combination_map=true"))
        assertEquals(calls { tap(KeyCodes.KEY_K) }, emptyList<String>())
    }
}
