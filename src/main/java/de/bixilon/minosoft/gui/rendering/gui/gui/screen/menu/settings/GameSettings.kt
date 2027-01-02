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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.minosoft.config.key.KeyBinding
import de.bixilon.minosoft.config.profile.profiles.audio.AudioProfile
import de.bixilon.minosoft.config.profile.profiles.block.BlockProfile
import de.bixilon.minosoft.config.profile.profiles.controls.ControlsProfile
import de.bixilon.minosoft.config.profile.profiles.gui.GUIProfile
import de.bixilon.minosoft.config.profile.profiles.session.SessionProfile
import de.bixilon.minosoft.config.profile.profiles.rendering.RenderingProfile
import de.bixilon.minosoft.data.registries.identified.Namespaces
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.ActionSetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.ChoiceSetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.KeySetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.RangeSetting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.Setting
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.SettingsSection
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.SettingsTab
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.ToggleSetting
import de.bixilon.minosoft.modding.api.input.ModKeys
import kotlin.math.roundToInt
import kotlin.reflect.KMutableProperty0

/** What the settings screen offers. Only things that take effect right away belong here. */
object GameSettings {
    const val VIDEO = "video"
    const val CONTROLS = "controls"
    const val AUDIO = "audio"
    const val INTERFACE = "interface"

    private const val MAX_VIEW_DISTANCE = 32
    private val TEST_SOUND = minecraft("entity.experience_orb.pickup")

    private val MOVEMENT = listOf("move_forward", "move_backwards", "move_left", "move_right", "move_jump", "move_sneak", "move_sprint", "move_double_tap_sprint", "move_change_fly", "move_fly_up", "move_fly_down", "move_start_elytra_fly")
    private val ACTIONS = listOf("attack", "use_item", "pick_item", "drop_item", "drop_item_stack", "swap_items", "local_inventory", "item_modes") + (1..9).map { "hotbar_slot_$it" }
    private val INTERFACE_KEYS = listOf("open_chat", "open_command_chat", "tab_list", "zoom", "camera_third_person", "stop_spectating", "take_screenshot", "toggle_fullscreen", "enable_hud")

    /** Without it there is no way out of a screen. */
    private const val BACK = "back"

    fun create(context: RenderContext): List<SettingsTab> {
        val profiles = context.session.profiles
        return listOf(
            video(profiles.rendering, profiles.block),
            SettingsTab(CONTROLS, listOf(mouse(profiles.controls)) + keys(context.input.bindings.defaults, profiles.controls)),
            audio(profiles.audio, context),
            userInterface(profiles.gui, profiles.session),
        )
    }

    private fun toggle(id: String, property: KMutableProperty0<Boolean>, default: Boolean) = ToggleSetting(id, property, default)
    private fun range(id: String, range: ClosedFloatingPointRange<Float>, step: Float, property: KMutableProperty0<Float>, default: Float, format: (Float) -> String) = RangeSetting(id, range.start, range.endInclusive, step, property::get, property::set, default, format)
    private fun range(id: String, range: IntRange, property: KMutableProperty0<Int>, default: Int, format: (Int) -> String) = RangeSetting(id, range.first.toFloat(), range.last.toFloat(), 1.0f, { property.get().toFloat() }, { property.set(it.roundToInt()) }, default.toFloat()) { format(it.roundToInt()) }

    private fun percent(value: Float) = "${(value * 100.0f).roundToInt()}%"
    private fun times(value: Float) = if (value % 1.0f == 0.0f) "${value.toInt()}x" else "${value}x"

    fun video(rendering: RenderingProfile, block: BlockProfile): SettingsTab {
        val default = RenderingProfile()
        val defaultBlock = BlockProfile()
        return SettingsTab(VIDEO, listOf(
            SettingsSection("view",
                range("video.view_distance", 2..MAX_VIEW_DISTANCE, block::viewDistance, defaultBlock.viewDistance) { "$it" },
                range("video.fov", 30.0f..110.0f, 1.0f, rendering.camera::fov, default.camera.fov) { "${it.roundToInt()}°" },
                toggle("video.dynamic_fov", rendering.camera::dynamicFOV, default.camera.dynamicFOV),
                toggle("video.shaking", rendering.camera.shaking::enabled, default.camera.shaking.enabled),
                toggle("video.fog", rendering.fog::enabled, default.fog.enabled),
            ),
            SettingsSection("light",
                range("video.brightness", 0.0f..1.0f, 0.05f, rendering.light::gamma, default.light.gamma, ::percent),
                range("video.player_light", 0.0f..0.3f, 0.05f, rendering.light::playerLightIntensity, default.light.playerLightIntensity, ::percent),
                toggle("video.fullbright", rendering.light::fullbright, default.light.fullbright),
                toggle("video.ambient_occlusion", rendering.light::ambientOcclusion, default.light.ambientOcclusion),
            ),
            SettingsSection("quality",
                ChoiceSetting("video.vsync", listOf(0, 1, 2), rendering.advanced::swapInterval, default.advanced.swapInterval) { Setting.text("video.vsync.$it") ?: "$it" },
                range("video.world_scale", 0.25f..2.0f, 0.05f, rendering.quality.resolution::worldScale, default.quality.resolution.worldScale, ::percent),
                toggle("video.clouds", rendering.sky.clouds::enabled, default.sky.clouds.enabled),
                toggle("video.sprites", rendering.animations::sprites, default.animations.sprites),
                toggle("video.biome_blending", rendering.biome.blending::enabled, default.biome.blending.enabled),
            ),
        ))
    }

    fun mouse(controls: ControlsProfile): SettingsSection {
        val default = ControlsProfile()
        return SettingsSection("mouse",
            range("controls.sensitivity", 0.1f..3.0f, 0.05f, controls.mouse::sensitivity, default.mouse.sensitivity, ::percent),
            range("controls.scroll_sensitivity", 0.1f..3.0f, 0.1f, controls.mouse::scrollSensitivity, default.mouse.scrollSensitivity, ::percent),
        )
    }

    fun key(name: ResourceLocation, default: KeyBinding, controls: ControlsProfile) = KeySetting(
        name, default,
        { controls.bindings[name] ?: default },
        { if (it == null) controls.bindings -= name else controls.bindings[name] = it },
        ModKeys[name]?.title,
    )

    fun keys(defaults: Map<ResourceLocation, KeyBinding>, controls: ControlsProfile): List<SettingsSection> {
        val settings = defaults.entries
            .filter { (name, _) -> name.namespace != Namespaces.MINOSOFT || name.path != BACK }
            .map { (name, default) ->
                key(name, default, controls)
            }
        val (own, mods) = settings.partition { it.binding.namespace == Namespaces.MINOSOFT && ModKeys[it.binding] == null }
        val (named, unnamed) = mods.partition { ModKeys[it.binding] != null }
        val byMod = named.groupBy { ModKeys[it.binding]!!.mod }.toSortedMap(String.CASE_INSENSITIVE_ORDER).map { (mod, keys) -> SettingsSection(mod, keys.sortedBy { it.name }) }
        val ownKeys = own.associateBy { it.binding.path }
        val known = (MOVEMENT + ACTIONS + INTERFACE_KEYS).toSet()

        return listOf(
            "movement" to MOVEMENT.mapNotNull(ownKeys::get),
            "actions" to ACTIONS.mapNotNull(ownKeys::get),
            "interface" to INTERFACE_KEYS.mapNotNull(ownKeys::get),
        ).sections() + byMod + listOf(
            "mods" to unnamed.sortedBy { it.binding.toString() },
            "debug" to own.filter { it.binding.path !in known }.sortedBy { it.name },
        ).sections()
    }

    private fun List<Pair<String, List<Setting>>>.sections() = filter { it.second.isNotEmpty() }.map { (id, settings) -> SettingsSection(id, *settings.toTypedArray()) }

    private fun audio(audio: AudioProfile, context: RenderContext): SettingsTab {
        val default = AudioProfile()
        val player = context.rendering.audioPlayer
        return SettingsTab(AUDIO, listOf(
            SettingsSection("sound",
                toggle("audio.enabled", audio::enabled, default.enabled),
                range("audio.volume", 0.0f..1.0f, 0.05f, audio.volume::master, default.volume.master, ::percent),
                toggle("audio.server", audio.types::packet, default.types.packet),
                toggle("audio.interface", audio.gui::enabled, default.gui.enabled),
                toggle("audio.buttons", audio.gui::button, default.gui.button),
            ),
            SettingsSection("output",
                toggle("audio.skip_loading", audio::skipLoading, default.skipLoading),
                ActionSetting("audio.test") { if (player.initialized) player.play(TEST_SOUND, null as Vec3d?, 1.0f, 1.0f) },
                ActionSetting("audio.stop") { if (player.initialized) player.stopAll() },
            ),
        ))
    }

    fun userInterface(gui: GUIProfile, session: SessionProfile): SettingsTab {
        val default = GUIProfile()
        return SettingsTab(INTERFACE, listOf(
            SettingsSection("size",
                ChoiceSetting("interface.scale", (2..10).map { it / 2.0f }, gui::scale, default.scale) { times(it) },
            ),
            SettingsSection("display",
                toggle("interface.crosshair", gui.hud.crosshair::complementaryColor, default.hud.crosshair.complementaryColor),
                toggle("interface.target", gui.hud.wawla::enabled, default.hud.wawla.enabled),
                toggle("interface.target_reach", gui.hud.wawla::limitReach, default.hud.wawla.limitReach),
                toggle("interface.target_identifier", gui.hud.wawla::identifier, default.hud.wawla.identifier),
            ),
            SettingsSection("chat",
                toggle("interface.chat_hidden", gui.chat::hidden, default.chat.hidden),
                range("interface.chat_width", 100.0f..500.0f, 10.0f, gui.chat::width, default.chat.width) { "${it.roundToInt()}" },
                range("interface.chat_height", 40.0f..500.0f, 10.0f, gui.chat::height, default.chat.height) { "${it.roundToInt()}" },
            ),
            SettingsSection("confirmation",
                toggle("interface.confirm_url", gui.confirmation::openURL, default.confirmation.openURL),
                toggle("interface.confirm_file", gui.confirmation::openFile, default.confirmation.openFile),
                toggle("interface.confirm_copy", gui.confirmation::copyToClipboard, default.confirmation.copyToClipboard),
                toggle("interface.confirm_message", gui.confirmation::sendMessage, default.confirmation.sendMessage),
            ),
            SettingsSection("reports",
                toggle("interface.report_pictures", session::reportPictures, SessionProfile().reportPictures),
            ),
        ))
    }
}
