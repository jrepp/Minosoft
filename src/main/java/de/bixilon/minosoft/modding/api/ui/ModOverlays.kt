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

package de.bixilon.minosoft.modding.api.ui

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.gui.LayoutedGUIElement
import de.bixilon.minosoft.gui.rendering.gui.hud.HUDManager
import de.bixilon.minosoft.gui.rendering.gui.hud.elements.HUDBuilder
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

internal data class ModOverlayRegistration(
    val sequence: Long,
    val owner: String,
    val builder: HUDBuilder<*>,
)

internal fun interface ModOverlayTarget {
    fun bind(registration: ModOverlayRegistration): AutoCloseable
}

internal class ModOverlayRegistry {
    private val nextSequence = AtomicLong()
    private val registrations = linkedMapOf<ResourceLocation, ModOverlayRegistration>()
    private val targets = linkedMapOf<ModOverlayTarget, MutableMap<Long, AutoCloseable>>()

    @Synchronized
    fun register(owner: String, builder: HUDBuilder<*>): AutoCloseable {
        val registration = ModOverlayRegistration(nextSequence.incrementAndGet(), owner, builder)
        require(registrations.putIfAbsent(builder.identifier, registration) == null) {
            "Overlay is already registered: ${builder.identifier}"
        }
        val attached = mutableListOf<Pair<MutableMap<Long, AutoCloseable>, AutoCloseable>>()
        try {
            for ((target, handles) in targets) {
                val handle = target.bind(registration)
                handles[registration.sequence] = handle
                attached += handles to handle
            }
        } catch (error: Throwable) {
            registrations.remove(builder.identifier, registration)
            for ((handles, handle) in attached.asReversed()) {
                handles.remove(registration.sequence, handle)
                try {
                    handle.close()
                } catch (cleanup: Throwable) {
                    error.addSuppressed(cleanup)
                }
            }
            throw error
        }
        val closed = AtomicBoolean()
        return AutoCloseable {
            if (!closed.compareAndSet(false, true)) return@AutoCloseable
            unregister(registration)
        }
    }

    @Synchronized
    fun attach(target: ModOverlayTarget): AutoCloseable {
        require(target !in targets) { "Overlay target is already attached." }
        val handles = linkedMapOf<Long, AutoCloseable>()
        targets[target] = handles
        try {
            for (registration in registrations.values) handles[registration.sequence] = target.bind(registration)
        } catch (error: Throwable) {
            targets.remove(target)
            handles.values.toList().asReversed().forEach { it.close() }
            throw error
        }
        return AutoCloseable { detach(target) }
    }

    @Synchronized
    fun owners(): List<String> = registrations.values.map(ModOverlayRegistration::owner)

    @Synchronized
    private fun unregister(registration: ModOverlayRegistration) {
        if (!registrations.remove(registration.builder.identifier, registration)) return
        for (handles in targets.values) handles.remove(registration.sequence)?.close()
    }

    @Synchronized
    private fun detach(target: ModOverlayTarget) {
        targets.remove(target)?.values?.toList()?.asReversed()?.forEach { it.close() }
    }
}

/** Displays that mods keep on screen while playing. Closing a registration removes it from every open window. */
object ModOverlays {
    private val registry = ModOverlayRegistry()

    fun register(owner: String, id: ResourceLocation, placement: UiPlacement, factory: (PlaySession) -> UiView): AutoCloseable {
        require(owner.isNotBlank()) { "An overlay needs an owner." }
        return registry.register(owner, object : HUDBuilder<LayoutedGUIElement<UiViewElement>> {
            override val identifier = id
            override fun build(guiRenderer: GUIRenderer) =
                LayoutedGUIElement(UiViewElement(guiRenderer, owner, id, factory(guiRenderer.session), placement))
        })
    }

    fun attach(manager: HUDManager): AutoCloseable = registry.attach(ModOverlayTarget { registration ->
        val active = AtomicBoolean(true)
        val applied = AtomicReference<AutoCloseable?>()
        manager.context.queue += {
            if (active.get()) {
                try {
                    applied.set(manager.registerOverlay(registration.builder))
                } catch (error: Exception) {
                    Log.log(LogMessageType.MOD_LOADING, LogLevels.WARN) {
                        "MOD_OVERLAY_FAILED owner=${registration.owner} overlay=${registration.builder.identifier} error=${error::class.java.simpleName}: ${error.message}"
                    }
                }
            }
        }
        AutoCloseable {
            if (!active.compareAndSet(true, false)) return@AutoCloseable
            manager.context.queue += { applied.getAndSet(null)?.close() }
        }
    })
}
