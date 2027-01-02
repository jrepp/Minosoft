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

package de.bixilon.minosoft.modding.api.settings

import de.bixilon.minosoft.config.settings.SettingsSchema
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.modding.loader.fabric.FabricScreens
import de.bixilon.minosoft.modding.loader.fabric.FabricSettings

/** The options of a mod, whatever loaded it. */
class ModOptions private constructor(val mod: String, val title: String, private val id: ResourceLocation, val schema: (GUIRenderer) -> SettingsSchema) {

    /** Shows them in a form of their own. */
    fun open(guiRenderer: GUIRenderer) {
        FabricScreens.open(guiRenderer, id)
    }

    companion object {
        val all: List<ModOptions> get() = FabricSettings.registrations().map { ModOptions(it.owner, it.title, it.id, it.schemaFactory) }

        /** @param mod its name, as in [de.bixilon.minosoft.modding.api.input.ModKeys] */
        fun register(mod: String, id: ResourceLocation, schema: SettingsSchema): AutoCloseable = FabricSettings.register(mod, id, schema)
    }
}
