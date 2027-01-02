/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe

import mezz.jei.api.ingredients.IIngredientHelper
import mezz.jei.api.ingredients.IIngredientRenderer
import mezz.jei.api.ingredients.IIngredientType
import mezz.jei.api.registration.IModIngredientRegistration
import java.util.IdentityHashMap

/** Scoped defaults for typed slots. An explicit slot renderer always takes precedence. */
internal class JeiIngredients : IModIngredientRegistration {
    private val thread = Thread.currentThread()
    private val types = IdentityHashMap<IIngredientType<*>, (JeiSlot) -> Unit>()
    private var remaining = 65536
    private var open = true

    override fun <T> register(type: IIngredientType<T>, values: Collection<T>, helper: IIngredientHelper<T>, renderer: IIngredientRenderer<T>) {
        check(open && thread === Thread.currentThread())
        open = false
        require(types.size < 128 && type !in types && values.size in 0..remaining)
        val expected = type.ingredientClass
        for (value in values) require(--remaining >= 0 && expected.isInstance(value))
        require(helper.ingredientType === type)
        types[type] = { slot -> slot.renderer(type, renderer) }
        open = true
    }

    fun freeze() {
        check(open && thread === Thread.currentThread())
        open = false
    }

    fun apply(slot: JeiSlot, type: IIngredientType<*>) {
        if (slot.renderers.none { it.type === type }) types[type]?.invoke(slot)
    }

    fun close() {
        open = false
        types.clear()
    }
}
