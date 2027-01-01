/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.world.structure

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import java.util.Collections

/** Session-local immutable publication. Source-owned data leases are distinct from global callbacks. */
class BlockStructureCatalog {
    data class Snapshot(val revision: Long,val structures: Map<ResourceLocation,BlockStructure>)
    private data class Owned(val token: Long,val values: Map<ResourceLocation,BlockStructure>)
    private val owners=linkedMapOf<String,Owned>()
    private val latest=mutableMapOf<String,Long>()
    private var sequence=0L
    @Volatile private var published=Snapshot(0,emptyMap())
    fun snapshot(): Snapshot=published
    @Synchronized fun acquire(owner: String): Contribution {
        require(owner.isNotBlank() && owner.length<=256)
        require(owner in latest || owner in owners || (latest.keys+owners.keys).size<32) { "Structure owner inventory exceeds its budget." }
        sequence=Math.incrementExact(sequence);latest[owner]=sequence
        return Contribution(owner,sequence)
    }
    inner class Contribution internal constructor(private val owner: String,private val token: Long) : AutoCloseable {
        private var closed=false
        fun replace(values: Map<ResourceLocation,BlockStructure>) = synchronized(this@BlockStructureCatalog) {
            check(!closed && latest[owner]==token) { "Retired structure contribution." }
            require(values.size<=256)
            val copied=Collections.unmodifiableMap(LinkedHashMap(values))
            val candidate=LinkedHashMap(owners);candidate[owner]=Owned(token,copied)
            val next=flatten(candidate)
            owners.clear();owners.putAll(candidate);published=next
        }
        override fun close() = synchronized(this@BlockStructureCatalog) {
            if(closed) return@synchronized
            if(owners[owner]?.token==token) {
                val candidate=LinkedHashMap(owners);candidate.remove(owner)
                val next=flatten(candidate)
                owners.clear();owners.putAll(candidate);published=next
            }
            if(latest[owner]==token) latest.remove(owner)
            closed=true
        }
    }
    private fun flatten(candidate: Map<String,Owned>): Snapshot {
        val values=linkedMapOf<ResourceLocation,BlockStructure>();var parts=0
        for(contribution in candidate.values) for((id,structure) in contribution.values) {
            require(values.size<256 && values.putIfAbsent(id,structure)==null) { "Conflicting or excessive structure identities." }
            parts=Math.addExact(parts,structure.parts.size);require(parts<=65_536)
        }
        return Snapshot(Math.incrementExact(published.revision),Collections.unmodifiableMap(values))
    }
}
