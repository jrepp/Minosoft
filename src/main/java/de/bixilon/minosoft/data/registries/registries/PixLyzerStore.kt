/*
 * Minosoft
 * Copyright (C) 2020-2026 Moritz Zwerger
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

package de.bixilon.minosoft.data.registries.registries

import de.bixilon.kutil.array.ByteArrayUtil.toHex
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/**
 * The PixLyzer data that was generated on this computer. PixLyzer writes to the same folder.
 * Data is referred to by its SHA-1, `index.json` in there says which one is the current of a minecraft version.
 */
object PixLyzerStore {
    const val ENVIRONMENT = "PIXLYZER_DATA"

    val path: Path
        get() = System.getenv(ENVIRONMENT)?.takeIf { it.isNotBlank() }?.let { Path.of(it) }
            ?: Path.of(System.getProperty("user.home"), ".local", "share", "pixlyzer")

    fun read(hash: String, store: Path = path): ByteArray? {
        val file = store.resolve("hash").resolve(hash.substring(0, 2)).resolve("$hash.mbf")
        if (!Files.isRegularFile(file)) return null
        val data = Files.readAllBytes(file)
        val actual = MessageDigest.getInstance("SHA-1").digest(data).toHex()
        if (actual != hash) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Ignoring corrupt pixlyzer data $file (hash=$actual)" }
            return null
        }
        return data
    }
}
