/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class MekanismSecurityConfigurationsTest {
    @Test fun `synchronized protection accepts only explicit booleans`() {
        for(enabled in listOf(true,false)) assertEquals(enabled,MekanismSecurityConfigurations.decode("[general.security]\nallowProtection=$enabled".encodeToByteArray()))
        for(value in listOf("1","-1","\"true\"","[]","{}")) assertFails { MekanismSecurityConfigurations.decode("[general.security]\nallowProtection=$value".encodeToByteArray()) }
        assertFails { MekanismSecurityConfigurations.decode("[general.security]\nopsBypassRestrictions=false".encodeToByteArray()) }
    }
    @Test fun `duplicate oversized and deeply nested protection documents reject`() {
        assertFails { MekanismSecurityConfigurations.decode("[general.security]\nallowProtection=true\nallowProtection=false".encodeToByteArray()) }
        assertFails { MekanismSecurityConfigurations.decode(ByteArray(65537)) }
        assertFails { MekanismSecurityConfigurations.decode(("[general.security]\nallowProtection=true\nextra="+"[".repeat(12)+"1"+"]".repeat(12)).encodeToByteArray()) }
    }
}
