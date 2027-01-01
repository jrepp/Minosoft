/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.item

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelElement
import de.bixilon.minosoft.gui.rendering.models.block.element.face.ModelFace

/** Pixel-union extrusion with no internal side faces; UVs remain in the full sprite's coordinate space. */
object SpriteMaskGeometry {
    fun elements(width: Int,height: Int,opaque: BooleanArray,depth: Float=1f): List<ModelElement> {
        require(width in 1..256 && height in 1..256 && opaque.size==width*height)
        require(depth.isFinite() && depth in 1f..1.1f)
        val result=mutableListOf<ModelElement>()
        fun filled(x: Int,y: Int)=x in 0 until width && y in 0 until height && opaque[y*width+x]
        for(y in 0 until height) for(x in 0 until width) {
            if(!filled(x,y)) continue
            val sides=mutableListOf(Directions.NORTH,Directions.SOUTH)
            if(!filled(x-1,y)) sides+=Directions.WEST
            if(!filled(x+1,y)) sides+=Directions.EAST
            if(!filled(x,y-1)) sides+=Directions.UP
            if(!filled(x,y+1)) sides+=Directions.DOWN
            require(result.size<16_384) { "Sprite extrusion exceeds its pixel budget." }
            result+=ModelElement(Vec3f(x.toFloat()/width,1f-(y+1f)/height,.5f-depth/32f),
                Vec3f((x+1f)/width,1f-y.toFloat()/height,.5f+depth/32f),
                sides.associateWith { ModelFace("#material",null,0) },shade=false)
        }
        require(result.sumOf { it.faces.size }<=65_536)
        return result
    }
}
