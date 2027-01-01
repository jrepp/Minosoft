/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.identified.SourceIdentified
import de.bixilon.minosoft.data.registries.identified.SourceIdentity
import de.bixilon.minosoft.data.registries.item.items.tool.MiningTool
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.tags.MinecraftTagTypes
import de.bixilon.minosoft.tags.TagManager

/** Match the paired unification module's single-block mining predictions. */
internal class RecoveredMiningTool private constructor(
    id: ResourceLocation,
    override val sourceIdentity: SourceIdentity,
    private val effective: ResourceLocation,
    private val factor: Float,
) : FabricContentItem(id), MiningTool, SourceIdentified {
    data class Stats(val speed: Float, val tier: Int)

    internal fun stats(data: Map<*, *>): Stats? {
        val wear = data["ContentForgeWear"] as? Int ?: return null
        val original = data["ContentForgeArchive"] as? Map<*, *> ?: return null
        if (original["id"] != sourceIdentity.id.toString() || original["Count"] != 1.toByte()) return null
        val damage = original["Damage"] as? Short ?: return null
        val tag = original["tag"] as? Map<*, *> ?: return null
        if (tag["TinkerData"] !is Map<*, *>) return null
        val stats = tag["Stats"] as? Map<*, *> ?: return null
        val durability = stats["Durability"] as? Int ?: return null
        if (durability !in 1..32767 || damage < 0 || wear !in damage.toInt() until durability) return null
        if (((stats["Broken"] as? Number)?.toInt() ?: 0) != 0) return null
        val speed = stats["MiningSpeed"] as? Float ?: return null
        val attack = stats["Attack"] as? Float ?: return null
        val multiplier = stats["AttackSpeedMultiplier"] as? Float ?: return null
        val tier = stats["HarvestLevel"] as? Int ?: return null
        if (speed !in 0f..128f || attack !in 0f..64f || multiplier !in 0f..4f || multiplier == 0f || tier !in 0..5) return null
        return Stats(speed * factor, tier)
    }

    private fun tier(tags: TagManager, state: BlockState): Int? {
        val blocks = tags[MinecraftTagTypes.BLOCK] ?: return null
        val applicable = blocks[effective] ?: return null
        if (state.block !in applicable) return -1
        for (i in requirements.indices.reversed()) {
            if (state.block in (blocks[requirements[i]] ?: continue)) return i + 1
        }
        return 0
    }

    private fun requirement(session: PlaySession, state: BlockState) =
        tier(session.tags, state) ?: tier(session.legacyTags, state) ?: -1

    override fun getMiningSpeed(session: PlaySession, state: BlockState, stack: ItemStack): Float =
        if (requirement(session, state) < 0) 1f else stats(stack.nbt.nbt)?.speed ?: 1f

    override fun isSuitableFor(session: PlaySession, state: BlockState, stack: ItemStack): Boolean {
        val stats = stats(stack.nbt.nbt) ?: return false
        return requirement(session, state) in 0..stats.tier
    }

    companion object {
        private val requirements = listOf("stone", "iron", "diamond").map { minecraft("needs_${it}_tool") }

        fun create(id: ResourceLocation, alias: SourceIdentity): RecoveredMiningTool? {
            val name = alias.id.path
            if (alias.id.namespace != "tconstruct" || id.toString() != "forge_unification:stored_tconstruct_$name") return null
            val (tool, speed) = when (name) {
                "pickaxe" -> "pickaxe" to 1f
                "hammer" -> "pickaxe" to 0.4f
                "lumberaxe" -> "axe" to 0.35f
                "excavator" -> "shovel" to 0.28f
                else -> return null
            }
            return RecoveredMiningTool(id, alias, minecraft("mineable/$tool"), speed)
        }
    }
}
