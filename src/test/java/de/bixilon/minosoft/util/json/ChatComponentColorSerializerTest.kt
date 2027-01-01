/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.util.json

import de.bixilon.minosoft.assets.properties.manager.AssetsManagerProperties
import de.bixilon.minosoft.data.text.ChatComponent
import kotlin.test.Test
import kotlin.test.assertEquals

class ChatComponentColorSerializerTest {
    @Test
    fun `resource pack descriptions accept structured JSON and translations`() {
        val resource = Jackson.MAPPER.readValue("""{"pack":{"pack_format":26,"description":{"text":"Machine ","extra":[{"text":"resources","color":"red"}]}}}""", AssetsManagerProperties::class.java)
        assertEquals("Machine resources", resource.pack.description.message)
        val translated = Jackson.MAPPER.readValue("""{"pack":{"pack_format":26,"description":{"translate":"constants.mekanism.pack_description"},"supported_formats":[22,26]}}""", AssetsManagerProperties::class.java)
        assertEquals(26, translated.pack.format)
        // Pack metadata can be read before the pack's translation catalog loads.
        assertEquals(ChatComponent.EMPTY, translated.pack.description)
    }

    @Test
    fun `legacy strings and component arrays still deserialize`() {
        assertEquals("Legacy", Jackson.MAPPER.readValue("\"§cLegacy\"", ChatComponent::class.java).message)
        assertEquals("FirstSecond", Jackson.MAPPER.readValue("""[{"text":"First"},{"text":"Second"}]""", ChatComponent::class.java).message)
    }
}
