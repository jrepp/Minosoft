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

/** Pinned mask and jetpack ModelPartData. Armored extra parts include their source -1 pixel Z offset. */
internal object MekanismGlassGearParts {
    // ModelScubaMask.java SHA-256 102a88f71a6a750e3d587cd5ee83c2d2283b02c793f0c9fe2038094a0ea1ae36
    val scubaMask = listOf(
        MekanismJavaBox("helmetFeed", Vec3f(-2f, -2f, 2f), Vec3f(4f, 3f, 4f), Vec2f(88f, 43f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("tubeBack", Vec3f(-4.5f, -1f, 4.5f), Vec3f(9f, 1f, 1f), Vec2f(106f, 50f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("tubeL", Vec3f(4.5f, -1f, -4.5f), Vec3f(1f, 1f, 9f), Vec2f(106f, 54f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("tubeR", Vec3f(-5.5f, -1f, -4.5f), Vec3f(1f, 1f, 9f), Vec2f(106f, 54f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("tubeFront", Vec3f(-4.5f, -1f, -5.5f), Vec3f(9f, 1f, 1f), Vec2f(106f, 50f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("mouthIntake", Vec3f(-1.5f, -0.7f, -6f), Vec3f(3f, 2f, 3f), Vec2f(118f, 42f), Vec3f(0f, -2f, 0f), Vec3f(0.20944f, 0f, 0f), false),
        MekanismJavaBox("finUpperR", Vec3f(-6f, -7.5f, -3.3f), Vec3f(1f, 2f, 12f), Vec2f(78f, 50f), Vec3f(0f, 0f, 0f), Vec3f(0.0698132f, 0f, 0f), false),
        MekanismJavaBox("finUpperL", Vec3f(5f, -7.5f, -3.3f), Vec3f(1f, 2f, 12f), Vec2f(78f, 50f), Vec3f(0f, 0f, 0f), Vec3f(0.0698132f, 0f, 0f), false),
        MekanismJavaBox("finMidR", Vec3f(-7.5f, -6f, -1f), Vec3f(2f, 2f, 5f), Vec2f(72f, 34f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("finMidL", Vec3f(5.5f, -6f, -1f), Vec3f(2f, 2f, 5f), Vec2f(72f, 34f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("finBack", Vec3f(-1f, -9.6f, 2.5f), Vec3f(2f, 10f, 3f), Vec2f(80f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("topPlate", Vec3f(-3f, -10f, -2f), Vec3f(6f, 2f, 6f), Vec2f(104f, 34f), Vec3f(0f, 0f, 0f), Vec3f(0.139626f, 0f, 0f), false),
        MekanismJavaBox("filterL", Vec3f(3.4f, -1.8f, -5f), Vec3f(2f, 3f, 3f), Vec2f(108f, 42f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0.383972f, 0.506146f), false),
        MekanismJavaBox("filterR", Vec3f(-5.4f, -1.8f, -5f), Vec3f(2f, 3f, 3f), Vec2f(108f, 42f), Vec3f(0f, 0f, 0f), Vec3f(0f, -0.383972f, -0.506146f), false),
        MekanismJavaBox("filterPipeLower", Vec3f(-3f, 1f, -5f), Vec3f(5f, 1f, 1f), Vec2f(92f, 41f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("filterPipeUpper", Vec3f(-0.5f, 0f, -5f), Vec3f(1f, 1f, 1f), Vec2f(104f, 42f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("glassTop", Vec3f(-4f, -9f, -4f), Vec3f(8f, 1f, 8f), Vec2f(0f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("glassFront", Vec3f(-4f, -8f, -5f), Vec3f(8f, 7f, 1f), Vec2f(0f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("glassR", Vec3f(-5f, -8f, -4f), Vec3f(1f, 7f, 8f), Vec2f(0f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("glassL", Vec3f(4f, -8f, -4f), Vec3f(1f, 7f, 8f), Vec2f(0f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("glassBackR", Vec3f(-4f, -8f, 4f), Vec3f(3f, 7f, 1f), Vec2f(0f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("glassBackL", Vec3f(1f, -8f, 4f), Vec3f(3f, 7f, 1f), Vec2f(0f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("pipeCornerFL", Vec3f(3.5f, -1f, -4.5f), Vec3f(1f, 1f, 1f), Vec2f(109f, 50f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("pipeCornerFR", Vec3f(-4.5f, -1f, -4.5f), Vec3f(1f, 1f, 1f), Vec2f(109f, 50f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("pipeCornerBR", Vec3f(-4.5f, -1f, 3.5f), Vec3f(1f, 1f, 1f), Vec2f(109f, 50f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("pipeCornerBL", Vec3f(3.5f, -1f, 4.5f), Vec3f(1f, 1f, 1f), Vec2f(109f, 50f), Vec3f(0f, 0f, -1f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("lightL", Vec3f(5.5f, -6f, -2f), Vec3f(2f, 2f, 1f), Vec2f(89f, 37f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("lightR", Vec3f(-7.5f, -6f, -2f), Vec3f(2f, 2f, 1f), Vec2f(89f, 37f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
    )

    // ModelJetpack.java SHA-256 4f9c92635bac0ed67f466acdec92c2d3867165850eae57aabf437dec5625d6a7
    val jetpack = listOf(
        MekanismJavaBox("packTop", Vec3f(-4f, 0f, 4f), Vec3f(8f, 4f, 1f), Vec2f(92f, 28f), Vec3f(0f, 0f, 0f), Vec3f(0.20944f, 0f, 0f), false),
        MekanismJavaBox("packBottom", Vec3f(-4f, 4.1f, 1.5f), Vec3f(8f, 4f, 4f), Vec2f(92f, 42f), Vec3f(0f, 0f, 0f), Vec3f(-0.0872665f, 0f, 0f), false),
        MekanismJavaBox("packMid", Vec3f(-4f, 3.3f, 1.5f), Vec3f(8f, 1f, 4f), Vec2f(92f, 34f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("packCore", Vec3f(-3.5f, 3f, 2f), Vec3f(7f, 1f, 3f), Vec2f(69f, 2f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("wingSupportL", Vec3f(3f, -1f, 2.2f), Vec3f(7f, 2f, 2f), Vec2f(71f, 55f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0.279253f), false),
        MekanismJavaBox("wingSupportR", Vec3f(-10f, -1f, 2.2f), Vec3f(7f, 2f, 2f), Vec2f(71f, 55f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, -0.279253f), false),
        MekanismJavaBox("packTopRear", Vec3f(-4f, 1f, 1f), Vec3f(8f, 3f, 3f), Vec2f(106f, 28f), Vec3f(0f, 0f, 0f), Vec3f(0.20944f, 0f, 0f), false),
        MekanismJavaBox("extendoSupportL", Vec3f(8f, -0.2f, 2.5f), Vec3f(9f, 1f, 1f), Vec2f(94f, 16f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0.279253f), false),
        MekanismJavaBox("extendoSupportR", Vec3f(-17f, -0.2f, 2.5f), Vec3f(9f, 1f, 1f), Vec2f(94f, 16f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, -0.279253f), false),
        MekanismJavaBox("wingBladeL", Vec3f(3.3f, 1.1f, 3f), Vec3f(14f, 2f, 0f), Vec2f(62f, 5f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0.20944f), false),
        MekanismJavaBox("wingBladeR", Vec3f(-17.3f, 1.1f, 3f), Vec3f(14f, 2f, 0f), Vec2f(62f, 5f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, -0.20944f), false),
        MekanismJavaBox("packDoodad2", Vec3f(1f, 0.5f, 4.2f), Vec3f(2f, 1f, 1f), Vec2f(116f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0.20944f, 0f, 0f), false),
        MekanismJavaBox("packDoodad3", Vec3f(1f, 2f, 4.2f), Vec3f(2f, 1f, 1f), Vec2f(116f, 0f), Vec3f(0f, 0f, 0f), Vec3f(0.20944f, 0f, 0f), false),
        MekanismJavaBox("bottomThruster", Vec3f(-3f, 8f, 2.33333f), Vec3f(6f, 1f, 2f), Vec2f(68f, 26f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("light1", Vec3f(2f, 6.55f, 4f), Vec3f(1f, 1f, 1f), Vec2f(55f, 2f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("light2", Vec3f(0f, 6.55f, 4f), Vec3f(1f, 1f, 1f), Vec2f(55f, 2f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("light3", Vec3f(-3f, 6.55f, 4f), Vec3f(1f, 1f, 1f), Vec2f(55f, 2f), Vec3f(0f, 0f, 0f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("thrusterLeft", Vec3f(7.8f, 1.5f, -3.5f), Vec3f(3f, 3f, 3f), Vec2f(69f, 30f), Vec3f(0f, 0f, 0f), Vec3f(0.785398f, -0.715585f, 0.349066f), false),
        MekanismJavaBox("thrusterRight", Vec3f(-10.8f, 1.5f, -3.5f), Vec3f(3f, 3f, 3f), Vec2f(69f, 30f), Vec3f(0f, 0f, 0f), Vec3f(0.785398f, 0.715585f, -0.349066f), false),
        MekanismJavaBox("fuelTubeRight", Vec3f(-11.2f, 2f, -3f), Vec3f(8f, 2f, 2f), Vec2f(92f, 23f), Vec3f(0f, 0f, 0f), Vec3f(0.785398f, 0.715585f, -0.349066f), false),
        MekanismJavaBox("fuelTubeLeft", Vec3f(3.2f, 2f, -3f), Vec3f(8f, 2f, 2f), Vec2f(92f, 23f), Vec3f(0f, 0f, 0f), Vec3f(0.785398f, -0.715585f, 0.349066f), false),
    )

    // ModelArmoredJetpack.java SHA-256 934d4fa6a08b395d98cd88c86c69d8d3837bebc491b4184db61330b4ffb47064
    val armoredJetpack = listOf(
        MekanismJavaBox("chestplate", Vec3f(-4f, 1.33333f, -3f), Vec3f(8f, 4f, 3f), Vec2f(104f, 22f), Vec3f(0f, 0f, -1f), Vec3f(-0.366519f, 0f, 0f), false),
        MekanismJavaBox("leftGuardTop", Vec3f(0.95f, 3f, -5f), Vec3f(3f, 4f, 2f), Vec2f(87f, 31f), Vec3f(0f, 0f, -1f), Vec3f(0.20944f, 0f, 0f), false),
        MekanismJavaBox("rightGuardTop", Vec3f(-3.95f, 3f, -5f), Vec3f(3f, 4f, 2f), Vec2f(87f, 31f), Vec3f(0f, 0f, -1f), Vec3f(0.20944f, 0f, 0f), false),
        MekanismJavaBox("middlePlate", Vec3f(-1.5f, 3f, -6.2f), Vec3f(3f, 5f, 3f), Vec2f(93f, 20f), Vec3f(0f, 0f, -1f), Vec3f(0.20944f, 0f, 0f), false),
        MekanismJavaBox("rightGuardBot", Vec3f(-3.5f, 5.5f, -6.5f), Vec3f(2f, 2f, 2f), Vec2f(84f, 30f), Vec3f(0f, 0f, -1f), Vec3f(0.471239f, 0f, 0f), false),
        MekanismJavaBox("leftGuardBot", Vec3f(1.5f, 5.5f, -6.5f), Vec3f(2f, 2f, 2f), Vec2f(84f, 30f), Vec3f(0f, 0f, -1f), Vec3f(0.471239f, 0f, 0f), false),
        MekanismJavaBox("rightLight", Vec3f(-3f, 4f, -4.5f), Vec3f(1f, 3f, 1f), Vec2f(81f, 0f), Vec3f(0f, 0f, -1f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("leftLight", Vec3f(2f, 4f, -4.5f), Vec3f(1f, 3f, 1f), Vec2f(81f, 0f), Vec3f(0f, 0f, -1f), Vec3f(0f, 0f, 0f), false),
        MekanismJavaBox("thrusterLeft", Vec3f(7.8f, 1.5f, -2.4f), Vec3f(3f, 3f, 3f), Vec2f(69f, 30f), Vec3f(0f, 0f, 0f), Vec3f(0.785398f, -0.715585f, 0.349066f), false),
        MekanismJavaBox("thrusterRight", Vec3f(-10.8f, 1.5f, -2.4f), Vec3f(3f, 3f, 3f), Vec2f(69f, 30f), Vec3f(0f, 0f, 0f), Vec3f(0.785398f, 0.715585f, -0.349066f), false),
        MekanismJavaBox("fuelTubeRight", Vec3f(-11.2f, 2f, -1.9f), Vec3f(8f, 2f, 2f), Vec2f(92f, 23f), Vec3f(0f, 0f, 0f), Vec3f(0.785398f, 0.715585f, -0.349066f), false),
        MekanismJavaBox("fuelTubeLeft", Vec3f(3.2f, 2f, -1.9f), Vec3f(8f, 2f, 2f), Vec2f(92f, 23f), Vec3f(0f, 0f, 0f), Vec3f(0.785398f, -0.715585f, 0.349066f), false),
    )

}
