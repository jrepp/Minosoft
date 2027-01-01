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
import de.bixilon.minosoft.gui.rendering.RenderingStates
import de.bixilon.minosoft.gui.rendering.models.item.AnimatedPartsItemRender
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContribution
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.util.RenderAnimationClock
import kotlin.math.PI

object MekanismWindItemModels {
    fun register(owner: String, allowed: (PlaySession)->Boolean?): AutoCloseable {
        val grouped=MekanismWindParts.boxes.partition { it.name.startsWith("blade") }
        val rotor=grouped.first.flatMap { it.faces(Vec2f(128f),false) }
        val body=grouped.second.flatMap { it.faces(Vec2f(128f),false) }
        return ItemModelContributions.register(owner,ResourceLocation.of("mekanismgenerators:wind_generator")) { context,item ->
            if(!item.builtinEntity || item.hasGeometry) return@register null
            val texture=context.textures.static.create(ResourceLocation.of("mekanismgenerators:render/wind_generator.png"))
            val prototype=requireNotNull(ItemModel(display=item.display,textures=null,elements=emptyList()).load(context.textures))
            val animation=MekanismWindAnimation()
            ItemModelContribution(prototype.decorated {
                AnimatedPartsItemRender(MekanismGearModels.bake(body,texture,item),listOf(MekanismGearModels.bake(rotor,texture,item)),poses={
                    val angle=allowed(context.session)?.let { animation.sample(RenderAnimationClock.ticks(),it,context.state==RenderingStates.PAUSED) } ?: 0f
                    listOf(MMat4f().apply { translateAssign(.5f,3.5f,.5f); rotateZAssign(angle*PI.toFloat()/180); translateAssign(-.5f,-3.5f,-.5f) }.unsafe)
                },revision={ (RenderAnimationClock.ticks()*3).toLong() },bounds=Vec3f(-1.52f,-1.1f,-.01f) to Vec3f(2.52f,5.52f,1.01f))
            },complete=false)
        }
    }
}
