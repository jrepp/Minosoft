/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import kotlin.test.*

class MekanismWindAnimationTest {
    @Test fun `source tick partial pause blacklist and skipped frame semantics remain exact`() {
        val animation=MekanismWindAnimation()
        assertEquals(animation.sample(.5,true,false),8f)
        assertEquals(animation.sample(1.0,true,false),16f)
        assertEquals(animation.sample(1.75,true,false),28f)
        assertEquals(animation.sample(100.0,true,false),32f,"Skipped ticks increment once, not by elapsed duration")
        assertEquals(animation.sample(100.75,false,false),44f,"Source adds partial tick even while dimension is blacklisted")
        assertEquals(animation.sample(101.0,false,false),32f)
        assertEquals(animation.sample(102.9,true,true),32f)
        assertEquals(animation.sample(103.0,true,false),48f)
        for(tick in 104..200) assertTrue(animation.sample(tick+.5,true,false) in 0f..<360f)
        for(tick in listOf(Double.NaN,Double.POSITIVE_INFINITY,-1.0,Double.MAX_VALUE)) assertFailsWith<IllegalArgumentException> { animation.sample(tick,true,false) }
    }

    @Test fun `synchronized source dimension list validates shape size and identifiers`() {
        fun config(list: String)="[generators.wind_generator]\nwindGenerationDimBlacklist=$list\n".toByteArray()
        assertEquals(MekanismGeneratorConfigurations.windBlacklist(config("[]")),emptySet())
        assertEquals(MekanismGeneratorConfigurations.windBlacklist(config("[\"minecraft:the_nether\"]")),setOf("minecraft:the_nether"))
        for(invalid in listOf("3","[3]","[\"not a dimension\"]","[\"minecraft:the_nether\",3]")) assertFailsWith<IllegalArgumentException> { MekanismGeneratorConfigurations.windBlacklist(config(invalid)) }
        assertFailsWith<IllegalArgumentException> { MekanismGeneratorConfigurations.windBlacklist(config(List(257) { "\"minecraft:overworld\"" }.joinToString(",","[","]"))) }
        assertFailsWith<IllegalArgumentException> { MekanismGeneratorConfigurations.windBlacklist(ByteArray(65_537)) }
    }

    @Test fun `source rotor overrides use eight boxes with static body and correct opposing blade angles`() {
        val boxes=MekanismWindParts.boxes
        assertEquals(boxes.size,21)
        assertEquals(boxes.count { it.name.startsWith("blade") },8)
        assertEquals(boxes.single { it.name=="blade2a" }.rotation.z,(-Math.PI/3).toFloat())
        assertEquals(boxes.single { it.name=="blade3a" }.rotation.z,(Math.PI/3).toFloat())
        assertEquals(boxes.flatMap { it.faces(de.bixilon.kmath.vec.vec2.f.Vec2f(128f),false) }.size,126)
    }
}
