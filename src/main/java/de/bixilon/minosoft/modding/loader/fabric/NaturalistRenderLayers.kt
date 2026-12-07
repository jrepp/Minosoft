/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerBlend
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerPredicate
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibTrackedDataInput
import de.bixilon.minosoft.data.registries.identified.ResourceLocation

internal fun naturalist(path: String) = ResourceLocation("naturalist", path)
internal fun entityTexture(path: String) = naturalist("textures/entity/$path.png")

/** Registers Naturalist entity glow layers within the adapter lifecycle. */
internal object NaturalistRenderLayers {
    fun register(scope: FabricRegistrationScope, id: String, alligator: SkeletalContentIdentity, firefly: SkeletalContentIdentity) {
        scope.own(GeckoLibRenderLayerRegistry.register(id, alligator, listOf(
            GeckoLibRenderLayerDefinition("automatic_glow", entityTexture("alligator/alligator"), GeckoLibRenderLayerBlend.TRANSLUCENT, fullBright = true, autoGlowMask = true),
        )))
        val fireflyGlowTicks = GeckoLibTrackedDataInput("naturalist.firefly.glow_ticks", 17)
        scope.own(GeckoLibRenderLayerRegistry.register(id, firefly, listOf(
            GeckoLibRenderLayerDefinition(
                "glow_unlit", entityTexture("firefly/glow"), GeckoLibRenderLayerBlend.CUTOUT_NO_CULL,
                alphaCutoff = 0.1f, trackedDataInputs = listOf(fireflyGlowTicks),
                predicate = GeckoLibRenderLayerPredicate { (it.data[fireflyGlowTicks.name] ?: 0.0) <= 0.0 },
            ),
            GeckoLibRenderLayerDefinition(
                "glow_lit", entityTexture("firefly/glow"), GeckoLibRenderLayerBlend.EYES,
                fullBright = true, trackedDataInputs = listOf(fireflyGlowTicks),
                predicate = GeckoLibRenderLayerPredicate { (it.data[fireflyGlowTicks.name] ?: 0.0) > 0.0 },
            ),
        )))
    }
}
