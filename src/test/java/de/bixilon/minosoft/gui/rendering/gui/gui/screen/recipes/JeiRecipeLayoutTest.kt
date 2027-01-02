/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.modding.api.recipe.JeiLayouts
import de.bixilon.minosoft.modding.api.recipe.RecipePages
import de.bixilon.minosoft.modding.api.recipe.RecipeResource
import de.bixilon.minosoft.modding.api.recipe.ResourceQuantity
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.modding.api.recipe.gui.JeiGraphics
import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft
import mezz.jei.api.gui.ITickTimer
import mezz.jei.api.gui.drawable.IDrawableAnimated
import mezz.jei.api.helpers.IGuiHelper
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder
import mezz.jei.api.gui.builder.IRecipeSlotBuilder
import mezz.jei.api.ingredients.IIngredientRenderer
import mezz.jei.api.ingredients.IIngredientType
import mezz.jei.api.recipe.IFocusGroup
import mezz.jei.api.recipe.RecipeIngredientRole
import mezz.jei.api.recipe.RecipeType
import mezz.jei.api.recipe.category.IRecipeCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JeiRecipeLayoutTest {
    private val id = minecraft("plate")
    private val kind = minecraft("press")
    private val type = RecipeType.create("minecraft", "press", String::class.java)
    private val recipe = object : Recipe { override val category = null }
    private val adapter = object : JeiLayouts.Adapter {
        override fun resolve(category: ResourceLocation, record: Any) = JeiLayouts.Target(id, recipe)
        override fun stack(type: IIngredientType<*>?, value: Any) = ItemStack(object : Item(minecraft(value as String)) {}, 1)
    }

    private val fluids = object : JeiLayouts.ResourceAdapter, JeiLayouts.Adapter by adapter {
        override fun resource(type: IIngredientType<*>?, value: Any) = value as? ResourceQuantity
    }

    private fun layouts(build: (IRecipeLayoutBuilder) -> Unit) = JeiLayouts().apply {
        addRecipeCategories(object : IRecipeCategory<String> {
            override fun getRecipeType() = type
            override fun setRecipe(builder: IRecipeLayoutBuilder, recipe: String, focuses: IFocusGroup) = build(builder)
        })
        freeze()
    }

    @Test
    fun nativeLookupUsesAllChoicesAndKeepsGaps() {
        lateinit var retained: IRecipeSlotBuilder
        val layouts = layouts { builder ->
            retained = builder.addSlot(RecipeIngredientRole.INPUT, 18, 0)
            retained.addIngredientsUnsafe(listOf("iron", "copper"))
            builder.addSlot(RecipeIngredientRole.INPUT, 0, 18).addIngredientsUnsafe(listOf("die"))
            builder.addSlot(RecipeIngredientRole.OUTPUT, 80, 0).addIngredientsUnsafe(listOf("plate"))
        }
        val binding = requireNotNull(layouts.bind(type, kind, "press", adapter))
        layouts.close()
        assertFailsWith<IllegalStateException> { retained.addIngredientsUnsafe(listOf("late")) }
        val provider = RecipePages.Provider { _, _ -> listOf(binding.page) }
        val row = RecipeDisplay.pages(id, recipe, provider).single()
        assertEquals(2, row.columns)
        assertEquals(listOf(null, "copper", "die", null), row.cells(minecraft("copper")).map { it?.item?.identifier?.path })
        assertTrue(row.matches(minecraft("iron"), RecipeLookup.USES))
        assertTrue(row.matches(minecraft("copper"), RecipeLookup.USES))
        assertTrue(row.matches(id, RecipeLookup.RECIPES))
    }

    @Test
    fun resourceOnlyOutputPreservesQuantitiesAlternativesAndDirection() {
        val water = ResourceQuantity(RecipeResource(minecraft("fluid"), minecraft("water")), 250L, minecraft("mb"))
        val lava = water.copy(resource = water.resource.copy(id = minecraft("lava")), amount = 500L)
        val steam = water.copy(resource = water.resource.copy(id = minecraft("steam")))
        val layouts = layouts { builder ->
            builder.addSlot(RecipeIngredientRole.INPUT, 0, 0).addItemStacks(listOf("iron", "copper"))
            builder.addSlot(RecipeIngredientRole.CATALYST, 18, 0).setFluidRenderer(1000L, true, 16, 48)
                .addIngredientsUnsafe(listOf(water, lava))
            builder.addSlot(RecipeIngredientRole.OUTPUT, 36, 0).addIngredientsUnsafe(listOf(steam))
        }
        val page = requireNotNull(layouts.bind(type, kind, "press", fluids)).page
        layouts.close()
        assertEquals(listOf(water, lava), page.resourceInputs.single().choices)
        assertTrue(page.resourceInputs.single().retained)
        assertEquals(steam, page.resourceOutputs.single().choices.single())
        assertTrue(page.outputs.isEmpty())
        assertEquals(1, page.columns)
        val row = RecipeDisplay.pages(id, recipe, RecipePages.Provider { _, _ -> listOf(page) }).single()
        assertTrue(row.matches(minecraft("copper"), RecipeLookup.USES))
        assertTrue(row.matches(RecipeTarget.Material(lava.resource), RecipeLookup.USES))
        assertTrue(row.matches(RecipeTarget.Material(steam.resource), RecipeLookup.RECIPES))
    }

    @Test
    fun customRendererChecksDimensionsAndExpiresWithTheLayout() {
        val material = IIngredientType { String::class.java }
        val renderer = object : IIngredientRenderer<String> {}
        assertEquals(16, renderer.width)
        assertEquals(16, renderer.height)
        lateinit var slot: IRecipeSlotBuilder
        val layouts = layouts { builder ->
            slot = builder.addSlot(RecipeIngredientRole.OUTPUT, 0, 0)
            for ((width, height) in listOf(0 to 16, 16 to 4097)) {
                val invalid = object : IIngredientRenderer<String> {
                    override fun getWidth() = width
                    override fun getHeight() = height
                }
                assertFailsWith<IllegalArgumentException> { slot.setCustomRenderer(material, invalid) }
            }
            slot.setCustomRenderer(material, renderer).addIngredient(material, "plate")
        }
        val page = requireNotNull(layouts.bind(type, kind, "press", adapter)).page
        assertEquals(id, page.outputs.single().item.identifier)
        assertFailsWith<IllegalStateException> { slot.setCustomRenderer(material, renderer) }
    }

    @Test
    fun croppedAnimatedSpritesPreserveUvsAndRejectExcessWork() {
        val image = IGuiHelper.INSTANCE.drawableBuilder(JeiMinecraft.Id("example:machine"), 8, 0, 16, 16)
            .setTextureSize(32, 16)
        val timer = object : ITickTimer {
            override fun getValue() = 1
            override fun getMaxValue() = 2
        }
        val graphics = JeiGraphics(16, 16)
        graphics.enableScissor(2, 0, 16, 16)
        image.buildAnimated(timer, IDrawableAnimated.StartDirection.LEFT).draw(graphics)
        graphics.disableScissor()
        val draw = graphics.finish().single()
        assertEquals(2f, draw.x)
        assertEquals(8f, draw.right)
        assertEquals(10f / 32, draw.u)
        assertEquals(0.5f, draw.u2)
        val overflow = JeiGraphics(16, 16)
        assertFailsWith<IllegalArgumentException> { repeat(513) { overflow.fill(0, 0, 1, 1, -1) } }
        assertFailsWith<IllegalArgumentException> { overflow.pose().scale(Float.NaN, 1f, 1f) }
        assertFailsWith<IllegalStateException> { overflow.disableScissor() }
    }

    @Test
    fun platformStackAndFluidCallbacksFollowDisplayedChoice() {
        val platform = object : JeiLayouts.PlatformAdapter(minecraft("mb"), { ItemStack(object : Item(it) {}, 1) }) {
            override fun resolve(category: ResourceLocation, record: Any) = JeiLayouts.Target(id, recipe)
        }
        val layouts = layouts { builder ->
            val slot = builder.addSlot(RecipeIngredientRole.INPUT, 0, 0)
            slot.addFluidStack(JeiMinecraft.Fluid(JeiMinecraft.Id("water")), 500L)
            slot.addFluidStack(JeiMinecraft.Fluid(JeiMinecraft.Id("lava")), 250L)
            slot.addTooltipCallback { view, lines ->
                val choice = view.displayedIngredient.orElseThrow().ingredient as JeiMinecraft.FluidStack
                lines.add(JeiMinecraft.Component.literal(choice.fluid.id.path))
            }
            builder.addSlot(RecipeIngredientRole.OUTPUT, 30, 0).addItemStack(JeiMinecraft.Stack(JeiMinecraft.Id("plate"), 3))
        }
        val page = requireNotNull(layouts.bind(type, kind, "press", platform)).page
        assertEquals(3, page.outputs.single().count)
        assertEquals(250L, page.resourceInputs.single().choices[1].amount)
        val hooks = requireNotNull(page.presentation)
        assertEquals(listOf("fluid", "lava"), hooks.tooltip(0, 1, false, "fluid"))
        assertEquals(listOf("fluid", "water"), hooks.tooltip(0, 0, false, "fluid"))
    }

    @Test
    fun failedRendererDiscardsPartialDrawAndKeepsTooltipWorking() {
        var calls = 0
        val material = IIngredientType { String::class.java }
        val layouts = layouts { builder ->
            builder.addSlot(RecipeIngredientRole.OUTPUT, 0, 0).addIngredient(material, "plate")
                .setCustomRenderer(material, object : IIngredientRenderer<String> {
                    override fun render(graphics: JeiGraphics, ingredient: String) {
                        calls++
                        graphics.fill(0, 0, 10, 10, -1)
                        throw NoSuchMethodError("unsupported method")
                    }
                    override fun getTooltip(ingredient: String, flag: JeiMinecraft.Flag) = listOf(JeiMinecraft.Component.literal(ingredient))
                })
        }
        val hooks = requireNotNull(layouts.bind(type, kind, "press", adapter)?.page?.presentation)
        repeat(2) { assertNull(hooks.draw(0, 0)) }
        assertEquals(1, calls)
        assertEquals(listOf("plate"), hooks.tooltip(0, 0, false, "native"))
    }

    @Test
    fun ambiguousResourcesSkipTheWholeLayout() {
        val water = ResourceQuantity(RecipeResource(minecraft("fluid"), minecraft("water")), 250L)
        for (choices in listOf(listOf(water, "bucket"), listOf(water, water))) {
            val layouts = layouts { builder ->
                builder.addSlot(RecipeIngredientRole.OUTPUT, 0, 0).addIngredientsUnsafe(choices)
            }
            assertNull(layouts.bind(type, kind, "press", fluids))
        }
    }

    @Test
    fun boundsRejectExcessiveSlotsAndAvoidMisleadingOutputs() {
        val excessive = layouts { builder ->
            repeat(49) { builder.addSlot(RecipeIngredientRole.INPUT, it, 0) }
        }
        assertFailsWith<IllegalArgumentException> { excessive.bind(type, kind, "press", adapter) }
        val ambiguous = layouts { builder ->
            builder.addSlot(RecipeIngredientRole.OUTPUT, 0, 0).addIngredientsUnsafe(listOf("a", "b"))
        }
        assertNull(ambiguous.bind(type, kind, "press", adapter))
        assertNull(ambiguous.bind(RecipeType.create("minecraft", "press", Int::class.java), kind, 1, adapter))
    }
}
