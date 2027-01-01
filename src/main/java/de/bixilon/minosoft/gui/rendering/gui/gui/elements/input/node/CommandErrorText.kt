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

import de.bixilon.minosoft.commands.errors.DeadEndError
import de.bixilon.minosoft.commands.errors.ExpectedArgumentError
import de.bixilon.minosoft.commands.errors.ReaderError
import de.bixilon.minosoft.commands.errors.literal.ExpectedLiteralArgument
import de.bixilon.minosoft.commands.errors.literal.InvalidLiteralArgumentError
import de.bixilon.minosoft.data.text.ChatComponent
import de.bixilon.minosoft.data.text.TextComponent
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme

/** What is wrong with a command, in words for players. */
object CommandErrorText {
    private val WORDS = Regex("(?<=[a-z])(?=[A-Z])")

    fun describe(error: Throwable): String {
        if (error !is ReaderError) return error.message ?: error::class.java.simpleName
        val input = error.reader.string
        val at = input.substring(error.start.coerceIn(0, input.length), error.end.coerceIn(error.start.coerceIn(0, input.length), input.length)).trim()
        return when {
            incomplete(error) -> "The command is not complete"
            error is InvalidLiteralArgumentError && input.substring(0, error.start.coerceIn(0, input.length)).trim().trimStart('/').isEmpty() -> "Unknown command: $at"
            else -> {
                val name = error::class.java.simpleName.removeSuffix("Error").removeSuffix("Argument").split(WORDS).joinToString(" ") { it.lowercase() }.replaceFirstChar { it.uppercase() }
                if (at.isEmpty()) name else "$name: $at"
            }
        }
    }

    private fun incomplete(error: Throwable) = error is ExpectedArgumentError || error is ExpectedLiteralArgument || error is DeadEndError

    /** An unfinished command is no mistake, one is just not done typing. */
    fun of(error: Throwable): ChatComponent = TextComponent(describe(error)).color(if (incomplete(error)) GuiTheme.TEXT_MUTED else GuiTheme.DANGER)
}
