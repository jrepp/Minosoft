/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.content

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import java.util.Collections

/** Immutable join-time numeric identities. Content and block-state schemas remain catalog-owned. */
class RemoteRegistryIds private constructor(val sourceFingerprint: String,
    val entries: Map<String,Map<String,Int>>, val resources: Map<String,Map<Int,ResourceLocation>>) {
    companion object {
        /** Only complete, bijective permutations of pinned registries are accepted. */
        fun prepare(catalog: RemoteRegistryCatalog, negotiated: Map<String,Map<String,Int>> = emptyMap()): RemoteRegistryIds {
            require(catalog.registries.size in 1..256 && negotiated.size <= catalog.registries.size)
            require(negotiated.keys.all { it in catalog.registries }) { "Negotiated an unknown registry." }
            var total=0
            val entries=linkedMapOf<String,Map<String,Int>>()
            val resources=linkedMapOf<String,Map<Int,ResourceLocation>>()
            for((name,pinned) in catalog.registries) {
                require(pinned.size <= 250_000-total) { "Registry identity budget exceeded." }
                total+=pinned.size
                val candidate=negotiated[name] ?: pinned
                require(candidate.size==pinned.size) { "Negotiated registry $name has a different size." }
                val frozen=Collections.unmodifiableMap(LinkedHashMap(candidate))
                require(frozen.keys==pinned.keys && frozen.values.toSet()==pinned.values.toSet() && frozen.values.toSet().size==frozen.size) {
                    "Negotiated registry $name is not a permutation of the pinned identities and IDs."
                }
                require(frozen.values.all { it in 0..250_000 }) { "Negotiated raw ID is out of range." }
                // The catalog also pins the flattened block-state wire palette;
                // a changed block order needs a separately validated palette.
                require(name!="minecraft:block" || frozen==pinned) { "Changed block IDs require a new authoritative state palette." }
                val inverse=frozen.entries.associate { (id,raw) ->
                    require(id.length<=256)
                    raw to ResourceLocation.of(id)
                }
                entries[name]=frozen
                resources[name]=Collections.unmodifiableMap(inverse)
            }
            return RemoteRegistryIds(catalog.fingerprint,Collections.unmodifiableMap(entries),Collections.unmodifiableMap(resources))
        }
    }
}
