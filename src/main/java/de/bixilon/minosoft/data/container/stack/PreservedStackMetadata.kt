/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.stack

import de.bixilon.minosoft.data.nbt.ImmutableNbtCompound
import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/** Retain source tag kinds and encoded text while the decoded properties still match.
 * Count changes keep metadata; property/item/version changes use their current serialization.
 */
data class PreservedStackMetadata(val item:ResourceLocation,val version:String,
    private val original:ImmutableNbtCompound,private val decoded:ImmutableNbtCompound) {
    fun resolve(item:ResourceLocation,version:String,current:Map<String,Any>):Map<String,Any> =
        if(this.item==item && this.version==version && decoded.matches(current))original.snapshot() else current
}
