/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.assets

import de.bixilon.minosoft.modding.api.contribution.ContributionPublication

data class ExternalAssetProvider(
    val owner: String,
    val create: () -> AssetsManager,
)

object ExternalAssetProviders {
    private val publication = ContributionPublication.shared
    private val providers = publication.registry("external-assets", String::class.java, ExternalAssetProvider::class.java, 4096) {
        IllegalArgumentException("External assets are already registered by $it.")
    }

    fun register(owner: String, create: () -> AssetsManager): AutoCloseable {
        require(owner.isNotBlank() && owner.length <= 256) { "External asset owner must be nonblank and bounded." }
        return providers.register(owner, ExternalAssetProvider(owner, create))
    }

    fun snapshot(): List<ExternalAssetProvider> = snapshot(publication.view())
    fun snapshot(view: ContributionPublication.View): List<ExternalAssetProvider> = providers.values(view)
}
