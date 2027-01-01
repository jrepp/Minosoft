/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.shader.generic

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.gui.rendering.camera.fog.FogManager
import de.bixilon.minosoft.gui.rendering.shader.*
import de.bixilon.minosoft.gui.rendering.shader.types.*
import de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShader
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager

/** Full-bright textured local geometry with vertex RGBA and a per-draw transform. */
class TexturedModelShader(native: NativeShader) : Shader(native), TextureShader, ViewProjectionShader, FogShader {
    override val sceneContract = SceneShaderContract(SceneProgramFamily.ENTITY, SceneVertexAbi.POSITION_TEXTURE, SceneStateAbi.TEXTURED_MODEL)
    override var textures: TextureManager by textureManager()
    override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
    override var cameraPosition: Vec3f by cameraPosition()
    override var fog: FogManager by fog()
    var opacity by uniform("uOpacity", 1.0f)
    var matrix: Mat4f by uniform("uMatrix", Mat4f())
}
