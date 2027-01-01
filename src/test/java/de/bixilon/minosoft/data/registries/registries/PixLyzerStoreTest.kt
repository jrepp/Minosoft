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

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertContentEquals
import kotlin.test.assertNull

internal class PixLyzerStoreTest {
    @TempDir
    lateinit var store: Path
    private val hash = "a94a8fe5ccb19ba61c4c0873d391e987982fbbd3" // test

    private fun write(content: String) {
        val folder = Files.createDirectories(store.resolve("hash/a9"))
        Files.writeString(folder.resolve("$hash.mbf"), content)
    }

    @Test
    fun `not in the store`() {
        assertNull(PixLyzerStore.read(hash, store))
    }

    @Test
    fun `read by hash`() {
        write("test")
        assertContentEquals("test".toByteArray(), PixLyzerStore.read(hash, store))
    }

    @Test
    fun `content does not match hash`() {
        write("something else")
        assertNull(PixLyzerStore.read(hash, store))
    }
}
