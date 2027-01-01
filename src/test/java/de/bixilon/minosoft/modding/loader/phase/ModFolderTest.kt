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

package de.bixilon.minosoft.modding.loader.phase

import de.bixilon.minosoft.terminal.RunConfiguration
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.assertEquals

class ModFolderTest {

    @Test
    fun `mods are in the home folder that was chosen later`(@TempDir home: Path) {
        val phase = LoadingPhase("pre")
        val previous = RunConfiguration.home
        RunConfiguration.home = home
        try {
            assertEquals(home.resolve("mods").resolve("pre").toFile(), phase.path)
        } finally {
            RunConfiguration.home = previous
        }
    }
}
