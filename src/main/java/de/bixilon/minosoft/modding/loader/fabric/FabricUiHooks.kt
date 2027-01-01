/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.GUIElement
import de.bixilon.minosoft.gui.rendering.gui.elements.LayoutedElement
import de.bixilon.minosoft.modding.api.ui.ModOverlays
import de.bixilon.minosoft.modding.api.ui.UiPlacement
import de.bixilon.minosoft.modding.api.ui.UiView
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import java.util.concurrent.atomic.AtomicBoolean
import java.lang.ref.WeakReference

fun interface FabricScreenFactory {
    fun build(renderer: GUIRenderer): LayoutedElement
}

data class FabricScreenRegistration(
    val owner: String,
    val id: ResourceLocation,
    val title: String,
    val factory: FabricScreenFactory,
) {
    val active = AtomicBoolean(true)
    val screens = mutableListOf<WeakReference<GUIElement>>()
}

object FabricScreens {
    private val capabilityProviders = FabricHookRegistry<Unit>("screens")
    private val screens = linkedMapOf<ResourceLocation, FabricScreenRegistration>()

    fun install(owner: String): AutoCloseable = capabilityProviders.register(owner, Unit)
    fun providers(): List<String> = capabilityProviders.snapshot().map(FabricHostHook<Unit>::owner)

    @Synchronized
    fun register(owner: String, id: ResourceLocation, title: String, factory: FabricScreenFactory): AutoCloseable {
        require(title.isNotBlank()) { "Fabric screen title must not be blank." }
        val registration = FabricScreenRegistration(owner, id, title, factory)
        require(screens.putIfAbsent(id, registration) == null) { "Fabric screen is already registered: $id" }
        FabricModDiagnostics.hookInstalled(owner, "screen:$id")
        val closed = AtomicBoolean()
        return AutoCloseable {
            if (!closed.compareAndSet(false, true)) return@AutoCloseable
            val openScreens = synchronized(this) {
                screens.remove(id, registration)
                registration.active.set(false)
                synchronized(registration) {
                    registration.screens.mapNotNull(WeakReference<GUIElement>::get).also {
                        registration.screens.clear()
                    }
                }
            }
            for (screen in openScreens) {
                screen.context.queue += { screen.guiRenderer.gui.popIfOpen(screen) }
            }
            FabricModDiagnostics.hookUninstalled(owner, "screen:$id")
        }
    }

    @Synchronized
    fun registrations(): List<FabricScreenRegistration> = screens.values.toList()

    fun open(renderer: GUIRenderer, id: ResourceLocation): Boolean {
        val registration = synchronized(this) { screens[id] } ?: return false
        renderer.context.queue += openScreen@{
            if (!registration.active.get()) return@openScreen
            val started = System.nanoTime()
            try {
                val screen = renderer.gui.push(registration.factory.build(renderer))
                synchronized(registration) {
                    if (registration.active.get()) {
                        registration.screens.removeIf { it.get() == null }
                        registration.screens += WeakReference(screen)
                    } else {
                        renderer.gui.popIfOpen(screen)
                    }
                }
            } catch (error: Throwable) {
                Log.log(LogMessageType.MOD_LOADING, LogLevels.WARN) {
                    "FABRIC_SCREEN_FAILED owner=${registration.owner} screen=$id error=${error::class.java.simpleName}: ${error.message}"
                }
            } finally {
                FabricModDiagnostics.hookInvoked(registration.owner, "screen:$id", System.nanoTime() - started)
            }
        }
        return true
    }
}

/** Overlays themselves are loader neutral, see [ModOverlays]; this adds Fabric's diagnostics. */
object FabricHudLayers {
    private val capabilityProviders = FabricHookRegistry<Unit>("hud-layers")

    fun install(owner: String): AutoCloseable = capabilityProviders.register(owner, Unit)
    fun providers(): List<String> = capabilityProviders.snapshot().map(FabricHostHook<Unit>::owner)

    fun register(owner: String, id: ResourceLocation, placement: UiPlacement, factory: (PlaySession) -> UiView): AutoCloseable {
        val registration = ModOverlays.register(owner, id, placement, factory)
        FabricModDiagnostics.hookInstalled(owner, "hud-layer:$id")
        val closed = AtomicBoolean()
        return AutoCloseable {
            if (!closed.compareAndSet(false, true)) return@AutoCloseable
            try {
                registration.close()
            } finally {
                FabricModDiagnostics.hookUninstalled(owner, "hud-layer:$id")
            }
        }
    }
}
