/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationPredicate
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerBindingRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDecision
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityModelRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityTextureDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityTextureRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRawAnimation
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibTrackedDataInput
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import java.security.MessageDigest
import java.util.jar.JarFile

/** Session-owned renderer bindings for the three Content Forge client entrypoints. */
internal object ContentForgeRenderers {
    private const val COURT = "seven_kettles"
    private const val ACTION_INDEX = 16
    private const val MANIFEST_LIMIT = 65_536
    private val witches = listOf("reedwife", "tallow_aunt", "briar_midwife", "glass_widow", "bellweather", "housewalker", "mother_midnight")
    private val gear = listOf("snuffer", "unpicker", "trueglass", "mute_bobbin", "hobble", "dawn_spindle", "midnight_crown", "everfull_kettle")
    private val wildlife = listOf("ash_regent", "frost_scorpion", "raven")
    private val travellers = listOf("pip", "cinderhart", "bramble", "orc_chief", "orc_guard", "orc_scout", "fen", "wizard", "clover", "lark", "moss", "rue")
    private val actions = listOf("idle", "walk", "drink", "throw", "signature", "break_ward", "hurt", "death", "still_bell", "stitch_dawn", "ascend")

    fun install(module: String, owner: String, jar: JarFile, scope: FabricRegistrationScope) {
        val entities = when (module) {
            "ashen_winter" -> wildlife
            "lantern_road" -> travellers
            COURT -> {
                installProof(jar, owner, scope)
                for (id in gear) bindTexture(module, id, "gear", owner, scope)
                witches
            }
            else -> error("Unsupported Content Forge renderer module: $module")
        }
        for (id in entities) {
            val identity = bindTexture(module, id, "entity", owner, scope)
            scope.own(GeckoLibEntityModelRegistry.register(owner, ResourceLocation(module, id), identity))
            if (module == COURT) {
                val glow = GeckoLibRenderLayerDefinition("automatic_glow", ResourceLocation(module, "textures/entity/$id.png"),
                    fullBright = true, autoGlowMask = true)
                scope.own(GeckoLibRenderLayerRegistry.register(owner, identity, listOf(glow)))
            }
            scope.own(GeckoLibControllerBindingRegistry.register(owner, identity) {
                listOf(controller(id, module == COURT))
            })
        }
    }

    private fun bindTexture(module: String, id: String, folder: String, owner: String, scope: FabricRegistrationScope): SkeletalContentIdentity {
        val identity = SkeletalContentIdentity(ResourceLocation(module, "geo/$id.geo.json"), SkeletalContentFormat.GECKOLIB, "geometry.$id")
        val texture = ResourceLocation(module, "textures/$folder/$id.png")
        scope.own(GeckoLibEntityTextureRegistry.register(owner, identity, GeckoLibEntityTextureDefinition(texture, setOf(texture))))
        return identity
    }

    private fun controller(id: String, court: Boolean): GeckoLibControllerDefinition {
        val count = when {
            !court -> 2
            id == "mother_midnight" -> actions.size
            else -> 8
        }
        val motions = actions.take(count).mapIndexed { index, suffix ->
            val clip = "animation.$id.$suffix"
            if (index < 2) GeckoLibRawAnimation.begin().thenLoop(clip) else GeckoLibRawAnimation.begin().thenPlayAndHold(clip)
        }
        return GeckoLibControllerDefinition(
            name = if (court) "court-pose" else if (id == "ash_regent") "regent" else "motion",
            transitionSeconds = if (court || id == "ash_regent") 0f else 0.15f,
            trackedDataInputs = if (court) listOf(GeckoLibTrackedDataInput("court.action", ACTION_INDEX)) else emptyList(),
            predicate = GeckoLibAnimationPredicate { state, _ ->
                val code = if (court) state.data.getValue("court.action").toInt() else 0
                val motion = if (code == 0 && state.moving) motions[1] else motions.getOrNull(code)
                if (motion == null) GeckoLibControllerDecision.Stop else GeckoLibControllerDecision.PlayRaw(motion)
            },
        )
    }

    private fun installProof(jar: JarFile, owner: String, scope: FabricRegistrationScope) {
        val entry = requireNotNull(jar.getJarEntry("seven-kettles-provenance.json")) { "Missing Seven Kettles asset provenance" }
        require(entry.size in 1..MANIFEST_LIMIT.toLong()) { "Invalid Seven Kettles manifest size" }
        val manifest = jar.getInputStream(entry).use { it.readNBytes(MANIFEST_LIMIT + 1) }
        require(manifest.size.toLong() == entry.size) { "Seven Kettles manifest size mismatch" }
        // DojoProtocol v1: action, start, sequence, phase, open-until, pose-tick and the manifest digest.
        val proof = byteArrayOf(1, ACTION_INDEX.toByte(), 17, 18, 19, 20, 21) + MessageDigest.getInstance("SHA-256").digest(manifest)
        val expected = witches.map { ResourceLocation(COURT, it) }
        scope.own(FabricClientPayloadChannels.register(owner, ResourceLocation(COURT, "dojo_hello")) { message ->
            val entities = FabricRemoteRegistrySync.state(message.session)?.materializedEntityTypes.orEmpty()
            if (message.size != proof.size || !message.copyPayload().contentEquals(proof) || !entities.containsAll(expected)) {
                message.session.terminate()
                error("Seven Kettles dojo registry, tracked data, or staged resource digest differs.")
            }
        })
    }
}
