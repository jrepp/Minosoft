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
import de.bixilon.kutil.shutdown.ShutdownManager
import de.bixilon.minosoft.config.profile.profiles.eros.ErosProfileManager
import de.bixilon.minosoft.data.language.LanguageUtil.i18n
import de.bixilon.minosoft.gui.eros.Eros
import de.bixilon.minosoft.gui.eros.util.JavaFXUtil
import de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.HorizontalAlignments
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonRowElement
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonStyles
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.NeutralizedButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.spacer.SpacerElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.gui.GUIBuilder
import de.bixilon.minosoft.gui.rendering.gui.gui.LayoutedGUIElement
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.Menu
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.debug.DebugMenu
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.options.audio.AudioMenu
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.options.lighting.LightingMenu
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.options.mods.FabricModSettingsMenu
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.modding.api.ModPackInventory
import de.bixilon.minosoft.terminal.RunConfiguration

class PauseMenu(guiRenderer: GUIRenderer) : Menu(guiRenderer, preferredElementWidth = 200.0f, panel = true) {
    override val hidesHud get() = true

    init {
        val applicationTitle = RunConfiguration.APPLICATION_NAME.substringBefore(' ')
        this += TextElement(guiRenderer, applicationTitle, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 3.0f))
        ModPackInventory.current()?.let { pack ->
            this += TextElement(guiRenderer, "${pack.sourceName} · ${pack.mods.size} ${if (pack.mods.size == 1) "mod" else "mods"}", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, fallbackColor = GuiTheme.TEXT_MUTED))
        }
        this += SpacerElement(guiRenderer, Vec2f(0, 4))

        this += ButtonElement(guiRenderer, "menu.pause.back_to_game".i18n(), style = ButtonStyles.PRIMARY) { guiRenderer.gui.popOrPause() }
        this += ButtonRowElement(guiRenderer, listOf(
            ButtonElement(guiRenderer, "menu.pause.options.lighting".i18n(), style = ButtonStyles.NORMAL) { guiRenderer.gui.push(LightingMenu) },
            ButtonElement(guiRenderer, "menu.pause.options.audio".i18n(), style = ButtonStyles.NORMAL) { guiRenderer.gui.push(AudioMenu) },
        ))
        this += ButtonRowElement(guiRenderer, listOf(
            ButtonElement(guiRenderer, "menu.pause.options.mods".i18n(), style = ButtonStyles.NORMAL) { guiRenderer.gui.push(FabricModSettingsMenu(guiRenderer)) },
            ButtonElement(guiRenderer, "menu.pause.options.debug".i18n(), style = ButtonStyles.NORMAL) { guiRenderer.gui.push(DebugMenu) },
        ))
        this += SpacerElement(guiRenderer, Vec2f(0, 4))
        this += NeutralizedButtonElement(guiRenderer, "menu.pause.disconnect".i18n(), "menu.pause.disconnect.confirm".i18n(), style = ButtonStyles.DANGER) { guiRenderer.session.terminate() }
        if (ErosProfileManager.selected.general.hideErosOnceConnected) {
            add(ButtonElement(guiRenderer, "menu.pause.show_eros".i18n(), style = ButtonStyles.NORMAL) { JavaFXUtil.runLater { Eros.setVisibility(true) } })
        }
        this += NeutralizedButtonElement(guiRenderer, "menu.pause.exit".i18n(), "menu.pause.exit.confirm".i18n(), style = ButtonStyles.DANGER) { guiRenderer.session.terminate(); ShutdownManager.shutdown() }
    }

    companion object : GUIBuilder<LayoutedGUIElement<PauseMenu>> {
        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<PauseMenu> {
            return LayoutedGUIElement(PauseMenu(guiRenderer))
        }
    }
}
