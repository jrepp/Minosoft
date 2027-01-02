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

import de.bixilon.minosoft.data.registries.identified.ResourceLocation

class SettingsSection(val name: String, val settings: List<Setting>) {
    constructor(id: String, vararg settings: Setting) : this(Setting.text("section.$id") ?: id, settings.toList())
}

class SettingsTab(val id: String, val sections: List<SettingsSection>) {
    val name: String get() = Setting.text("tab.$id") ?: id

    fun reset() {
        for (section in sections) section.settings.forEach(Setting::reset)
    }

    companion object {

        /** Everything that has all words of [query] in its name, explanation, section or tab */
        fun search(tabs: List<SettingsTab>, query: String): List<SettingsSection> {
            val terms = query.trim().lowercase().split(' ').filter(String::isNotEmpty)
            if (terms.isEmpty()) return emptyList()
            val keys = HashSet<ResourceLocation>() // those of mods are in two tabs
            return tabs.flatMap { tab ->
                tab.sections.mapNotNull { section ->
                    val matches = section.settings.filter { it.matches(terms, "${tab.name} ${section.name}") && (it !is KeySetting || keys.add(it.binding)) }
                    if (matches.isEmpty()) null else SettingsSection("${tab.name} · ${section.name}", matches)
                }
            }
        }
    }
}
