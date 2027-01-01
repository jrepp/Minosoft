/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.commands.parser.brigadier.string.StringParser
import de.bixilon.minosoft.commands.parser.factory.ExternalArgumentDecoders
import de.bixilon.minosoft.commands.parser.minosoft.enums.ChoiceParser

/** The pinned upstream ModIdArgument is an unquoted word with no wire properties. */
object NeoForgeCommandArguments {
    fun register(owner: String): AutoCloseable = ExternalArgumentDecoders.registry.register(owner) { type, buffer ->
        if (type.namespace != "neoforge") null else {
            require(buffer.session.version.name == "1.20.4") { "Unsupported NeoForge argument protocol." }
            when (type.toString()) {
                "neoforge:modid" -> StringParser()
                "neoforge:enum" -> {
                    val name = buffer.readString()
                    require(name == "net.neoforged.fml.config.ModConfig\$Type") { "Unsupported NeoForge enum class: $name" }
                    ChoiceParser(listOf("COMMON", "CLIENT", "SERVER"))
                }
                else -> throw IllegalArgumentException("Unsupported NeoForge command argument: $type")
            }
        }
    }
}
