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

/** Source ModelPartData, in model pixels and radians. No original Java classes are linked. */
internal object MekanismGearParts {
    // ModelScubaTank.java SHA-256 ccc40a77e70ba3e6153bac0f725356589e457b2b0368b888aae768265f211b02
    val scubaTank = listOf(
        MekanismJavaBox("tankL", Vec3f(-1f, 2f, 4f), Vec3f(3f, 7f, 3f), Vec2f(23f, 54f), Vec3f(0f, 0f, 0f), Vec3f(-0.244346f, 0.523599f, 0f), false),
        MekanismJavaBox("tankR", Vec3f(-2f, 2f, 4f), Vec3f(3f, 7f, 3f), Vec2f(23f, 54f), Vec3f(0f, 0f, 0f), Vec3f(-0.244346f, -0.523599f, 0f), false),
        MekanismJavaBox("tankDock", Vec3f(-2f, 5f, 1f), Vec3f(4f, 4f, 5f), Vec2f(0f, 55f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("capL", Vec3f(-0.5f, 1f, 4.5f), Vec3f(2f, 1f, 2f), Vec2f(23f, 51f), Vec3f(0f, 0f, 0f), Vec3f(-0.244346f, 0.523599f, 0f), false),
        MekanismJavaBox("capR", Vec3f(-1.5f, 1f, 4.5f), Vec3f(2f, 1f, 2f), Vec2f(23f, 51f), Vec3f(0f, 0f, 0f), Vec3f(-0.244346f, -0.523599f, 0f), false),
        MekanismJavaBox("tankBridge", Vec3f(-1f, 3f, -1.5f), Vec3f(2f, 5f, 3f), Vec2f(0f, 47f), Vec3f(0f, 0f, 0f), Vec3f(0.593412f, 0f, 0f), false),
        MekanismJavaBox("tankPipeLower", Vec3f(-0.5f, 2f, 3f), Vec3f(1f, 4f, 1f), Vec2f(0f, 37f), Vec3f(0f, 0f, 0f), Vec3f(0.20944f, 0f, 0f), false),
        MekanismJavaBox("tankPipeUpper", Vec3f(-0.5f, 1f, 1.5f), Vec3f(1f, 1f, 3f), Vec2f(4f, 38f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("tankBackBrace", Vec3f(-3f, 2f, 0.5f), Vec3f(6f, 3f, 2f), Vec2f(0f, 42f), Vec3f(0f, 0f, 0f), Vec3f(0.244346f, 0f, 0f), false),
    )

    // ModelFreeRunners.java SHA-256 aacb33ee0d1bf64d14154aac5e05fe20c6ea1eb51798025cbe4901840c038eab
    val freeRunners = listOf(
        MekanismJavaBox("SpringL", Vec3f(1.5f, 18f, 0f), Vec3f(1f, 6f, 1f), Vec2f(8f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0.10472f, 0f, 0f), false),
        MekanismJavaBox("SpringR", Vec3f(-2.5f, 18f, 0f), Vec3f(1f, 6f, 1f), Vec2f(8f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0.10472f, 0f, 0f), false),
        MekanismJavaBox("BraceL", Vec3f(0.2f, 18f, -0.8f), Vec3f(4f, 2f, 3f), Vec2f(12f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("BraceR", Vec3f(-4.2f, 18f, -0.8f), Vec3f(4f, 2f, 3f), Vec2f(12f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("SupportL", Vec3f(1f, 16.5f, -4.2f), Vec3f(2f, 4f, 2f), Vec2f(0f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0.296706f, 0f, 0f), false),
        MekanismJavaBox("SupportR", Vec3f(-3f, 16.5f, -4.2f), Vec3f(2f, 4f, 2f), Vec2f(0f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0.296706f, 0f, 0f), false),
    )

    // ModelArmoredFreeRunners.java SHA-256 6c2a48b0400689525e4e0325f6372a1431592f1213ba304d092ed58a1477dd75
    val armoredFreeRunners = listOf(
        MekanismJavaBox("PlateL", Vec3f(0.5f, 21f, -3f), Vec3f(3f, 2f, 1f), Vec2f(0f, 11f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), true),
        MekanismJavaBox("PlateL", Vec3f(0.5f, 17f, -3f), Vec3f(3f, 1f, 1f), Vec2f(0f, 7f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), true),
        MekanismJavaBox("PlateR", Vec3f(-3.5f, 21f, -3f), Vec3f(3f, 2f, 1f), Vec2f(0f, 11f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("PlateR", Vec3f(-3.5f, 17f, -3f), Vec3f(3f, 1f, 1f), Vec2f(0f, 7f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("TopPlateL", Vec3f(0f, 0f, -0.25f), Vec3f(2f, 2f, 1f), Vec2f(12f, 7f), Vec3f(1f, 16f, -2f), Vec3f(-0.7854f, 0f, 0f), true),
        MekanismJavaBox("TopPlateR", Vec3f(-2f, 0f, -0.25f), Vec3f(2f, 2f, 1f), Vec2f(12f, 7f), Vec3f(-1f, 16f, -2f), Vec3f(-0.7854f, 0f, 0f), false),
        MekanismJavaBox("ConnectionL", Vec3f(2.5f, 18f, -3f), Vec3f(1f, 3f, 1f), Vec2f(8f, 7f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), true),
        MekanismJavaBox("ConnectionL", Vec3f(0.5f, 18f, -3f), Vec3f(1f, 3f, 1f), Vec2f(8f, 7f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), true),
        MekanismJavaBox("ConnectionR", Vec3f(-1.5f, 18f, -3f), Vec3f(1f, 3f, 1f), Vec2f(8f, 7f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("ConnectionR", Vec3f(-3.5f, 18f, -3f), Vec3f(1f, 3f, 1f), Vec2f(8f, 7f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("ArmoredBraceL", Vec3f(0.2f, 17f, -2.3f), Vec3f(4f, 1f, 1f), Vec2f(10f, 12f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("ArmoredBraceL", Vec3f(0.2f, 21f, -2.3f), Vec3f(4f, 1f, 3f), Vec2f(8f, 10f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("ArmoredBraceR", Vec3f(-4.2f, 17f, -2.3f), Vec3f(4f, 1f, 1f), Vec2f(10f, 12f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), true),
        MekanismJavaBox("ArmoredBraceR", Vec3f(-4.2f, 21f, -2.3f), Vec3f(4f, 1f, 3f), Vec2f(8f, 10f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), true),
        MekanismJavaBox("BatteryL", Vec3f(1.5f, 18f, -3f), Vec3f(1f, 2f, 1f), Vec2f(22f, 11f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("BatteryR", Vec3f(-2.5f, 18f, -3f), Vec3f(1f, 2f, 1f), Vec2f(22f, 11f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
    )

    // ModelFlamethrower.java SHA-256 51c2c808c6832d0dbc14ef5dbe1f15914bbd30d389d01d2b5cfa219ac4c9b0b6
    val flamethrower = listOf(
        MekanismJavaBox("RingBottom", Vec3f(0f, 0f, 0f), Vec3f(3f, 1f, 3f), Vec2f(19f, 14f), Vec3f(-2f, 19.5f, 1.5f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("RingTop", Vec3f(0f, 0f, 0f), Vec3f(3f, 1f, 3f), Vec2f(19f, 14f), Vec3f(-2f, 13.5f, 1.46667f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("Ring", Vec3f(0f, 0f, 0f), Vec3f(5f, 6f, 4f), Vec2f(0f, 14f), Vec3f(-3f, 14f, 1f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("Axle", Vec3f(0f, 0f, 0f), Vec3f(4f, 4f, 7f), Vec2f(32f, 12f), Vec3f(-2.5f, 15f, -6.5f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("AxleBLeft", Vec3f(-0.5f, -0.5f, 0f), Vec3f(1f, 1f, 8f), Vec2f(0f, 25f), Vec3f(-2f, 19f, -7f), Vec3f(0f, 0f, 0.20944f), false),
        MekanismJavaBox("AxleBRight", Vec3f(-0.5f, -0.5f, 0f), Vec3f(1f, 1f, 8f), Vec2f(0f, 25f), Vec3f(1f, 19f, -7f), Vec3f(0.0174533f, 0f, -0.20944f), false),
        MekanismJavaBox("AxleTRight", Vec3f(-0.5f, -0.5f, 0f), Vec3f(1f, 1f, 8f), Vec2f(0f, 25f), Vec3f(1f, 15f, -7f), Vec3f(0f, 0f, 0.20944f), false),
        MekanismJavaBox("AxleTLeft", Vec3f(-0.5f, -0.5f, 0f), Vec3f(1f, 1f, 8f), Vec2f(0f, 25f), Vec3f(-2f, 15f, -7f), Vec3f(0f, 0f, -0.20944f), false),
        MekanismJavaBox("Grasp", Vec3f(0f, 0f, 0f), Vec3f(2f, 1f, 1f), Vec2f(24f, 19f), Vec3f(-1.5f, 13f, -1.1f), Vec3f(0.780751f, 0f, 0f), false),
        MekanismJavaBox("GraspRod", Vec3f(0f, 0f, 0f), Vec3f(1f, 3f, 1f), Vec2f(19f, 19f), Vec3f(-1f, 13f, -1f), Vec3f(0.223072f, 0f, 0f), false),
        MekanismJavaBox("SupportCenter", Vec3f(0f, 0f, 0f), Vec3f(2f, 1f, 6f), Vec2f(0f, 40f), Vec3f(-1.5f, 12.4f, 6.6f), Vec3f(-0.111536f, 0f, 0f), false),
        MekanismJavaBox("SupportFront", Vec3f(0f, 0f, 0f), Vec3f(1f, 1f, 4f), Vec2f(19f, 24f), Vec3f(-1f, 13.1f, 12.5f), Vec3f(-1.22689f, 0f, 0f), false),
        MekanismJavaBox("SupportRear", Vec3f(0f, 0f, 0f), Vec3f(3f, 1f, 3f), Vec2f(0f, 35f), Vec3f(-2f, 14f, 4f), Vec3f(0.542498f, 0f, 0f), false),
        MekanismJavaBox("LargeBarrel", Vec3f(0f, 0f, 0f), Vec3f(2f, 3f, 7f), Vec2f(19f, 48f), Vec3f(-1.5f, 16f, 4f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("LargeBarrelDecor", Vec3f(0f, 0f, 0f), Vec3f(3f, 3f, 6f), Vec2f(0f, 48f), Vec3f(-2f, 15f, 4f), Vec3f(-0.111536f, 0f, 0f), false),
        MekanismJavaBox("LargeBarrelDecor2", Vec3f(0f, 0f, 0f), Vec3f(4f, 2f, 4f), Vec2f(17f, 41f), Vec3f(-2.5f, 16f, 4f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("Barrel", Vec3f(0f, 0f, 0f), Vec3f(2f, 2f, 8f), Vec2f(19f, 30f), Vec3f(-1.5f, 16.5f, 11f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("BarrelRing", Vec3f(0f, 0f, 0f), Vec3f(3f, 3f, 1f), Vec2f(30f, 25f), Vec3f(-2f, 16f, 13f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("BarrelRing2", Vec3f(0f, 0f, 0f), Vec3f(3f, 3f, 1f), Vec2f(30f, 25f), Vec3f(-2f, 16f, 17f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("Flame", Vec3f(0f, 0f, 0f), Vec3f(1f, 1f, 2f), Vec2f(38f, 0f), Vec3f(-1f, 19.5f, 19f), Vec3f(0.706394f, 0f, 0f), false),
        MekanismJavaBox("FlameStrut", Vec3f(0f, 0f, 0f), Vec3f(2f, 1f, 3f), Vec2f(27f, 0f), Vec3f(-1.46667f, 18.5f, 17f), Vec3f(-0.26025f, 0f, 0f), false),
        MekanismJavaBox("HydrogenDecor", Vec3f(0f, 0f, 0f), Vec3f(3f, 1f, 5f), Vec2f(27f, 5f), Vec3f(1.5f, 15.6667f, -4.93333f), Vec3f(0f, 0f, 0.443871f), false),
        MekanismJavaBox("Hydrogen", Vec3f(0f, 0f, 0f), Vec3f(3f, 3f, 10f), Vec2f(0f, 0f), Vec3f(1.5f, 16f, -5.5f), Vec3f(0f, 0f, 0.443871f), false),
    )

}
