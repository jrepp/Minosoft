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

import de.bixilon.minosoft.assets.IntegratedAssets
import de.bixilon.minosoft.config.key.KeyActions
import de.bixilon.minosoft.config.key.KeyBinding
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.config.profile.profiles.block.BlockProfile
import de.bixilon.minosoft.config.profile.profiles.controls.ControlsProfile
import de.bixilon.minosoft.config.profile.profiles.gui.GUIProfile
import de.bixilon.minosoft.config.profile.profiles.session.SessionProfile
import de.bixilon.minosoft.config.profile.profiles.rendering.RenderingProfile
import de.bixilon.minosoft.config.settings.BooleanConfigControl
import de.bixilon.minosoft.config.settings.ConfigEntry
import de.bixilon.minosoft.config.settings.CycleConfigControl
import de.bixilon.minosoft.config.settings.SettingsSchema
import de.bixilon.minosoft.config.settings.TextConfigControl
import de.bixilon.minosoft.data.registries.identified.Namespaces.minosoft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.ActionSetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.ChoiceSetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.KeySetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.KeySetting.Companion.label
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.RangeSetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.SchemaSettings
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.Setting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.SettingsSection
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.SettingsTab
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.ToggleSetting
import de.bixilon.minosoft.modding.api.input.ModKeys
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class SettingsTest {

    private fun all(): List<Setting> {
        val tabs = listOf(GameSettings.video(RenderingProfile(), BlockProfile()), GameSettings.userInterface(GUIProfile(), SessionProfile()))
        return tabs.flatMap { it.sections }.flatMap { it.settings } + GameSettings.mouse(ControlsProfile()).settings
    }

    private fun keys(vararg defaults: Pair<String, KeyBinding>): Map<String, KeySetting> {
        return GameSettings.keys(defaults.associate { (name, binding) -> minosoft(name) to binding }, ControlsProfile())
            .flatMap { it.settings }.filterIsInstance<KeySetting>().associateBy { it.binding.path }
    }

    private fun press(key: KeyCodes) = KeyBinding(KeyActions.PRESS to setOf(key))

    fun `every setting changes its profile and goes back`() {
        for (setting in all()) {
            assertFalse(setting.changed, setting.id)
            when (setting) {
                is ToggleSetting -> setting.toggle()
                is ChoiceSetting<*> -> setting.move(1)
                is RangeSetting -> setting.fraction = if (setting.fraction > 0.5f) 0.0f else 1.0f
                is KeySetting, is ActionSetting -> continue
            }
            assertTrue(setting.changed, setting.id)
            setting.reset()
            assertFalse(setting.changed, setting.id)
        }
    }

    fun `every setting has a text`() {
        val texts = IntegratedAssets.DEFAULT[minosoft("language/en_us.lang")].reader().readLines().map { it.substringBefore('=') }.toSet()
        for (setting in all()) assertTrue("minosoft:settings.${setting.id}" in texts, setting.id)
    }

    fun `a slider stops at its steps and its ends`() {
        var value = 1.0f
        val setting = RangeSetting("test", 0.0f, 2.0f, 0.5f, { value }, { value = it }, 1.0f) { "$it" }
        setting.fraction = 0.3f
        assertEquals(value, 0.5f)
        setting.move(-5)
        assertEquals(value, 0.0f)
        setting.fraction = 7.0f
        assertEquals(value, 2.0f)
    }

    fun `a key keeps what has to be held`() {
        val drop = keys("drop_item_stack" to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_Q), KeyActions.MODIFIER to setOf(KeyCodes.KEY_LEFT_CONTROL))).getValue("drop_item_stack")
        drop.bind(KeyCodes.KEY_X)
        assertEquals(drop.value, "Left control + X")
        assertTrue(drop.changed)
        drop.reset()
        assertEquals(drop.value, "Left control + Q")
        assertFalse(drop.changed)
    }

    fun `a key can come back after it was unbound`() {
        val chat = keys("open_chat" to press(KeyCodes.KEY_T)).getValue("open_chat")
        chat.unbind()
        assertTrue(chat.current.action.isEmpty())
        chat.bind(KeyCodes.KEY_Y)
        assertEquals(chat.value, "Y")
    }

    fun `only new clashes are marked`() {
        val keys = keys("move_jump" to press(KeyCodes.KEY_SPACE), "move_fly_up" to press(KeyCodes.KEY_SPACE), "open_chat" to press(KeyCodes.KEY_T))
        val jump = keys.getValue("move_jump")
        val chat = keys.getValue("open_chat")
        assertFalse(jump.conflicts(keys.getValue("move_fly_up")))
        assertFalse(jump.conflicts(chat))
        chat.bind(KeyCodes.KEY_SPACE)
        assertTrue(jump.conflicts(chat))
        assertTrue(chat.conflicts(jump))
    }

    fun `the way out can not be changed`() {
        assertTrue(keys("back" to press(KeyCodes.KEY_ESCAPE)).isEmpty())
    }

    fun `names of keys`() {
        assertEquals(KeyCodes.KEY_LEFT_SHIFT.label(), "Left shift")
        assertEquals(KeyCodes.MOUSE_BUTTON_LEFT.label(), "Left mouse")
        assertEquals(KeyCodes.KEY_KP_8.label(), "Numpad 8")
        assertEquals(KeyBinding(KeyActions.DOUBLE_PRESS to setOf(KeyCodes.KEY_W)).label(), "2x W")
    }

    fun `search looks for all words everywhere`() {
        fun action(name: String): Setting = ActionSetting(name, title = name) { }
        val tabs = listOf(
            SettingsTab("first", listOf(SettingsSection("Sound", listOf(action("Volume"), action("Test"))))),
            SettingsTab("second", listOf(SettingsSection("Light", listOf(action("Bright volume"))))),
        )
        fun search(query: String) = SettingsTab.search(tabs, query).flatMap { it.settings }.map { it.id }
        assertEquals(search("volume"), listOf("Volume", "Bright volume"))
        assertEquals(search(" VOLUME  sound "), listOf("Volume"))
        assertEquals(search("second"), listOf("Bright volume"))
        assertEquals(search(" "), emptyList<String>())
    }

    fun `keys of mods are below the name of their mod`() {
        val id = ResourceLocation("settings_test", "map")
        val other = ResourceLocation("settings_test", "other")
        ModKeys.register("Test map", id, "Open the map", KeyCodes.KEY_J) { }.use {
            val controls = ControlsProfile()
            val sections = GameSettings.keys(mapOf(id to ModKeys[id]!!.default, other to press(KeyCodes.KEY_K)), controls)
            assertEquals(sections.map { section -> section.name to section.settings.map { it.name } }, listOf("Test map" to listOf("Open the map"), (Setting.text("section.mods") ?: "mods") to listOf("Other")))

            val mods = SettingsTab("mods", ModSettings.sections(mapOf("Test map" to "1.0", "Empty" to "2.0"), emptyMap(), mapOf("Test map" to listOf(GameSettings.key(id, press(KeyCodes.KEY_J), controls)))))
            assertEquals(mods.sections.map { it.name }, listOf("Empty 2.0", "Test map 1.0"))
            assertEquals(SettingsTab.search(listOf(SettingsTab("controls", sections), mods), "open").flatMap { it.settings }.size, 1)
        }
        assertEquals(ModKeys[id], null)
    }

    fun `settings of a mod are with its keys and others follow`() {
        fun action(name: String): Setting = ActionSetting(name, title = name) { }
        val sections = ModSettings.sections(mapOf("Map" to "1.0"), mapOf("Map" to listOf(action("Options")), "sodium" to listOf(action("Sodium"))), mapOf("Map" to listOf(action("Key")), "Jetpack" to listOf(action("Hover"))))
        assertEquals(sections.map { section -> section.settings.map { it.name } }, listOf(listOf("Hover"), listOf("Options", "Key"), listOf("Sodium")))
    }

    fun `simple options of a mod are rows`() {
        var on = true
        var size = 2
        var saved = 0
        val flag = ConfigEntry("flag", "Flag", defaultValue = true, control = BooleanConfigControl, read = { on }, write = { on = it })
        val step = ConfigEntry("size", "Size", defaultValue = 2, control = CycleConfigControl(listOf(1, 2, 3)) { "${it}x" }, read = { size }, write = { size = it }, validate = { value, _ -> if (value == 3) "too large" else null })
        val (toggle, choice) = SchemaSettings.create(SettingsSchema("Test", listOf(flag, step)) { saved++ })!!
        (toggle as ToggleSetting).toggle()
        assertFalse(on)
        assertTrue(toggle.changed)
        (choice as ChoiceSetting<*>).move(1)
        assertEquals(size, 2, "not allowed")
        choice.move(-1)
        assertEquals(choice.value, "1x")
        choice.reset()
        assertEquals(size, 2)
        assertEquals(saved, 3)

        val text = ConfigEntry("text", "Text", defaultValue = "", control = TextConfigControl(), read = { "" }, write = { })
        assertEquals(SchemaSettings.create(SettingsSchema("Test", listOf(flag, text))), null)
    }
}
