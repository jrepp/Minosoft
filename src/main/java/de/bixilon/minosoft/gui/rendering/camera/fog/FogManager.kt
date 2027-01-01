/*
 * Minosoft
 * Copyright (C) 2020-2026 Moritz Zwerger
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.camera.fog

import de.bixilon.kutil.math.interpolation.FloatInterpolation.interpolateLinear
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.time.TimeUtil
import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.minosoft.data.registries.biomes.Biome
import de.bixilon.minosoft.data.registries.dimension.effects.FogEffects
import de.bixilon.minosoft.data.registries.dimension.effects.minecraft.OverworldEffects
import de.bixilon.minosoft.data.registries.effects.vision.VisionEffect
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.data.text.formatting.color.ColorInterpolation.interpolateSine
import de.bixilon.minosoft.data.text.formatting.color.Colors
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.world.chunk.ChunkSize
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.shader.AbstractShader
import de.bixilon.minosoft.gui.rendering.shader.Shader
import de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShader
import de.bixilon.minosoft.gui.rendering.shader.types.FogShader
import de.bixilon.minosoft.gui.rendering.sky.SkyRenderer
import de.bixilon.minosoft.gui.rendering.tint.sampler.gaussian.GaussianTintSampler
import de.bixilon.minosoft.protocol.protocol.ProtocolVersions
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource.Monotonic.ValueTimeMark
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import de.bixilon.minosoft.gui.rendering.terrain.distant.nativeDistantFogRange

class FogManager(
    private val context: RenderContext,
) {
    private val sampler = GaussianTintSampler()
    private val player = context.session.player

    private var interpolation = FogInterpolationStart()
    val state = FogState()
    private var options: FogOptions? = null

    private var updateShaders = false
    var overridesSkyColor = false
        private set


    init {
        state::revision.observe(this) { updateShaders = true }
    }

    fun draw() {
        update()
        if (interpolation.change != TimeUtil.NULL) {
            interpolate()
        }
        updateShaders()
    }

    private fun getOptions(effects: FogEffects): FogOptions? {
        val fluid = player.physics.submersion.eye

        return when {
            fluid is FoggedFluid -> fluid.getFogOptions(context.session.world, player.physics.positionInfo).also { overridesSkyColor = true }
            player.effects[VisionEffect.Blindness] != null -> VisionEffect.Blindness.FOG_OPTIONS.also { overridesSkyColor = true }
            player.physics.positionInfo.eyePosition.y + 3 < context.session.world.dimension.minY -> VOID_FOG.also { overridesSkyColor = true }
            // TODO: powder snow
            else -> {
                overridesSkyColor = false
                val distant = if (fluid == null && player.effects[VisionEffect.Darkness] == null) context.nativeDistantFogRange() else null
                val end = distant?.end ?: (context.session.world.view.viewDistance.toFloat() * ChunkSize.SECTION_WIDTH_X)

                val position = context.session.camera.entity.physics.positionInfo
                val shape = ordinaryFogShape(
                    context.session.version.versionId,
                    context.session.world.dimension.effects === OverworldEffects,
                    fluid == null,
                    player.effects[VisionEffect.Darkness] != null,
                )
                val skyColor = context.renderer[SkyRenderer]?.box?.color?.color
                val biomeFog = position.chunk?.let { sampler.getCustomColor(it, position.eyePosition, Biome::fogColor) }
                val weather = context.session.world.presentationWeather
                val color = if (shape == FogShape.CYLINDRICAL && biomeFog != null && skyColor != null) {
                    overworldFogColor(biomeFog, skyColor, context.session.world.view.viewDistance,
                        context.session.world.presentationTime.time, weather.rain, weather.effectiveThunder)
                } else skyColor ?: biomeFog
                FogOptions(distant?.start ?: ordinaryFogStart(end, effects.start, shape), end, color = color, shape = shape)
            }
        }
    }

    private fun update() {
        val effects = context.session.world.dimension.effects.fog
        val enabled = effects != null && context.session.profiles.rendering.fog.enabled
        if (state.enabled != enabled) {
            state.revision++
        }
        state.enabled = enabled
        if (!enabled) {
            overridesSkyColor = false
            return
        }

        val options = getOptions(effects)
        state.shape = options?.shape ?: FogShape.SPHERICAL
        if (this.options == options) {
            return
        }

        this.options = options
        state.revision++
        save()
        context.camera.matrix.invalidate()
    }

    private fun save() {
        val time = now()
        interpolate(time)
        interpolation.change = time
        interpolation.start = state.start
        interpolation.end = state.end
        interpolation.color = state.color
    }

    private fun interpolate(time: ValueTimeMark = now()) {
        val delta = time - interpolation.change
        val progress = (delta / INTERPOLATE_DURATION).toFloat()
        state.start = interpolateLinear(progress, interpolation.start, options?.start ?: 0.0f)
        state.end = interpolateLinear(progress, interpolation.end, options?.end ?: 0.0f)

        val sourceColor = interpolation.color ?: options?.color?.rgba() ?: Colors.TRANSPARENT
        val targetColor = options?.color?.rgba() ?: Colors.TRANSPARENT
        var color: RGBAColor? = interpolateSine(progress, sourceColor, targetColor)
        if (color == Colors.TRANSPARENT) {
            color = null
        }
        state.color = color
        if (progress >= 1.0f) {
            interpolation.change = TimeUtil.NULL // this avoid further interpolations with the same data
            interpolation.color = options?.color?.rgba()
        }

        state.revision++
        context.camera.matrix.invalidate()
    }


    private fun updateShaders() {
        if (!updateShaders) return

        val start = state.start * state.start
        val end = state.end * state.end
        val distance = end - start
        val color = state.color
        val flags = state.flags()

        for (shader in context.system.shader) {
            if (shader !is FogShader || shader.fog != this) {
                continue
            }
            shader.update(start, distance, color, flags)
        }
        this.updateShaders = false
    }

    fun use(shader: AbstractShader) {
        shader.use()
        val host = shader as? Shader
        val target = host?.native?.context?.shaderPipeline?.uniformTarget(host) ?: shader.native
        uploadTo(target)
    }

    /**
     * Uploads the retained fog snapshot to an already selected native program.
     *
     * Provider scene synchronization must not reactivate the host shader:
     * its uniform locations belong to a different linked program.
     */
    fun uploadTo(native: NativeShader) {
        val start = state.start * state.start
        val end = state.end * state.end
        val distance = end - start
        val color = state.color
        val flags = state.flags()

        if (native.hasUniform("uFogStart")) native["uFogStart"] = start
        if (native.hasUniform("uFogDistance")) native["uFogDistance"] = distance
        if (native.hasUniform("uFogColor")) color?.let { native["uFogColor"] = it }
        if (native.hasUniform("uFogFlags")) native.setUInt("uFogFlags", flags)
        if (native.hasUniform("uFogShape")) native.setInt("uFogShape", state.shape.shaderId)
    }

    private fun AbstractShader.update(start: Float, distance: Float, color: RGBAColor?, flags: Int) {
        use()

        val native = native

        native["uFogStart"] = start
        native["uFogDistance"] = distance

        color?.let { native["uFogColor"] = it }
        native.setUInt("uFogFlags", flags)
        if (native.hasUniform("uFogShape")) native.setInt("uFogShape", state.shape.shaderId)
    }


    companion object {
        private val INTERPOLATE_DURATION = 300.milliseconds
        val VOID_FOG = FogOptions(start = 10.0f, end = 15.0f, color = ChatColors.BLACK.rgb())

        /** Bounded to the ordinary-air 1.20.4 Overworld reference observation. */
        internal fun ordinaryFogShape(versionId: Int, overworldEffects: Boolean, noFluid: Boolean, darkness: Boolean): FogShape =
            if (versionId == ProtocolVersions.V_1_20_4 && overworldEffects && noFluid && !darkness) FogShape.CYLINDRICAL else FogShape.SPHERICAL

        /** Terrain fog distances for the pinned ordinary-air 1.20.4 reference. */
        internal fun ordinaryFogStart(end: Float, dimensionStart: Float, shape: FogShape): Float =
            if (shape == FogShape.CYLINDRICAL) end - (end / 10.0f).coerceIn(4.0f, 64.0f)
            else dimensionStart * (end - end / 8.0f)

        /** Ordinary Overworld approximation; sunrise direction, altitude and cubic biome blending remain separate. */
        internal fun overworldFogColor(biome: RGBColor, sky: RGBColor, viewDistance: Int, time: Int, rain: Float, thunder: Float): RGBColor {
            val rawAngle = time / 24000.0 - 0.25
            val fraction = rawAngle - floor(rawAngle)
            val skyAngle = (2.0 * fraction + 0.5 - cos(fraction * PI) / 2.0) / 3.0
            val brightness = (cos(skyAngle * 2.0 * PI) * 2.0 + 0.5).coerceIn(0.0, 1.0)
            val factor = 1.0 - (0.25 + 0.75 * viewDistance.coerceIn(2, 32) / 32.0).pow(0.25)
            val rainRedGreen = 1.0 - rain.coerceIn(0f, 1f) * 0.5
            val rainBlue = 1.0 - rain.coerceIn(0f, 1f) * 0.4
            val storm = 1.0 - thunder.coerceIn(0f, 1f) * 0.5
            fun blend(fog: Float, skyValue: Float, adjustment: Double, weather: Double): Float =
                (((fog * adjustment) * (1.0 - factor) + skyValue * factor) * weather * storm).toFloat()
            return RGBColor(
                blend(biome.redf, sky.redf, brightness * 0.94 + 0.06, rainRedGreen),
                blend(biome.greenf, sky.greenf, brightness * 0.94 + 0.06, rainRedGreen),
                blend(biome.bluef, sky.bluef, brightness * 0.91 + 0.09, rainBlue),
            )
        }
    }
}
