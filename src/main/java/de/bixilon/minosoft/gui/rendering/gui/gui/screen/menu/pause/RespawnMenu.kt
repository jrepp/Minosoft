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

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.pause

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.minosoft.data.language.LanguageUtil.i18n
import de.bixilon.minosoft.data.text.ChatComponent
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.HorizontalAlignments
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonStyles
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.NeutralizedButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.spacer.SpacerElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.gui.ElementStates
import de.bixilon.minosoft.gui.rendering.gui.gui.GUIBuilder
import de.bixilon.minosoft.gui.rendering.gui.gui.LayoutedGUIElement
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.Menu
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.protocol.network.session.play.PlaySessionStates

class RespawnMenu(guiRenderer: GUIRenderer) : Menu(guiRenderer, preferredElementWidth = 200.0f, panel = true) {
    private val cause = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, fallbackColor = GuiTheme.TEXT_MUTED))

    override val hidesHud get() = true

    init {
        background.tint = RGBAColor(0x50, 0x00, 0x00, 0xA0)
        cause.prefMaxSize = Vec2f(preferredElementWidth, -1.0f)

        this += TextElement(guiRenderer, "menu.death.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 3.0f, fallbackColor = GuiTheme.DANGER))
        this += cause
        this += SpacerElement(guiRenderer, Vec2f(0, 4))
        // In a hardcore world the server lets one come back to watch only.
        val respawn = if (guiRenderer.session.world.hardcore) "menu.death.spectate" else "menu.death.respawn"
        this += ButtonElement(guiRenderer, respawn.i18n(), style = ButtonStyles.PRIMARY) { respawn() }
        this += NeutralizedButtonElement(guiRenderer, "menu.pause.disconnect".i18n(), "menu.pause.disconnect.confirm".i18n(), style = ButtonStyles.DANGER) { guiRenderer.session.terminate() }
    }

    private fun updateCause() {
        cause.text = guiRenderer.session.player.deathMessage ?: ChatComponent.EMPTY
    }

    fun respawn() {
        guiRenderer.session.util.respawn()
        canPop = true
        guiRenderer.gui.pop()
    }

    override fun onOpen() {
        updateCause()
        super.onOpen()
        canPop = false
    }

    companion object : GUIBuilder<LayoutedGUIElement<RespawnMenu>> {

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<RespawnMenu> {
            return LayoutedGUIElement(RespawnMenu(guiRenderer))
        }

        fun register(guiRenderer: GUIRenderer) {
            // It may arrive after the screen is open.
            guiRenderer.session.player::deathMessage.observe(this) { guiRenderer.context.queue += { guiRenderer.gui[this].layout.updateCause() } }
            guiRenderer.session.player::healthCondition.observe(this) {
                if (it.hp <= 0.0f) {
                    guiRenderer.gui.open(this)
                } else {
                    val element = guiRenderer.gui[this]
                    if (element.state == ElementStates.CLOSED) {
                        return@observe
                    }
                    element.layout.canPop = true
                    guiRenderer.gui.pop(element)
                }
            }
            guiRenderer.session::state.observe(this) {
                if (it != PlaySessionStates.SPAWNING) return@observe

                val element = guiRenderer.gui[this]
                if (element.state == ElementStates.CLOSED) {
                    return@observe
                }
                element.layout.canPop = true
                guiRenderer.gui.pop(element)
            }
        }
    }
}
