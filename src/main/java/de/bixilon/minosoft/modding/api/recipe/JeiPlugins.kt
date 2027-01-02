/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import mezz.jei.api.registration.IModInfoRegistration

/** Explicit bridge for already loaded, trusted plugin instances. Does not scan or execute arbitrary pack jars. */
object JeiPlugins {
    /** Avoid enumerating plugin methods. Other method descriptors may reference absent Minecraft classes. */
    @JvmStatic
    fun registerModInfo(owner: ResourceLocation, plugin: Any): AutoCloseable {
        val loader = plugin.javaClass.classLoader
        val api = Class.forName("mezz.jei.api.IModPlugin", false, loader)
        require(api.isInterface && api.isInstance(plugin)) { "Expected a JEI IModPlugin instance" }
        require(Class.forName(IModInfoRegistration::class.java.name, false, loader) === IModInfoRegistration::class.java) {
            "JEI plugin must share the host registration interface"
        }
        val signature = MethodType.methodType(Void.TYPE, IModInfoRegistration::class.java)
        val callback = MethodHandles.publicLookup().findVirtual(api, "registerModInfo", signature).bindTo(plugin)
        return RecipeAliases.registerModInfo(owner) { callback.invokeWithArguments(it) }
    }
}
