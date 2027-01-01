/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.content

import kotlin.test.*

class ContentMiningPropertiesTest {
    @Test
    fun `original full and Kotlin default constructors remain linkable`() {
        val original = arrayOf(String::class.java,Boolean::class.javaPrimitiveType,Boolean::class.javaPrimitiveType,
            Map::class.java,Boolean::class.javaPrimitiveType,Int::class.javaPrimitiveType,Map::class.java,Boolean::class.javaPrimitiveType)
        val full = ContentDefinition::class.java.getConstructor(*original).newInstance("test:block",true,true,emptyMap<String,Any>(),false,0,null,false)
        assertNull(full.mining)
        val defaults = ContentDefinition::class.java.getConstructor(*original,Int::class.javaPrimitiveType,Class.forName("kotlin.jvm.internal.DefaultConstructorMarker"))
            .newInstance("test:block",true,true,null,false,0,null,false,248,null)
        assertNull(defaults.mining)
        assertEquals(defaults.blockProperties,emptyMap())
    }

    @Test
    fun `hardness rejects nonfinite invalid sentinel and excessive input`() {
        for (hardness in listOf(-1f,0f,2f,3.5f,1_000_000f)) ContentMiningProperties(hardness,true)
        for (hardness in listOf(Float.NaN,Float.NEGATIVE_INFINITY,Float.POSITIVE_INFINITY,-2f,-.5f,1_000_001f)) {
            assertFailsWith<IllegalArgumentException> { ContentMiningProperties(hardness,true) }
        }
        assertFailsWith<IllegalArgumentException> { ContentDefinition("test:item",false,true,mining=ContentMiningProperties(1f,false)) }
    }
}
