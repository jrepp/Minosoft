/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.shader

import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.data.text.formatting.color.Colors
import de.bixilon.minosoft.gui.rendering.shader.types.TintedShader
import de.bixilon.minosoft.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShader

class SkeletalShader(native: NativeShader, buffer: FloatUniformBuffer, faceNormals: FloatUniformBuffer? = null) : BaseSkeletalShader(native, buffer), TintedShader, GeckoFaceNormalShader {
    var geckoFaceNormalBuffer by uniform("uGeckoFaceNormalBuffer", faceNormals ?: buffer)
    override var geckoUseFaceNormals by uniform("uGeckoUseFaceNormals", false)
    override var geckoFaceNormalBase by uniform("uGeckoFaceNormalBase", 0, NativeShader::setInt)
    init { if (faceNormals != null) native.defines["MINOSOFT_GECKO_FACE_STREAM"] = 1 }
    override var tint by uniform("uTintColor", ChatColors.WHITE.rgb())
    var outlineColor by uniform("uOutlineColor", Colors.TRANSPARENT)
}
