/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import de.bixilon.minosoft.Minosoft
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentParsers
import de.bixilon.minosoft.assets.model.skeletal.gecko.GECKO_PARSER_REGISTRATION
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationPredicate
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerBindingRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDecision
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityModelRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibBlockEntityModelRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityTextureDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityTextureRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRawAnimation
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.loader.fabric.FabricRemoteEntityDefinition
import de.bixilon.minosoft.modding.loader.fabric.FabricRemoteEntityKind
import de.bixilon.minosoft.modding.loader.fabric.FabricRemoteRegistrySync
import de.bixilon.minosoft.modding.loader.fabric.FabricMetadataReader
import de.bixilon.minosoft.modding.loader.fabric.FabricWorldContentReader
import de.bixilon.minosoft.modding.loader.fabric.FabricWorldContent
import de.bixilon.minosoft.modding.loader.fabric.FabricContentDefinition
import de.bixilon.minosoft.modding.loader.fabric.FabricSessionContentBridge
import de.bixilon.minosoft.modding.loader.fabric.FabricRemoteBlockStates
import de.bixilon.minosoft.modding.loader.fabric.FabricModProbe
import de.bixilon.minosoft.modding.loader.fabric.GeckoLibCompatibilityAdapter
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.listener.CallbackEventListener.Companion.listen
import de.bixilon.minosoft.modding.event.listener.EventListener
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.util.json.Jackson
import java.nio.file.Files
import java.nio.file.Path
import java.util.jar.JarFile
import java.util.Collections
import java.util.WeakHashMap

/** Acceptance-only launch boundary; never installed into the production client. */
object GeckoLiveClientBootstrap {
    private const val OWNER = "gecko-acceptance-fixture"
    private val fixture = ResourceLocation("gecko_reference", "fixture")
    private val expected = setOf(fixture) + listOf("bat", "bike", "cool_kid", "fake_glass", "gremlin", "mutant_zombie", "parasite", "race_car")
        .map { ResourceLocation("geckolib", it) }

    internal fun definitions(path: Path): List<FabricRemoteEntityDefinition> {
        require(Files.size(path) <= 16_384) { "Fixture entity inventory is too large." }
        val rows = Jackson.MAPPER.readTree(path.toFile())
        require(rows.isArray && rows.size() in 1..32) { "Invalid fixture entity inventory." }
        val entries = rows.map { row ->
            require(row.isObject && row.size() == 4 && row.hasNonNull("id") && row.hasNonNull("width") && row.hasNonNull("height") && row.hasNonNull("kind"))
            require(row["id"].isTextual)
            val id = ResourceLocation.of(row["id"].asText())
            require(id in expected) { "Unexpected fixture registry type: $id" }
            require(row["width"].isNumber && row["height"].isNumber && row["kind"].isTextual)
            val width = row["width"].floatValue(); val height = row["height"].floatValue()
            require(width.isFinite() && height.isFinite() && width in 0f..64f && height in 0f..64f)
            FabricRemoteEntityDefinition(id, width, height, FabricRemoteEntityKind.valueOf(row["kind"].asText()))
        }
        require(entries.map { it.identifier }.toSet() == expected && entries.size == expected.size)
        require(entries.count { it.identifier == fixture && it.kind == FabricRemoteEntityKind.ENTITY && it.width == 1f && it.height == 2f } == 1)
        return entries
    }

    internal fun commandArguments(path: Path): Map<Int, ResourceLocation> {
        require(Files.size(path) <= 65_536)
        val rows = Jackson.MAPPER.readTree(path.toFile())
        require(rows.isArray && rows.size() in 1..1024)
        val required = mapOf(50 to ResourceLocation.of("minecraft:test_argument"), 51 to ResourceLocation.of("minecraft:test_class"))
        for ((id, identifier) in required) {
            val matches = rows.filter { it["rawId"]?.isInt == true && it["rawId"].asInt() == id }
            require(matches.size == 1 && matches.single()["id"]?.asText() == identifier.toString() &&
                matches.single()["class"]?.asText() == "net.minecraft.command.argument.serialize.ConstantArgumentSerializer") {
                "Unexpected fixture command argument at ID $id."
            }
        }
        return required
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val definitions = Path.of(requireNotNull(System.getProperty("gecko.live.definitions")))
        val clientArgs = Path.of(requireNotNull(System.getProperty("gecko.live.args")))
        val commandArguments = commandArguments(Path.of(requireNotNull(System.getProperty("gecko.live.commandArguments"))))
        require(Files.size(clientArgs) <= 16_384)
        val arguments = Jackson.MAPPER.readTree(clientArgs.toFile())
        require(arguments.isArray && arguments.size() in 1..32 && arguments.all { it.isTextual })
        val launchArgs = arguments.map { it.asText() }
        require("--connect" in launchArgs && "--no-eros" in launchArgs)
        require(launchArgs.count { it.startsWith("--address=") } == 1 && launchArgs.any { it.matches(Regex("--address=127\\.0\\.0\\.1:[0-9]{1,5}")) })
        val identity = SkeletalContentIdentity(ResourceLocation("gecko_reference", "geo/fixture-explicit.geo.json"), SkeletalContentFormat.GECKOLIB, "geometry.unknown")
        val texture = ResourceLocation("gecko_reference", "textures/entity/fixture.png")
        val jarPath = Path.of(requireNotNull(System.getProperty("gecko.live.geckoJar")))
        val metadata = JarFile(jarPath.toFile()).use { jar ->
            FabricMetadataReader.read(jar.getInputStream(requireNotNull(jar.getJarEntry("fabric.mod.json"))), jarPath.toString())
        }
        val geckoContent = FabricWorldContentReader.read(metadata)
        val blockId = ResourceLocation("gecko_reference", "clock_block")
        val fixtureFacings = listOf("north", "east", "south", "west", "up", "down")
        val fixtureContent = FabricWorldContent(geckoContent.namespace,
            geckoContent.content + FabricContentDefinition(blockId.toString(), true, false, blockProperties = mapOf("facing" to fixtureFacings), nonOpaque = true, luminance = 15), emptyList(), geckoContent.fingerprint)
        val raw = GeckoLibRawAnimation.begin().thenLoop("animation.fixture.wave")
        val registrations = mutableListOf<AutoCloseable>()
        fun closeAll() {
            var failure: Throwable? = null
            for (registration in registrations.asReversed()) try { registration.close() } catch (error: Throwable) {
                failure?.addSuppressed(error) ?: run { failure = error }
            }
            failure?.let { throw it }
        }
        try {
            registrations += SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
            val listeners = Collections.synchronizedMap(WeakHashMap<PlaySession, EventListener>())
            val createListener = GlobalEventMaster.listen<PlaySessionCreateEvent> { created ->
                val session = created.session
                val listener = session.events.listen<RegistriesLoadEvent> registry@{ event ->
                    if (event.state != RegistriesLoadEvent.States.POST) return@registry
                    for ((rawId, identifier) in commandArguments) {
                        val existing = session.registries.argumentType.getOrNull(rawId)
                        require(existing == null || existing == identifier) { "Command argument ID $rawId conflicts with $existing." }
                        session.registries.argumentType.addItem(identifier, rawId)
                    }
                }
                listeners[session] = listener
            }
            registrations += AutoCloseable {
                GlobalEventMaster.unregister(createListener)
                synchronized(listeners) { listeners.forEach { (session, listener) -> session.events.unregister(listener) }; listeners.clear() }
            }
            registrations += FabricRemoteRegistrySync.register(OWNER, definitions(definitions))
            registrations += GeckoLibCompatibilityAdapter.registerPinnedExampleBlockOrders(FabricModProbe(metadata, emptySet(), GeckoLibCompatibilityAdapter))
            registrations += FabricRemoteBlockStates.register(OWNER, mapOf(blockId to fixtureFacings.map { mapOf("facing" to it) }))
            registrations += GeckoLibBlockEntityModelRegistry.register(OWNER, blockId, identity, fullBright = true)
            registrations += FabricSessionContentBridge.register(OWNER, fixtureContent)
            registrations += GeckoLibEntityModelRegistry.register(OWNER, fixture, identity)
            registrations += GeckoLibEntityTextureRegistry.register(OWNER, identity, GeckoLibEntityTextureDefinition(texture, setOf(texture)))
            registrations += GeckoLibControllerBindingRegistry.register(OWNER, identity) {
                listOf(GeckoLibControllerDefinition("world-wave", transitionSeconds = 0f,
                    predicate = GeckoLibAnimationPredicate { _, _ -> GeckoLibControllerDecision.PlayRaw(raw) }))
            }
        } catch (error: Throwable) {
            try { closeAll() } catch (cleanup: Throwable) { error.addSuppressed(cleanup) }
            throw error
        }
        Runtime.getRuntime().addShutdownHook(Thread { closeAll() })
        println("GECKO_LIVE_BOOTSTRAP entityTypes=${definitions(definitions).size} fixture=$fixture")
        Minosoft.main(launchArgs.toTypedArray())
    }
}
