/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.assets.model.skeletal

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationRuntimeFactory
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationBackend
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationClip
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import java.io.InputStream

fun interface SkeletalResourceResolver {
    fun open(reference: String): InputStream?
}
data class SkeletalParseContext(
    val source: ResourceLocation,
    val resources: SkeletalResourceResolver = SkeletalResourceResolver { null },
)

interface SkeletalGeometryParser {
    val format: SkeletalContentFormat
    val suffixes: Set<String>
    fun parse(context: SkeletalParseContext, input: InputStream): SkeletalContentDocument
}

interface SkeletalAnimationParser {
    val format: SkeletalContentFormat
    val suffixes: Set<String>
    fun parse(context: SkeletalParseContext, input: InputStream): Map<String, SkeletalAnimationClip>
}

data class SkeletalParserRegistration @JvmOverloads constructor(
    val id: String,
    val geometry: SkeletalGeometryParser? = null,
    val animation: SkeletalAnimationParser? = null,
    val animationRuntimeFactory: SkeletalAnimationRuntimeFactory? = null,
) {
    init {
        require(id.isNotBlank()) { "Skeletal parser registration id must not be blank." }
        require(geometry != null || animation != null) { "Skeletal parser registration must expose geometry or animation parsing." }
    }
}

/**
 * Process-stable parser catalog. Registrations are removable and are expected
 * to be owned by the activating compatibility generation.
 */
object SkeletalContentParsers {
    private class Entry(registration: SkeletalParserRegistration) {
        private val lifecycle = Any()
        private var active = true
        private var factoryLeases = 0
        private var retiringFactory: SkeletalAnimationRuntimeFactory? = null
        private val id = registration.id
        @Volatile
        var registration: SkeletalParserRegistration? = registration
            private set

        fun create(identity: SkeletalContentIdentity, animations: Map<String, SkeletalAnimationClip>): SkeletalAnimationBackend {
            val (factory, formats) = synchronized(lifecycle) {
                check(active) { "Skeletal parser registration '$id' is retired." }
                val registration = requireNotNull(registration) { "Skeletal parser registration '$id' has been cleared." }
                val factory = requireNotNull(registration.animationRuntimeFactory) { "Skeletal parser registration '$id' has no runtime factory." }
                factoryLeases++
                factory to setOfNotNull(registration.geometry?.format, registration.animation?.format)
            }
            var failure: Throwable? = null
            var backend: SkeletalAnimationBackend? = null
            try {
                require(identity.format in formats) {
                    "Skeletal runtime factory '$id' cannot create a backend for ${identity.format}."
                }
                val created = factory.create(identity, animations)
                backend = created
                if (!isActive()) {
                    val failure = IllegalStateException("Skeletal parser registration '$id' retired during backend creation.")
                    try {
                        backend = null
                        created.close()
                    } catch (cleanup: Throwable) {
                        failure.addSuppressed(cleanup)
                    }
                    throw failure
                }
                return created
            } catch (error: Throwable) {
                failure = error
                throw error
            } finally {
                try {
                    releaseFactoryLease()
                } catch (cleanup: Throwable) {
                    val primary = failure
                    if (primary != null) {
                        primary.addSuppressed(cleanup)
                    } else {
                        try {
                            backend?.close()
                        } catch (backendCleanup: Throwable) {
                            cleanup.addSuppressed(backendCleanup)
                        }
                        throw cleanup
                    }
                }
            }
        }

        private fun isActive() = synchronized(lifecycle) { active }

        private fun releaseFactoryLease() {
            val close = synchronized(lifecycle) {
                factoryLeases--
                if (!active && factoryLeases == 0) retiringFactory.also { retiringFactory = null } else null
            }
            close?.close()
        }

        private fun closeFactory(factory: SkeletalAnimationRuntimeFactory) {
            factory.close()
        }

        fun retire() {
            val close = synchronized(lifecycle) {
                active = false
                val factory = registration?.animationRuntimeFactory
                registration = null
                if (factoryLeases == 0) factory else {
                    retiringFactory = factory
                    null
                }
            }
            close?.let(::closeFactory)
        }
    }

    private val registrations = linkedMapOf<String, Entry>()

    @Synchronized
    fun register(registration: SkeletalParserRegistration): AutoCloseable {
        val entry = Entry(registration)
        require(registrations.putIfAbsent(registration.id, entry) == null) {
            "Skeletal parser registration id is already registered: ${registration.id}"
        }
        return AutoCloseable {
            try {
                entry.retire()
            } finally {
                synchronized(this) {
                    registrations.remove(registration.id, entry)
                }
            }
        }
    }

    @Synchronized
    fun geometry(source: ResourceLocation): SkeletalGeometryParser? {
        return select(source.path, registrations.values.mapNotNull { it.registration?.geometry }) { it.suffixes }
    }

    @Synchronized
    fun animation(source: ResourceLocation): SkeletalAnimationParser? {
        return select(source.path, registrations.values.mapNotNull { it.registration?.animation }) { it.suffixes }
    }

    @Synchronized
    fun animationRuntimeFactory(format: SkeletalContentFormat): SkeletalAnimationRuntimeFactory? {
        val matches = registrations.values.filter { entry ->
            val registration = entry.registration ?: return@filter false
            registration.animationRuntimeFactory != null &&
                (registration.geometry?.format == format || registration.animation?.format == format)
        }
        require(matches.size <= 1) { "Multiple skeletal runtime factories are registered for $format." }
        val entry = matches.singleOrNull() ?: return null
        return SkeletalAnimationRuntimeFactory { identity, animations -> entry.create(identity, animations) }
    }

    @Synchronized
    fun snapshot(): List<SkeletalParserRegistration> = registrations.values.mapNotNull { it.registration }

    private fun <T> select(path: String, values: List<T>, suffixes: (T) -> Set<String>): T? {
        val matches = values.mapNotNull { parser ->
            suffixes(parser).filter { path.endsWith(it, ignoreCase = true) }.maxByOrNull(String::length)?.let { parser to it.length }
        }
        if (matches.isEmpty()) return null
        val longest = matches.maxOf { it.second }
        val selected = matches.filter { it.second == longest }.map { it.first }
        require(selected.size == 1) { "Multiple skeletal parsers match $path." }
        return selected.single()
    }
}
