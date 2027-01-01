/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.protocol.network.session.play.channel

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback

/** Owned synchronized-registry consumers. Documents are borrowed read-only; consumers validate and publish their own immutable state. */
object SyncedRegistryDataHandlers {
    private class Entry(val owner: String,val callback: QuiescentCallback<(PlaySession,Any)->Unit>)
    private val entries=ContributionPublication.shared.registry("synced-registry-data",ResourceLocation::class.java,Entry::class.java,64) {
        IllegalArgumentException("Duplicate synchronized registry consumer: $it")
    }
    fun register(owner: String,id: ResourceLocation,accept: (PlaySession,Any)->Unit): AutoCloseable {
        require(owner.isNotBlank() && owner.length<=256)
        val entry=Entry(owner,QuiescentCallback(accept))
        return entries.register(id,entry,entry.callback::close)
    }
    fun handle(session: PlaySession,id: ResourceLocation,document: Any): Boolean {
        val entry=entries.get(id) ?: return false
        return entry.callback.invoke { it(session,document);true } ?: false
    }
}
