/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.commands.parser.minosoft.enums

import de.bixilon.minosoft.commands.parser.ArgumentParser
import de.bixilon.minosoft.commands.suggestion.Suggestion
import de.bixilon.minosoft.commands.suggestion.util.SuggestionUtil
import de.bixilon.minosoft.commands.util.CommandReader

/** A finite case-sensitive word vocabulary, independent of any upstream Java enum class. */
class ChoiceParser(choices: List<String>) : ArgumentParser<String> {
    override val examples: List<String> = choices.toList()
    private val accepted = examples.toSet()

    init {
        require(examples.size in 1..256 && accepted.size == examples.size) { "Invalid choice vocabulary size." }
        require(examples.all { it.length in 1..256 && it.all { char -> char.isLetterOrDigit() || char == '_' } }) { "Invalid choice word." }
    }

    override fun parse(reader: CommandReader): String {
        val result = reader.readResult { reader.readUnquotedString() }
        return result.result?.takeIf { it in accepted } ?: throw EnumParseError(reader, result)
    }

    override fun getSuggestions(reader: CommandReader): Collection<Suggestion> {
        val result = reader.readResult { reader.readUnquotedString() }
        return SuggestionUtil.suggest(examples, result, true).orEmpty()
    }
}
