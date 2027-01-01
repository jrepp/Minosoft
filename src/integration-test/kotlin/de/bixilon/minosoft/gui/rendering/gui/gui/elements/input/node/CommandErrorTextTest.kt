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

package de.bixilon.minosoft.gui.rendering.gui.gui.elements.input.node

import de.bixilon.minosoft.commands.errors.ExpectedArgumentError
import de.bixilon.minosoft.commands.errors.literal.InvalidLiteralArgumentError
import de.bixilon.minosoft.commands.errors.literal.TrailingTextError
import de.bixilon.minosoft.commands.util.CommandReader
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["gui"])
class CommandErrorTextTest {
    private fun reader(text: String, pointer: Int) = CommandReader(text).apply { this.pointer = pointer }

    fun `trailing text`() = assertEquals(CommandErrorText.describe(TrailingTextError(reader("/seed abc", 6))), "Trailing text: abc")

    fun incomplete() = assertEquals(CommandErrorText.describe(ExpectedArgumentError(reader("/give", 5))), "The command is not complete")

    fun `no command error`() = assertEquals(CommandErrorText.describe(IllegalStateException("Broken")), "Broken")
}
