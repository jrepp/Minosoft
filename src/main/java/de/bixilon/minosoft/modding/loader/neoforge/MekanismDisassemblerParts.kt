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

internal object MekanismDisassemblerParts {
    // ModelAtomicDisassembler.java SHA-256 ba2525036bec38c275f30e16fd607c56b72a9d92fce3b27e54f58ebae5b0fda3
    val boxes = listOf(
        MekanismJavaBox("handle", Vec3f(0f, -1f, -3f), Vec3f(1f, 16f, 1f), Vec2f(0f, 10f)),
        MekanismJavaBox("handleTop", Vec3f(-0.5f, -3.5f, -3.5f), Vec3f(2f, 5f, 2f), Vec2f(34f, 9f)),
        MekanismJavaBox("bladeBack", Vec3f(0f, -4f, -4f), Vec3f(1f, 2f, 10f), Vec2f(42f, 0f)),
        MekanismJavaBox("head", Vec3f(-5f, -5.7f, -5.5f), Vec3f(3f, 3f, 6f), Vec2f(24f, 0f), rotation=Vec3f(0f, 0f, 0.7853982f)),
        MekanismJavaBox("neck", Vec3f(-0.5f, -6f, -7f), Vec3f(2f, 2f, 8f), Vec2f(0f, 0f)),
        MekanismJavaBox("bladeFrontUpper", Vec3f(0f, -0.5333334f, -9.6f), Vec3f(1f, 3f, 1f), Vec2f(60f, 0f), rotation=Vec3f(-0.7853982f, 0f, 0f)),
        MekanismJavaBox("bladeFrontLower", Vec3f(0f, -9.58f, -4f), Vec3f(1f, 5f, 2f), Vec2f(58f, 0f), rotation=Vec3f(0.7853982f, 0f, 0f), deformation=0.01f),
        MekanismJavaBox("neckAngled", Vec3f(-0.5f, -8.2f, -2.5f), Vec3f(2f, 1f, 1f), Vec2f(12f, 0f), rotation=Vec3f(0.7853982f, 0f, 0f)),
        MekanismJavaBox("bladeFrontConnector", Vec3f(0f, -2.44f, -6.07f), Vec3f(1f, 2f, 3f), Vec2f(56f, 0f)),
        MekanismJavaBox("bladeHolderBack", Vec3f(-0.5f, -4.5f, 3.5f), Vec3f(2f, 1f, 1f), Vec2f(42f, 14f)),
        MekanismJavaBox("bladeHolderMain", Vec3f(-0.5f, -3.5f, -1.5f), Vec3f(2f, 1f, 4f), Vec2f(30f, 16f)),
        MekanismJavaBox("bladeHolderFront", Vec3f(-0.5f, -4.5f, 1.5f), Vec3f(2f, 1f, 1f), Vec2f(42f, 12f)),
        MekanismJavaBox("rearBar", Vec3f(0f, -5.3f, 0f), Vec3f(1f, 1f, 7f), Vec2f(4f, 10f)),
        MekanismJavaBox("bladeBackSmall", Vec3f(0f, -4f, 6f), Vec3f(1f, 1f, 1f), Vec2f(60f, 0f)),
        MekanismJavaBox("handleBase", Vec3f(-0.5f, 15f, -3.5f), Vec3f(2f, 4f, 2f), Vec2f(26f, 9f)),
        MekanismJavaBox("handleTopBack", Vec3f(0f, -2f, -2f), Vec3f(1f, 4f, 1f), Vec2f(37f, 0f)),
    )
    val bladeNames = setOf("bladeFrontConnector", "bladeBack", "bladeFrontUpper", "bladeFrontLower", "bladeBackSmall")
}
