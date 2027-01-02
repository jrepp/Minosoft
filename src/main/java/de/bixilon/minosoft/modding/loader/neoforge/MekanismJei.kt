/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.modding.api.recipe.JeiPresentation
import de.bixilon.minosoft.modding.api.recipe.JeiResourceRenderers
import de.bixilon.minosoft.modding.api.recipe.ResourceQuantity
import de.bixilon.minosoft.modding.api.recipe.gui.JeiGraphics
import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft
import de.bixilon.minosoft.modding.api.recipe.gui.MekanismGui
import de.bixilon.minosoft.modding.api.recipe.gui.MekanismIngredients
import mezz.jei.api.ingredients.IIngredientHelper
import mezz.jei.api.ingredients.IIngredientRenderer
import mezz.jei.api.ingredients.IIngredientType
import mezz.jei.api.registration.IModIngredientRegistration
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Attach the pinned ingredient callbacks to the existing session-authoritative machine recipes. */
object MekanismJei {
    private const val PREFIX = "mekanism/client/recipe_viewer/jei/"
    private val names = listOf("MekanismJEI", "ChemicalStackRenderer", "ChemicalStackRenderer\$TooltipMode").map { PREFIX + it }
    private val kinds = listOf("gas", "infuse_type", "pigment", "slurry")

    private fun classes(jar: Path): Map<String, ByteArray> {
        val bytes = Files.newInputStream(jar).use { it.readNBytes(16 * 1024 * 1024 + 1) }
        require(bytes.size <= 16 * 1024 * 1024)
        val hash = java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
        require(hash == NeoForgePackPreflight.ARTIFACT_SHA256)
        val found = mutableMapOf<String, ByteArray>()
        ZipInputStream(bytes.inputStream()).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                if (!entry.name.endsWith(".class")) continue
                val path = entry.name.removeSuffix(".class")
                if (path !in names) continue
                val data = input.readNBytes(524289)
                require(data.size <= 524288 && found.put(path, data) == null)
            }
        }
        require(found.size == names.size)
        return found
    }

    private fun chemical(kind: String, key: String): MekanismGui.Chemical {
        val id = JeiMinecraft.Id(key)
        val liquid = MekanismFluidMaterials.all[key]
        val icon = when (kind) {
            "pigment" -> "mekanism:pigment/base"
            "slurry" -> if (id.path.startsWith("dirty_")) "mekanism:slurry/dirty" else "mekanism:slurry/clean"
            "infuse_type" -> "mekanism:infuse_type/base"
            else -> liquid?.texture ?: "mekanism:liquid/liquid"
        }
        return MekanismGui.Chemical(id, JeiMinecraft.Id(icon), liquid?.color?.rgb ?: 0xffffff, id.path.replace('_', ' '))
    }

    fun register(jar: Path, catalog: RemoteRegistryCatalog): AutoCloseable {
        val materials = kinds.associateWith { kind ->
            val source = catalog.registries.getValue("mekanism:$kind")
            require(source.size <= 16384)
            source.keys.map { chemical(kind, it) }
        }
        val plugin = MekanismIngredients.load(classes(jar), materials)
        val renderers = mutableMapOf<String, JeiResourceRenderers.Provider>()
        plugin.registerIngredients(object : IModIngredientRegistration {
            override fun <T> register(type: IIngredientType<T>, values: Collection<T>, helper: IIngredientHelper<T>, renderer: IIngredientRenderer<T>) {
                require(type === helper.ingredientType && type.ingredientClass == MekanismGui.Quantity::class.java)
                val kind = (helper as MekanismIngredients.Helper).registry
                val index = values.associate { value ->
                    val chemical = (value as MekanismGui.Quantity).type
                    chemical.id.toString() to chemical
                }
                require(index.size == materials.getValue(kind).count { !it.isEmptyType })
                val provider = object : JeiResourceRenderers.Provider {
                    private fun resolve(quantity: ResourceQuantity): T? {
                        if (quantity.resource.tag) return null
                        val material = index[quantity.resource.id.toString()] ?: return null
                        return type.ingredientClass.cast(MekanismGui.Quantity(material, quantity.amount))
                    }
                    override fun draw(quantity: ResourceQuantity): JeiPresentation.Frame? {
                        val value = resolve(quantity) ?: return null
                        val graphics = JeiGraphics(renderer.width, renderer.height)
                        renderer.render(graphics, value)
                        return JeiPresentation.Frame(renderer.width, renderer.height, graphics.finish())
                    }
                    override fun tooltip(quantity: ResourceQuantity, advanced: Boolean): List<String>? {
                        val value = resolve(quantity) ?: return null
                        val flag = if (advanced) JeiMinecraft.Flag.ADVANCED else JeiMinecraft.Flag.NORMAL
                        return renderer.getTooltip(value, flag).map { it.string }
                    }
                }
                require(renderers.put("mekanism:$kind", provider) == null)
            }
        })
        check(renderers.size == kinds.size)
        return JeiResourceRenderers.register(ResourceLocation.of("mekanism:jei_chemicals"), object : JeiResourceRenderers.Provider {
            override fun draw(quantity: ResourceQuantity) = renderers[quantity.resource.registry.toString()]?.draw(quantity)
            override fun tooltip(quantity: ResourceQuantity, advanced: Boolean) =
                renderers[quantity.resource.registry.toString()]?.tooltip(quantity, advanced)
        })
    }
}
