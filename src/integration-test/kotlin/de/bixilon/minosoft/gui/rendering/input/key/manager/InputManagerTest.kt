/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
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

package de.bixilon.minosoft.gui.rendering.input.key.manager

import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.minosoft.config.key.KeyActions
import de.bixilon.minosoft.config.key.KeyBinding
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.gui.rendering.input.InputHandler
import de.bixilon.minosoft.gui.rendering.input.key.manager.InputTestUtil.create
import de.bixilon.minosoft.gui.rendering.input.key.manager.InputTestUtil.simulate
import de.bixilon.minosoft.gui.rendering.system.window.CursorModes
import de.bixilon.minosoft.gui.rendering.system.window.KeyChangeTypes
import org.testng.Assert.*
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.milliseconds

@Test(groups = ["input"])
class InputManagerTest {

    fun `press key`() {
        val input = create()
        assertFalse(input.isKeyDown(KeyCodes.KEY_1))
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertTrue(input.isKeyDown(KeyCodes.KEY_1))
    }

    fun `release key again`() {
        val input = create()
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.RELEASE)
        assertFalse(input.isKeyDown(KeyCodes.KEY_1))
    }

    fun `press multiple keys`() {
        val input = create()
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_2, KeyChangeTypes.PRESS)
        assertTrue(input.isKeyDown(KeyCodes.KEY_1))
        assertTrue(input.isKeyDown(KeyCodes.KEY_2))
    }

    fun `areKeysDown but none pressed`() {
        val input = create()
        assertFalse(input.areKeysDown(KeyCodes.KEY_1, KeyCodes.KEY_2))
    }

    fun `areKeysDown but only partly pressed`() {
        val input = create()
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertFalse(input.areKeysDown(KeyCodes.KEY_1, KeyCodes.KEY_2))
    }

    fun `areKeysDown and all pressed`() {
        val input = create()
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_2, KeyChangeTypes.PRESS)
        assertTrue(input.areKeysDown(KeyCodes.KEY_1, KeyCodes.KEY_2))
    }

    fun `getLastPressed but not pressed at all`() {
        val input = create()
        assertNull(input.getLastPressed(KeyCodes.KEY_1))
    }

    fun `getLastPressed just now`() {
        val input = create()
        val time = now()
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertTrue(input.getLastPressed(KeyCodes.KEY_1)!! - time < 10.milliseconds)
    }

    fun `check char invoke`() {
        val input = create()

        var pressed: Int? = null
        input.handler.handler = object : InputHandler {
            override fun onCharPress(char: Int): Boolean {
                pressed = char
                return true
            }
        }
        input.simulate(123)
        assertEquals(pressed, 123)
    }

    fun `don't skip next char if just pushed and popped`() {
        val input = create()

        var pressed: Int? = null
        val handler1 = object : InputHandler {
            override fun onCharPress(char: Int): Boolean {
                pressed = char
                return true
            }
        }
        val handler2 = object : InputHandler {
            override fun onCharPress(char: Int): Boolean {
                pressed = char + 5000
                return true
            }
        }
        input.handler.handler = handler1
        input.handler.handler = null
        input.handler.handler = handler2
        input.simulate(123)
        assertEquals(pressed, 5123)
    }

    fun `don't skip next char if just pushed and popped and opened via key binding`() {
        val input = create()

        var pressed: Int? = null
        val handler1 = object : InputHandler {
            override fun onCharPress(char: Int): Boolean {
                pressed = char
                return true
            }
        }
        val handler2 = object : InputHandler {
            override fun onCharPress(char: Int): Boolean {
                pressed = char + 5000
                return true
            }
        }
        input.bindings.register(InputTestUtil.dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_1)))) { input.handler.handler = handler1 }
        input.handler.handler = handler1
        input.handler.handler = null
        input.handler.handler = handler2
        input.simulate(123)
        assertEquals(pressed, 5123)
    }

    fun `check correct set of cursor mode`() {
        val input = create()

        input.context.window.cursorMode = CursorModes.DISABLED
        input.handler.handler = InputTestUtil.Handler
        assertEquals(input.context.window.cursorMode, CursorModes.NORMAL)
        input.handler.handler = null
        assertEquals(input.context.window.cursorMode, CursorModes.DISABLED)
    }
    fun `GUI cursor warp is discarded once and the primed pointer reaches the intended key handler`() {
        val input=create()
        val pointer=de.bixilon.kmath.vec.vec2.f.Vec2f(818f,835f)
        val moves=mutableListOf<de.bixilon.kmath.vec.vec2.f.Vec2f>()
        val keys=mutableListOf<KeyCodes>()
        val handler=object : InputHandler {
            override fun onMouseMove(position: de.bixilon.kmath.vec.vec2.f.Vec2f): Boolean { moves+=position; return true }
            override fun onKey(code: KeyCodes,change: KeyChangeTypes): Boolean { if(change==KeyChangeTypes.PRESS) keys+=code; return true }
        }
        input.handler.handler=handler
        assertEquals(input.context.window.cursorMode,CursorModes.NORMAL)
        assertTrue(input.handler.onMouse(pointer))
        assertTrue(moves.isEmpty(),"Opening a GUI suppresses the cursor-mode warp")
        assertTrue(input.handler.onMouse(pointer))
        assertEquals(moves,listOf(pointer),"A checked GUI gesture must prime the transition before targeting a slot")
        input.simulate(KeyCodes.KEY_3,KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_3,KeyChangeTypes.RELEASE)
        assertEquals(keys,listOf(KeyCodes.KEY_3))
        input.handler.handler=handler
        input.handler.onMouse(pointer)
        assertEquals(moves.size,2,"The same active handler must not rearm warp suppression")
        input.handler.handler=null
        input.handler.handler=handler
        input.handler.onMouse(pointer)
        assertEquals(moves.size,2)
        input.handler.onMouse(pointer)
        assertEquals(moves.size,3,"A later GUI open has its own single warp transition")
    }

}
