/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.system.base.texture.shader

/**
 * Material flag in the otherwise reserved low twelve texture-ID bits. Array
 * (28..31) and layer (12..27) are unchanged. Only the GUI shader consumes it;
 * retained 3D parts select their matching fixed-function blend explicitly.
 */
class PremultipliedTexture(private val source: ShaderTexture) : ShaderTexture by source {
    init { require(source.shaderId and FLAG == 0) }
    override val shaderId get() = source.shaderId or FLAG
    companion object { const val FLAG = 1 }
}
