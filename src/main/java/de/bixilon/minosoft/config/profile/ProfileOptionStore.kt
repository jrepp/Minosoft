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

package de.bixilon.minosoft.config.profile

import java.nio.file.Files
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.StandardCopyOption
import java.util.Properties

internal class ProfileOptionStore(
    id: String,
    defaults: Map<String, String>,
) {
    // Preserve the existing adapter settings and recipe bookmarks across upgrades.
    private val path = ProfileOptions.path.resolve("fabric-options").resolve("$id.properties")
    private val defaults = defaults.toMap()
    private val values = linkedMapOf<String, String>()

    init {
        require(ID_PATTERN.matches(id)) { "Invalid Profile option store id: $id" }
        require(this.defaults.size <= MAX_ENTRIES) { "Profile option store exceeds $MAX_ENTRIES entries." }
        require(this.defaults.keys.all(KEY_PATTERN::matches)) { "Profile option store contains an invalid key." }
        values.putAll(this.defaults)
        load()
    }

    @Synchronized
    fun boolean(key: String): Boolean = value(key).toBooleanStrictOrNull() ?: default(key).toBooleanStrict()

    @Synchronized
    fun integer(key: String): Int = value(key).toIntOrNull() ?: default(key).toInt()

    @Synchronized
    fun string(key: String): String = value(key)

    @Synchronized
    fun set(key: String, value: Boolean) = set(key, value.toString())

    @Synchronized
    fun set(key: String, value: Int) = set(key, value.toString())

    @Synchronized
    fun set(key: String, value: String) {
        require(value.length <= MAX_VALUE_LENGTH) { "Profile option value exceeds $MAX_VALUE_LENGTH characters." }
        default(key)
        values[key] = value
    }

    @Synchronized
    fun persist() {
        Files.createDirectories(path.parent)
        val properties = Properties()
        for ((key, value) in values) properties.setProperty(key, value)
        val temporary = Files.createTempFile(path.parent, "${path.fileName}.", ".tmp")
        try {
            Files.newOutputStream(temporary).use { properties.store(it, "Minosoft profile options") }
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private fun load() {
        if (!Files.isRegularFile(path)) return
        val properties = Properties()
        try {
            Files.newInputStream(path).use { input ->
                val bytes = input.readNBytes(MAX_FILE_BYTES + 1)
                if (bytes.size > MAX_FILE_BYTES) return
                properties.load(bytes.inputStream())
            }
        } catch (_: IllegalArgumentException) {
            // A malformed unicode escape must not prevent opening the inventory.
            return
        } catch (_: java.io.IOException) {
            return
        }
        for (key in defaults.keys) {
            properties.getProperty(key)?.takeIf { it.length <= MAX_VALUE_LENGTH }?.let { values[key] = it }
        }
    }

    private fun value(key: String): String = values[key] ?: default(key)

    private fun default(key: String): String = requireNotNull(defaults[key]) { "Unknown Profile option: $key" }

    companion object {
        private val ID_PATTERN = Regex("[a-z0-9][a-z0-9_-]{0,63}")
        private val KEY_PATTERN = Regex("[a-z0-9][a-z0-9_.-]{0,127}")
        private const val MAX_ENTRIES = 4_096
        private const val MAX_FILE_BYTES = 1024 * 1024
        const val MAX_VALUE_LENGTH = 16_384
    }
}
