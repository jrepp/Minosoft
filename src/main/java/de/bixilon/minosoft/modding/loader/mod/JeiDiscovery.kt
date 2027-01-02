/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.mod

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.modding.api.recipe.JeiLayouts
import de.bixilon.minosoft.modding.api.recipe.gui.JeiGuiMappings
import de.bixilon.minosoft.modding.api.recipe.gui.LegacyApi
import de.bixilon.minosoft.modding.api.recipe.gui.LegacyJei
import de.bixilon.minosoft.modding.loader.LoaderUtil.classpathResources
import de.bixilon.minosoft.modding.loader.LoaderUtil.contents
import mezz.jei.api.IModPlugin
import org.objectweb.asm.AnnotationVisitor
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Opcodes

/** Inventory is passive. Only an already trusted mod owner can supply the live recipe adapter. */
class JeiDiscovery internal constructor(private val mod: MinosoftMod) {
    private var entries = emptyList<String>()
    val plugins get() = entries.toList()

    internal fun prepare(overrides: Map<String, JeiGuiMappings>) {
        val contents = mod.classLoader.classpathResources.contents
        val classes = mutableListOf<String>()
        val found = sortedSetOf<String>()
        var legacy = false
        var modern = false
        var intermediary = false
        val token = "mezz/jei/api/".encodeToByteArray()
        var remaining = 256L * 1024 * 1024
        for ((path, entry) in contents) {
            if (!path.endsWith(".class") || path.startsWith("META-INF/") || path.startsWith("mezz/jei/")) continue
            val bytes = entry.resourceBytes ?: continue
            if ((0..bytes.size - token.size).none { start ->
                    bytes[start] == token[0] && java.util.Arrays.equals(bytes, start, start + token.size, token, 0, token.size)
                }) continue
            remaining -= bytes.size
            require(remaining >= 0)
            val text = bytes.toString(Charsets.ISO_8859_1)
            require(bytes.size <= 4194304 && classes.size < 4096)
            classes.add(path)
            intermediary = intermediary || "net/minecraft/class_" in text
            if ("Lmezz/jei/api/JeiPlugin;" !in text && "Lmezz/jei/api/JEIPlugin;" !in text) continue
            val reader = ClassReader(bytes)
            reader.accept(object : ClassVisitor(Opcodes.ASM9) {
                override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor? {
                    when (descriptor) {
                        "Lmezz/jei/api/JeiPlugin;" -> modern = true
                        "Lmezz/jei/api/JEIPlugin;" -> legacy = true
                        else -> return null
                    }
                    require(path == reader.className + ".class" && found.size < 32)
                    found.add(reader.className.replace('/', '.'))
                    return null
                }
            }, ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES)
        }
        if (found.isEmpty()) return
        require(!(legacy && modern)) { "Separate JEI 4 and JEI 17 plugins into distinct mod archives" }
        val profile = when {
            legacy -> JeiGuiMappings.FORGE_1122
            intermediary -> JeiGuiMappings.FABRIC_1204
            else -> JeiGuiMappings.NEOFORGE_1204
        }
        for (path in classes) {
            if (path in overrides) continue
            val entry = contents.getValue(path)
            entry.resourceBytes = profile.adapt(entry.resourceBytes)
        }
        entries = found.toList()
    }

    fun register(scope: ModRegistrationScope, owner: ResourceLocation, adapter: JeiLayouts.Adapter,
                 legacyRecipes: Collection<Any> = emptyList()): AutoCloseable {
        check(!scope.closed)
        require(entries.isNotEmpty()) { "No JEI plugins discovered in this mod" }
        val group = ModRegistrationScope()
        val publication = ContributionPublication.shared
        return publication.prepare {
            for ((i, name) in entries.withIndex()) {
                val type = mod.classLoader.loadClass(name)
                require(type.classLoader === mod.classLoader)
                require(IModPlugin::class.java.isAssignableFrom(type) || LegacyApi.Plugin::class.java.isAssignableFrom(type))
                val instance = type.getConstructor().newInstance()
                val plugin = if (instance is LegacyApi.Plugin) LegacyJei(instance, legacyRecipes) else instance
                val id = if (i == 0) owner else ResourceLocation(owner.namespace, owner.path + "/jei_" + i)
                group.registerJei(id, plugin, adapter)
            }
            scope.own(object : ContributionPublication.Boundary {
                override fun close() = publication.withdraw { group.close() }
            })
        }
    }
}
