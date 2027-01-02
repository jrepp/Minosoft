/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.config.settings.BooleanConfigControl
import de.bixilon.minosoft.config.settings.ConfigEntry
import de.bixilon.minosoft.config.settings.SettingsSchema
import de.bixilon.minosoft.data.registries.identified.Namespaces.minosoft
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes.RecipeBrowser
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes.RecipeOptions
import java.util.concurrent.atomic.AtomicBoolean

object JeiCompatibilityAdapter : FabricCompatibilityAdapter {
    override val id = "minosoft:jei-17.3.1.5-mc1.20.4"
    override val handledBlockers = FabricCompatibilityBlocker.entries.toSet()
    override val capabilities = setOf(
        FabricHostCapability.CONTAINER_SCREEN_EXTENSIONS,
        FabricHostCapability.RECIPE_VIEWER,
    )
    override val functionality = FabricFunctionalityCatalog.JEI

    override fun supports(metadata: FabricMetadata): Boolean {
        return metadata.id == "jei" &&
            metadata.version == "17.3.1.5" &&
            metadata.environment == "*" &&
            metadata.entrypoints == setOf("client", "jei_mod_plugin", "main") &&
            metadata.mixins == 1 &&
            metadata.accessWidener == "jei.accesswidener" &&
            metadata.nestedJars == 0
    }

    override fun activate(probe: FabricModProbe, scope: FabricRegistrationScope) {
        require(supports(probe.metadata)) { "Unsupported JEI artifact: ${probe.metadata.version}" }
        val invoked = AtomicBoolean()
        scope.own(
            FabricScreens.register(id, SCREEN_ID, "Just Enough Items") { renderer ->
                FabricModDiagnostics.hookInvoked(id, HOOK, 0L)
                if (invoked.compareAndSet(false, true)) {
                    Log.log(LogMessageType.MOD_LOADING, LogLevels.INFO) {
                        "JEI_HOOK_INVOKED hook=$HOOK recipes=${renderer.session.registries.recipes.size}"
                    }
                }
                RecipeBrowser(renderer)
            },
        )
        scope.own(
            FabricSettings.register(id, minosoft("jei_options"), "JEI settings") {
                SettingsSchema(
                    title = "JEI settings",
                    entries = listOf(
                        ConfigEntry(
                            id = "bookmarks",
                            label = "Enable recipe bookmarks",
                            defaultValue = true,
                            control = BooleanConfigControl,
                            read = RecipeOptions::bookmarksEnabled,
                            write = RecipeOptions::setBookmarksEnabled,
                        ),
                        ConfigEntry(
                            id = "ingredient_tooltips",
                            label = "Ingredient tooltips",
                            defaultValue = true,
                            control = BooleanConfigControl,
                            read = RecipeOptions::tooltipsEnabled,
                            write = RecipeOptions::setTooltipsEnabled,
                        ),
                    ),
                    persist = RecipeOptions::persist,
                )
            },
        )
        FabricModDiagnostics.hookInstalled(id, HOOK)
        scope.own(AutoCloseable { FabricModDiagnostics.hookUninstalled(id, HOOK) })
        Log.log(LogMessageType.MOD_LOADING, LogLevels.INFO) {
            "JEI_HOOK_INSTALLED hook=$HOOK source=synchronized-recipe-registry"
        }
    }

    private val SCREEN_ID = minosoft("jei_recipes")
    private const val HOOK = "recipe-viewer"
}
