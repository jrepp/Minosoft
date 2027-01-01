/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.recipes

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import java.util.Collections

/** Resource demand inside an item; display alternatives do not establish container eligibility. */
class ContainedResourceCondition(val registry: ResourceLocation,val unit: ResourceLocation,resources: Set<ResourceLocation>,
    val tag: ResourceLocation?,val amount: Long,val nbt: ExactRecipeNbt? = null) {
    val resources: Set<ResourceLocation> = Collections.unmodifiableSet(LinkedHashSet(resources))
    init {
        require(resources.size<=4096 && (tag==null || resources.isEmpty()))
        require(amount in 1L..1_000_000_000L)
        require((resources+listOfNotNull(registry,unit,tag)).all { it.toString().length<=256 })
    }
    /** Checks resource metadata only. Authoritative capability access/drain must still succeed. */
    fun matchesResource(registry: ResourceLocation,unit: ResourceLocation,id: ResourceLocation,amount: Long,
        tags: Set<ResourceLocation> = emptySet(),nbt: Map<String,Any>? = null): Boolean =
        this.registry==registry && this.unit==unit && (if(tag==null) id in resources else tag in tags) &&
            amount>=this.amount && (this.nbt==null || this.nbt.matches(nbt))
    override fun equals(other: Any?) = other is ContainedResourceCondition && registry==other.registry && unit==other.unit &&
        resources==other.resources && tag==other.tag && amount==other.amount && nbt==other.nbt
    override fun hashCode() = java.util.Objects.hash(registry,unit,resources,tag,amount,nbt)
}
