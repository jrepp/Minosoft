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

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings

import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.options.mods.FabricModSettingsMenu
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.ActionSetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.SettingsSection
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.SettingsTab

object ModSettings {
    const val ID = "mods"

    fun create(guiRenderer: GUIRenderer): SettingsTab {
        val configurable = FabricModSettingsMenu.configurable(guiRenderer).map { (title, open) -> ActionSetting("mods.configure", title = title, action = open) }
        return SettingsTab(ID, listOfNotNull(
            SettingsSection("installed", ActionSetting("mods.list") { guiRenderer.gui.push(FabricModSettingsMenu(guiRenderer)) }),
            if (configurable.isEmpty()) null else SettingsSection("configurable", *configurable.toTypedArray()),
        ))
    }
}
