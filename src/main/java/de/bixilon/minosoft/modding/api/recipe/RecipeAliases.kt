/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import java.util.function.Consumer
import mezz.jei.api.registration.IModInfoRegistration

/** Native search data. Only strings survive the registration phase. */
object RecipeAliases {
    private class Names(val values: Map<String, List<String>>)
    private val publication = ContributionPublication.shared
    private val registrations = publication.registry("recipe-mod-aliases", ResourceLocation::class.java, Names::class.java, 128)
    private val namespace = Regex("[a-z0-9_.-]{1,128}")
    private class Snapshot(val revision: Long, val tokens: Map<String, String>)
    @Volatile private var cache = Snapshot(-1, emptyMap())

    @JvmStatic
    fun registerModInfo(owner: ResourceLocation, callback: Consumer<IModInfoRegistration>): AutoCloseable {
        val names = linkedMapOf<String, MutableSet<String>>()
        var total = 0
        val thread = Thread.currentThread()
        var collecting = true
        val registration = IModInfoRegistration { mod, aliases ->
            check(Thread.currentThread() === thread && collecting) { "JEI mod info registration has ended" }
            require(namespace.matches(mod) && aliases.size in 1..(128 - total))
            for (name in aliases) {
                total++
                require(total <= 128 && name.length in 1..64 && name.isNotBlank() && name.none { it.isISOControl() || it == '@' || it == '§' })
                names.getOrPut(mod) { linkedSetOf() }.add(name.trim().lowercase())
            }
        }
        try {
            callback.accept(registration)
        } finally {
            collecting = false
        }
        return registrations.register(owner, Names(names.mapValues { it.value.toList() }))
    }

    fun searchTokens(namespace: String): String {
        val view = publication.view()
        val current = cache
        if (current.revision == view.revision) return current.tokens[namespace].orEmpty()
        val merged = mutableMapOf<String, MutableSet<String>>()
        merged["minecraft"] = linkedSetOf("mc")
        for (entry in registrations.values(view)) for ((mod, aliases) in entry.values) {
            merged.getOrPut(mod) { linkedSetOf() }.addAll(aliases)
        }
        val snapshot = Snapshot(view.revision, merged.mapValues { (_, values) ->
            values.joinToString("") { " @$it" }
        })
        cache = snapshot
        return snapshot.tokens[namespace].orEmpty()
    }
}
