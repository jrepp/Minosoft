/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.util.mesh.integrated.SimpleTextureMeshBuilder
import kotlin.math.PI
import kotlin.math.sin

/** Source ModelEnergyCore box net, tier tint, alpha and procedural local pose. */
object MekanismEnergyCore {
    val texture = ResourceLocation.of("mekanism:render/energy_core.png")
    // ModelPart.Cube's six polygons for (-8,-8,-8)+(16,16,16), in block units.
    private val vertices = listOf(
        Vec3f(-.5f, -.5f, -.5f), Vec3f(.5f, -.5f, -.5f), Vec3f(.5f, .5f, -.5f), Vec3f(-.5f, .5f, -.5f),
        Vec3f(-.5f, -.5f, .5f), Vec3f(.5f, -.5f, .5f), Vec3f(.5f, .5f, .5f), Vec3f(-.5f, .5f, .5f))
    private val polygons = listOf(listOf(5,4,0,1), listOf(2,3,7,6), listOf(0,4,7,3), listOf(1,0,3,2), listOf(5,1,2,6), listOf(4,5,6,7))
    private val rectangles = listOf(listOf(16,0,32,16), listOf(32,16,48,0), listOf(0,16,16,32), listOf(16,16,32,32), listOf(32,16,48,32), listOf(48,16,64,32))
    data class Face(val positions: List<Vec3f>, val uv: List<Vec2f>)
    val faces: List<Face> = polygons.indices.map { index ->
        val r = rectangles[index]
        // The source 32x32 texture repeats; wrap each complete face before array-slot UV scaling.
        val start = r[0] % 32 / 32f
        val end = start + (r[2] - r[0]) / 32f
        val top = r[1] / 32f; val bottom = r[3] / 32f
        Face(polygons[index].map(vertices::get), listOf(Vec2f(end,top), Vec2f(start,top), Vec2f(start,bottom), Vec2f(end,bottom)))
    }

    fun color(tier: String, scale: Float): RGBAColor = color(requireNotNull(MekanismTierColors.defaults[tier]), scale)

    fun color(rgb: Int, scale: Float): RGBAColor {
        require(rgb in 0..0xffffff && scale.isFinite() && scale in 0f..1f)
        return RGBAColor((rgb shl 8) or (scale * 255f).toInt())
    }

    fun mesh(context: RenderContext, tier: String, scale: Float) = SimpleTextureMeshBuilder(context, 6).apply {
        val loaded = requireNotNull(context.textures.static[texture]) { "Energy core texture was not prepared" }
        val tint = color(MekanismTierColors.load(context.session.assets).getValue(tier), scale)
        for (face in faces) addQuad(face.positions.toTypedArray(), face.uv.map(loaded::transformUV).toTypedArray(), loaded, tint)
    }.bake()

    fun pose(ticks: Double) = MMat4f().apply {
        require(ticks.isFinite() && ticks >= 0)
        val phase = ticks % 360.0
        translateAssign(.5f, .5f, .5f)
        scaleAssign(Vec3f(.4f))
        translateYAssign((sin(phase * 3 * PI / 180) / 7).toFloat())
        rotateYAssign((phase * 4 * PI / 180).toFloat())
        rotateXAssign((PI / 4).toFloat())
        rotateYAssign(((36 + phase * 4) * PI / 180).toFloat())
        rotateXAssign((-PI / 4).toFloat())
    }.unsafe
}
