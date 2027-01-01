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
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.SchemaSettings
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.Setting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.SettingsSection
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.SettingsTab
import de.bixilon.minosoft.modding.api.input.ModKeys
import de.bixilon.minosoft.modding.api.settings.ModOptions
import de.bixilon.minosoft.modding.loader.ModLoader

object ModSettings {
    const val ID = "mods"

    fun create(guiRenderer: GUIRenderer): SettingsTab {
        val controls = guiRenderer.context.session.profiles.controls
        val installed = ModLoader.mods.mapNotNull { it.manifest }.associate { it.name to it.version }
        val keys = ModKeys.all.groupBy({ it.mod }) { GameSettings.key(it.id, it.default, controls) }
        val settings = ModOptions.all.groupBy { it.mod }.mapValues { (mod, all) ->
            all.flatMap { options ->
                val rows = if (mod in installed) SchemaSettings.create(options.schema(guiRenderer)) else null
                rows ?: listOf(ActionSetting("mods.configure", title = options.title) { options.open(guiRenderer) })
            }
        }
        val list = SettingsSection("installed", ActionSetting("mods.list") { guiRenderer.gui.push(FabricModSettingsMenu(guiRenderer)) })
        return SettingsTab(ID, listOf(list) + sections(installed, settings, keys))
    }

    /** One for each mod that we know by name, with everything that belongs to it. The settings of others follow together. */
    fun sections(installed: Map<String, String>, settings: Map<String, List<Setting>>, keys: Map<String, List<Setting>>): List<SettingsSection> {
        val names = (installed.keys + keys.keys).sortedWith(String.CASE_INSENSITIVE_ORDER)
        val mods = names.map { name ->
            val own = settings[name].orEmpty() + keys[name].orEmpty()
            SettingsSection(installed[name]?.let { "$name $it" } ?: name, own.ifEmpty { listOf(ActionSetting("mods.nothing") { }) })
        }
        val others = settings.filterKeys { it !in names }.values.flatten()
        return if (others.isEmpty()) mods else mods + SettingsSection("configurable", *others.toTypedArray())
    }
}
