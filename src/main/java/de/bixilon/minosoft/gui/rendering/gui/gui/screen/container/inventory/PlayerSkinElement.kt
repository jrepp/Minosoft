/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.inventory

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.entities.entities.player.properties.textures.metadata.SkinModel
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.system.base.texture.dynamic.DynamicTexture
import de.bixilon.minosoft.gui.rendering.system.base.texture.dynamic.DynamicTextureListener
import de.bixilon.minosoft.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.system.base.texture.skin.PlayerSkin
import de.bixilon.kutil.observer.map.MapObserver.Companion.observeMap
import de.bixilon.minosoft.data.container.equipment.EquipmentSlots
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import kotlin.math.floor

internal data class PlayerSkinQuad(
    val start: Vec2f,
    val end: Vec2f,
    val uvStart: Vec2f,
    val uvEnd: Vec2f,
)

internal object PlayerSkinLayout {
    private const val TEXTURE_SIZE = 64.0f

    fun build(area: Vec2f, model: SkinModel): List<PlayerSkinQuad> {
        val armWidth = if (model == SkinModel.SLIM) 3.0f else 4.0f
        val bodyWidth = 8.0f + armWidth * 2.0f
        val scale = maxOf(1.0f, floor(minOf(area.x / bodyWidth, area.y / 32.0f)))
        val origin = Vec2f((area.x - bodyWidth * scale) / 2.0f, (area.y - 32.0f * scale) / 2.0f)
        val center = origin.x + bodyWidth * scale / 2.0f
        val headX = center - 4.0f * scale
        val torsoX = center - 4.0f * scale
        val leftArmX = torsoX - armWidth * scale
        val rightArmX = torsoX + 8.0f * scale
        val leftLegX = center - 4.0f * scale
        val rightLegX = center
        val headY = origin.y
        val torsoY = origin.y + 8.0f * scale
        val legsY = origin.y + 20.0f * scale

        fun quad(x: Float, y: Float, width: Float, height: Float, u: Float, v: Float, uvWidth: Float = width, uvHeight: Float = height) =
            PlayerSkinQuad(
                start = Vec2f(x, y),
                end = Vec2f(x + width * scale, y + height * scale),
                uvStart = Vec2f(u / TEXTURE_SIZE, v / TEXTURE_SIZE),
                uvEnd = Vec2f((u + uvWidth) / TEXTURE_SIZE, (v + uvHeight) / TEXTURE_SIZE),
            )

        return listOf(
            // Base skin.
            quad(headX, headY, 8.0f, 8.0f, 8.0f, 8.0f),
            quad(torsoX, torsoY, 8.0f, 12.0f, 20.0f, 20.0f),
            quad(leftArmX, torsoY, armWidth, 12.0f, 44.0f, 20.0f),
            quad(rightArmX, torsoY, armWidth, 12.0f, 36.0f, 52.0f),
            quad(leftLegX, legsY, 4.0f, 12.0f, 4.0f, 20.0f),
            quad(rightLegX, legsY, 4.0f, 12.0f, 20.0f, 52.0f),
            // Transparent outer skin layers.
            quad(headX, headY, 8.0f, 8.0f, 40.0f, 8.0f),
            quad(torsoX, torsoY, 8.0f, 12.0f, 20.0f, 36.0f),
            quad(leftArmX, torsoY, armWidth, 12.0f, 44.0f, 36.0f),
            quad(rightArmX, torsoY, armWidth, 12.0f, 52.0f, 52.0f),
            quad(leftLegX, legsY, 4.0f, 12.0f, 4.0f, 36.0f),
            quad(rightLegX, legsY, 4.0f, 12.0f, 4.0f, 52.0f),
        )
    }
}

internal class PlayerSkinElement(
    guiRenderer: GUIRenderer,
    size: Vec2f,
) : Element(guiRenderer, 12), DynamicTextureListener {
    private val skin: PlayerSkin? = context.textures.skins.getSkin(guiRenderer.session.player, fetch = false, async = true)
    private val quads = PlayerSkinLayout.build(size, skin?.model ?: SkinModel.WIDE)

    init {
        this._size = size
        guiRenderer.session.player.items.inventory.items::slots.observeMap(this) {
            cacheUpToDate = false
        }
        skin?.texture?.addListener(this)
        skin?.default?.takeIf { it !== skin.texture }?.addListener(this)
    }

    private fun availableTexture(): ShaderTexture {
        val primary = skin?.texture
        if (primary?.state == DynamicTextureState.LOADED) return primary
        val fallback = skin?.default
        if (fallback?.state == DynamicTextureState.LOADED) return fallback
        return context.textures.debugTexture
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val skinTexture = availableTexture()
        val armor = context.renderer[EntitiesRenderer]?.features?.armor?.textures
        val equipment = guiRenderer.session.player.equipment
        val scale = minOf(size.x / 22f, size.y / 36f)
        val center = offset + size / 2f

        // Orthographic three-quarter view. Draw far limbs before the near arm
        // and head, with each wearable using the same material as the world.
        fun draw(part: Int, slot: EquipmentSlots? = null) {
            val material = if (slot == null) null else {
                val stack = equipment[slot] ?: return
                armor?.resolve(stack, slot) ?: return
            }
            val quad = quads[part]
            val armorPart = material != null
            val arm = part % 6 in 2..3
            val w = if (armorPart && arm) 4f else (quad.end.x - quad.start.x) / (quads[0].end.x - quads[0].start.x) * 8f
            val h = if (part % 6 == 0) 8f else 12f
            val d = if (h == 8f) 8f else 4f
            val padding = when {
                slot == EquipmentSlots.LEGS -> 0.45f
                armorPart -> 0.9f
                part >= 6 -> 0.22f
                else -> 0f
            }
            val left = when (part % 6) {
                2 -> -4f - w
                3 -> 4f
                5 -> 0f
                else -> -4f
            }
            val top = when (part % 6) {
                0 -> -16f
                4, 5 -> 4f
                else -> -8f
            }
            val x0 = left - padding
            val x1 = left + w + padding
            val y0 = top - padding
            val y1 = top + h + padding
            val z = d / 2f + padding
            val mirror = armorPart && (part == 3 || part == 5)
            val uv = if (armorPart && mirror) quads[part - 1] else quad
            val u = uv.uvStart.x * 64f
            val v = uv.uvStart.y * 64f
            val height = if (armorPart) 32f else 64f

            fun layer(texture: ShaderTexture, tint: RGBAColor) {
                fun face(points: FloatArray, startU: Float, startV: Float, width: Float, heightPx: Float, light: Int) {
                    val positions = FloatArray(8)
                    val coords = PackedUVArray()
                    for (i in 0..3) {
                        val x = points[3*i]
                        val y = points[3*i+1]
                        val depth = points[3*i+2]
                        positions[2*i] = center.x + scale * (0.94f*x + 0.342f*depth)
                        positions[2*i+1] = center.y + scale * (0.99f*y + 0.14f*(0.342f*x - 0.94f*depth))
                        val right = (i == 1 || i == 2) != mirror
                        coords[i] = texture.transformUV((startU + if (right) width else 0f) / 64f,
                            (startV + if (i >= 2) heightPx else 0f) / height)
                    }
                    consumer.addQuad(positions, coords, texture, tint * RGBAColor(light, light, light, 255), options)
                }
                face(floatArrayOf(x0,y0,z, x1,y0,z, x1,y0,-z, x0,y0,-z), u,v-d,w,d,255)
                face(floatArrayOf(x1,y0,-z, x1,y0,z, x1,y1,z, x1,y1,-z), if (mirror) u-d else u+w,v,d,h,178)
                face(floatArrayOf(x0,y0,-z, x1,y0,-z, x1,y1,-z, x0,y1,-z), u,v,w,h,242)
            }
            layer(material?.base ?: skinTexture, material?.tint?.rgba() ?: ChatColors.WHITE)
            material?.overlay?.let { layer(it, ChatColors.WHITE) }
            material?.trim?.let { layer(it, ChatColors.WHITE) }
        }
        for (part in intArrayOf(5, 4, 3, 1, 2, 0)) {
            draw(part)
            draw(part + 6)
            when (part) {
                0 -> draw(part, EquipmentSlots.HEAD)
                4, 5 -> {
                    draw(part, EquipmentSlots.LEGS)
                    draw(part, EquipmentSlots.FEET)
                }
                else -> {
                    if (part == 1) draw(part, EquipmentSlots.LEGS)
                    draw(part, EquipmentSlots.CHEST)
                }
            }
        }
    }

    override fun forceSilentApply() = Unit

    override fun onDynamicTextureChange(texture: DynamicTexture): Boolean {
        cacheUpToDate = false
        return false
    }

    override fun onClose() {
        skin?.texture?.removeListener(this)
        skin?.default?.takeIf { it !== skin.texture }?.removeListener(this)
    }
}
