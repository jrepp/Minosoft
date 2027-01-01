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

package de.bixilon.minosoft.modding.api.ui

import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.gui.LayoutedGUIElement
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

object UiScreens {
    /** Shows a screen on top of what is open. Does nothing when the session has no window. */
    fun open(session: PlaySession, owner: String, screen: UiScreen) {
        val gui = session.rendering?.context?.renderer?.get(GUIRenderer) ?: return
        show(gui, owner, screen)
    }

    internal fun show(gui: GUIRenderer, owner: String, screen: UiScreen) {
        require(owner.isNotBlank()) { "A screen needs an owner." }
        gui.context.queue += {
            gui.gui.push(UiScreenElement(gui, owner, screen) { element ->
                gui.context.queue += {
                    val opened = gui.gui.elementOrder.firstOrNull { (it as? LayoutedGUIElement<*>)?.layout === element }
                    if (opened != null) {
                        element.canPop = true // it asked for it itself
                        gui.gui.popIfOpen(opened)
                    }
                }
            })
        }
    }
}
