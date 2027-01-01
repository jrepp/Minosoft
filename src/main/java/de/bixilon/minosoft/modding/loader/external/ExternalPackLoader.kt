/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.external

import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.runtime.lifecycle.ModActivationSlot
import de.bixilon.minosoft.modding.loader.fabric.FabricPackLoader
import de.bixilon.minosoft.modding.loader.neoforge.NeoForgePackLoader
import java.nio.file.Files
import java.nio.file.Path

/** Bootstrap owns one handle; source-format selection stays at this edge. */
object ExternalPackLoader {
    private val activations = ModActivationSlot<ModRegistrationScope, Unit>(::ModRegistrationScope)

    fun activate(root: Path): AutoCloseable = activations.activate { scope ->
        val fabric = Files.isRegularFile(root.resolve("metadata/fabric.mod.json"))
        val external = Files.isRegularFile(root.resolve("metadata/external-modpack.json"))
        require(fabric != external) { "Expected one unambiguous external pack descriptor in $root" }
        scope.own(if (fabric) FabricPackLoader.activate(root) else NeoForgePackLoader.activate(root))
    }
}
