/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * Geometry adapted from Mekanism b66db9e2592b7f848b1379521926c3e17a965223.
 * MIT License
 * 
 * Copyright (c) 2017-2023 Aidan C. Brady
 * 
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 * 
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 * 
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 * 
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f

/** Source wind item pose at angle zero; rotor rotations reflect render() overrides. */
internal object MekanismWindParts {
    // ModelWindGenerator.java SHA-256 b13225c946273070afef8c579d3b42476c111cc08ad0b7f39dc9991236447991
    val boxes = listOf(
        MekanismJavaBox("head", Vec3f(-3.5f, -3.5f, 0f), Vec3f(7f, 7f, 9f), Vec2f(20f, 0f), Vec3f(0f, -48f, -4f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("plateConnector2", Vec3f(0f, 0f, 0f), Vec3f(6f, 6f, 10f), Vec2f(42f, 34f), Vec3f(-3f, 13f, -7f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("plateConnector", Vec3f(0f, 0f, 0f), Vec3f(4f, 2f, 2f), Vec2f(0f, 75f), Vec3f(-2f, 19f, -5.5f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("plate", Vec3f(0f, 0f, 0f), Vec3f(8f, 8f, 1f), Vec2f(42f, 25f), Vec3f(-4f, 12f, -8f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("bladeCap", Vec3f(-1f, -1f, -8f), Vec3f(2f, 2f, 1f), Vec2f(22f, 0f), Vec3f(0f, -48f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("bladeCenter", Vec3f(-2f, -2f, -7f), Vec3f(4f, 4f, 3f), Vec2f(20f, 25f), Vec3f(0f, -48f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("baseRim", Vec3f(0f, 0f, 0f), Vec3f(12f, 2f, 12f), Vec2f(26f, 50f), Vec3f(-6f, 21f, -6f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("base", Vec3f(0f, 0f, 0f), Vec3f(16f, 2f, 16f), Vec2f(10f, 64f), Vec3f(-8f, 22f, -8f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("wire", Vec3f(-1f, 0f, -1.1f), Vec3f(2f, 65f, 2f), Vec2f(74f, 0f), Vec3f(0f, -46f, -1.5f), Vec3f(-0.0349066f, 0f, 0f), false),
        MekanismJavaBox("rearPlate1", Vec3f(-2.5f, -6f, 0f), Vec3f(5f, 6f, 3f), Vec2f(20f, 16f), Vec3f(0f, -44.5f, 4f), Vec3f(0.122173f, 0f, 0f), false),
        MekanismJavaBox("rearPlate2", Vec3f(-1.5f, -5f, -1f), Vec3f(3f, 5f, 2f), Vec2f(36f, 16f), Vec3f(0f, -45f, 7f), Vec3f(0.2094395f, 0f, 0f), false),
        MekanismJavaBox("blade1a", Vec3f(-1f, -32f, 0f), Vec3f(2f, 32f, 1f), Vec2f(20f, 32f), Vec3f(0f, -48f, -5.99f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("blade2a", Vec3f(-1f, 0f, 0f), Vec3f(2f, 32f, 1f), Vec2f(20f, 32f), Vec3f(0f, -48f, -6f), Vec3f(0f, 0f, -1.04719755f), false),
        MekanismJavaBox("blade3a", Vec3f(-1f, 0f, 0f), Vec3f(2f, 32f, 1f), Vec2f(20f, 32f), Vec3f(0f, -48f, -6f), Vec3f(0f, 0f, 1.04719755f), false),
        MekanismJavaBox("blade1b", Vec3f(-2f, -28f, 0f), Vec3f(2f, 28f, 1f), Vec2f(26f, 32f), Vec3f(0f, -48f, -6f), Vec3f(0f, 0f, 0.0349066f), false),
        MekanismJavaBox("blade2b", Vec3f(0f, 0f, 0f), Vec3f(2f, 28f, 1f), Vec2f(26f, 32f), Vec3f(0f, -48f, -6.01f), Vec3f(0f, 0f, -1.01229095f), false),
        MekanismJavaBox("blade3b", Vec3f(0f, 0f, 0f), Vec3f(2f, 28f, 1f), Vec2f(26f, 32f), Vec3f(0f, -48f, -6.01f), Vec3f(0f, 0f, 1.08210415f), false),
        MekanismJavaBox("post1a", Vec3f(-2.5f, 0f, -2.5f), Vec3f(5f, 68f, 5f), Vec2f(0f, 0f), Vec3f(0f, -46f, 0f), Vec3f(-0.0349066f, 0f, 0.0349066f), false),
        MekanismJavaBox("post1b", Vec3f(-2.5f, 0f, -2.5f), Vec3f(5f, 68f, 5f), Vec2f(0f, 0f), Vec3f(0f, -46f, 0f), Vec3f(0.0349066f, 0f, -0.0349066f), false),
        MekanismJavaBox("post1c", Vec3f(-2.5f, 0f, -2.5f), Vec3f(5f, 68f, 5f), Vec2f(0f, 0f), Vec3f(0f, -46f, 0f), Vec3f(0.0347321f, 0f, 0.0347321f), false),
        MekanismJavaBox("post1d", Vec3f(-2.5f, 0f, -2.5f), Vec3f(5f, 68f, 5f), Vec2f(0f, 0f), Vec3f(0f, -46f, 0f), Vec3f(-0.0347321f, 0f, -0.0347321f), false),
    )
}
