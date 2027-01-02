/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.modding.api.recipe.RecipeAliases
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.identified.displayIdentifier
import de.bixilon.minosoft.data.registries.identified.displayLabel
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.theme.ThemePainter
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.items.RawItemElement
import de.bixilon.minosoft.gui.rendering.gui.elements.grid.ClippedVirtualGridElement
import de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.gui.AbstractLayout
import de.bixilon.minosoft.gui.rendering.gui.gui.elements.input.TextInputElement
import de.bixilon.minosoft.gui.rendering.gui.gui.popper.item.ItemInfoPopper
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseActions
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseButtons
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.system.window.CursorShapes
import de.bixilon.minosoft.gui.rendering.system.window.KeyChangeTypes

// Search by original mod, human label or runtime ID. Selection and bookmarks keep the exact registered item.
internal fun ingredientSearchText(runtime: ResourceLocation, source: ResourceLocation, label: String?): String =
    buildString {
        append(runtime).append(' ').append(runtime.path.replace('_', ' '))
        append(" @").append(source.namespace).append(' ').append(source)
        append(' ').append(source.path.replace('_', ' '))
        if (label != null) append(' ').append(label)
        append(RecipeAliases.searchTokens(source.namespace))
    }.lowercase()

internal fun Item.ingredientText() = ingredientSearchText(identifier, displayIdentifier, displayLabel)

/** Resolve each mod's aliases once per search, without duplicating them in every stack and recipe. */
internal class RecipeQuery(text: String) {
    private val terms = text.trim().lowercase().split(Regex("\\s+")).filter(String::isNotEmpty)
    private val aliases = mutableMapOf<String, Set<String>>()
    val empty get() = terms.isEmpty()

    private fun aliasMatches(namespace: String, term: String) = term in aliases.getOrPut(namespace) {
        val tokens = RecipeAliases.searchTokens(namespace)
        terms.filterTo(hashSetOf(), tokens::contains)
    }

    fun matches(text: String, namespace: String) = terms.all { text.contains(it) || aliasMatches(namespace, it) }

    fun matches(row: RecipeDisplay) = empty || terms.all { term ->
        row.searchText.contains(term) || row.namespaces.any { aliasMatches(it, term) }
    }
}

internal class IngredientOverlay(
    guiRenderer: GUIRenderer,
) : Element(guiRenderer), AbstractLayout<Element> {
    private val allItems: List<Item> = guiRenderer.session.registries.item
        .distinctBy { it.identifier }
        .filterNot { it.identifier.namespace == "minecraft" && it.identifier.path == "air" }
        .sortedBy { it.identifier.toString() }
    private val searchIndex = allItems.associateWith { it.ingredientText() }
    private val recipes = ButtonElement(guiRenderer, "Recipes") {
        guiRenderer.gui.push(RecipeBrowser(guiRenderer))
    }.apply {
        size = Vec2f(WIDTH, BUTTON_HEIGHT)
        parent = this@IngredientOverlay
    }
    private val search = TextInputElement(guiRenderer, maxLength = 64).apply {
        prefSize = Vec2f(WIDTH, SEARCH_HEIGHT)
        prefMaxSize = prefSize
        parent = this@IngredientOverlay
    }
    private val searchHint = TextElement(guiRenderer, "§7Search items", background = null)
    private var marks = RecipeOptions.ingredientBookmarks()
    private val grid = ClippedVirtualGridElement(
        guiRenderer = guiRenderer,
        viewportSize = Vec2f(WIDTH, GRID_HEIGHT),
        columns = COLUMNS,
        cellHeight = CELL_SIZE,
        createCell = { item: Item ->
            IngredientCell(
                guiRenderer,
                ItemStack(item, 1),
                bookmarked = item.identifier.toString() in marks,
                select = { mode -> guiRenderer.lookup(item, mode) },
                bookmark = {
                    if (RecipeOptions.toggleIngredientBookmark(item.identifier)) {
                        marks = RecipeOptions.ingredientBookmarks()
                        refresh()
                    }
                },
            )
        },
    ).apply { parent = this@IngredientOverlay }

    override var activeElement: Element? = null
        set(value) {
            if (value !== field) cacheUpToDate = false
            field = value
        }
    override var activeDragElement: Element? = null

    init {
        _size = Vec2f(WIDTH + PAD * 2f, GRID_OFFSET.y + GRID_HEIGHT + PAD)
        search.onChangeCallback = ::refresh
        refresh()
    }

    private fun refresh() {
        val query = RecipeQuery(search.value)
        val matches = if (query.empty) allItems else allItems.filter { item ->
            query.matches(searchIndex.getValue(item), item.displayIdentifier.namespace)
        }
        val filtered = if (marks.isEmpty()) matches else {
            val (pinned, others) = matches.partition { it.identifier.toString() in marks }
            pinned + others
        }
        grid.setItems(filtered)
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val painter = ThemePainter(consumer, options)
        painter.inventoryPanel(offset, size)
        painter.fill(offset + SEARCH_OFFSET - 2f, Vec2f(WIDTH + 4f, SEARCH_HEIGHT + 4f), GuiTheme.SLOT_TOP)
        recipes.render(offset + BUTTON_OFFSET, consumer, options)
        if (search.value.isEmpty() && activeElement !== search) {
            searchHint.render(offset + SEARCH_OFFSET, consumer, options)
        } else search.render(offset + SEARCH_OFFSET, consumer, options)
        grid.render(offset + GRID_OFFSET, consumer, options)
    }

    override fun forceSilentApply() {
        recipes.silentApply()
        search.silentApply()
        grid.silentApply()
        cacheUpToDate = false
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        val button = position - BUTTON_OFFSET
        if (button.x >= 0f && button.x < WIDTH && button.y >= 0f && button.y < BUTTON_HEIGHT) return recipes to button
        val searchPosition = position - SEARCH_OFFSET
        if (searchPosition.x >= 0.0f && searchPosition.y >= 0.0f && searchPosition.x < WIDTH && searchPosition.y < SEARCH_HEIGHT) {
            return search to searchPosition
        }
        val gridPosition = position - GRID_OFFSET
        if (gridPosition.x >= 0.0f && gridPosition.y >= 0.0f && gridPosition.x < WIDTH && gridPosition.y < GRID_HEIGHT) {
            return grid to gridPosition
        }
        return null
    }

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
    }

    override fun tick() {
        search.tick()
        grid.tick()
    }

    override fun onOpen() {
        recipes.onOpen()
        search.onOpen()
        grid.onOpen()
    }

    override fun onHide() {
        recipes.onHide()
        search.onHide()
        grid.onHide()
    }

    override fun onClose() {
        recipes.onClose()
        search.onClose()
        grid.onClose()
    }

    private companion object {
        const val WIDTH = 78.0f
        const val BUTTON_HEIGHT = 18f
        const val SEARCH_HEIGHT = 12f
        const val GRID_HEIGHT = 110f
        const val CELL_SIZE = 22f
        const val COLUMNS = 4
        const val PAD = 7f
        const val SPACING = 9f
        val BUTTON_OFFSET = Vec2f(PAD)
        val SEARCH_OFFSET = Vec2f(PAD, PAD + BUTTON_HEIGHT + SPACING)
        val GRID_OFFSET = Vec2f(PAD, SEARCH_OFFSET.y + SEARCH_HEIGHT + SPACING)
    }
}

private class IngredientCell(
    guiRenderer: GUIRenderer,
    private val stack: ItemStack,
    private val bookmarked: Boolean,
    private val select: (RecipeLookup) -> Unit,
    private val bookmark: () -> Unit,
) : Element(guiRenderer) {
    private val raw = RawItemElement(guiRenderer, RawItemElement.DEFAULT_SIZE, stack, this)
    private val background = ColorElement(
        guiRenderer,
        Vec2f(18.0f),
        if (bookmarked) RGBAColor(90, 75, 25, 230) else RGBAColor(35, 35, 40, 230),
    )
    private var popper: ItemInfoPopper? = null

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        background.size = size
        background.render(offset, consumer, options)
        raw.render(offset + 1.0f, consumer, options)
    }

    override fun forceSilentApply() {
        raw.silentApply()
        cacheUpToDate = false
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        context.window.cursorShape = CursorShapes.HAND
        if (RecipeOptions.tooltipsEnabled()) popper = ItemInfoPopper(guiRenderer, absolute, stack).apply { show() }
        return true
    }

    override fun onMouseLeave(): Boolean {
        context.window.resetCursor()
        popper?.hide()
        popper = null
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (action != MouseActions.PRESS) return true
        when (button) {
            MouseButtons.LEFT -> select(RecipeLookup.RECIPES)
            MouseButtons.RIGHT -> select(RecipeLookup.USES)
            MouseButtons.MIDDLE -> if (RecipeOptions.bookmarksEnabled()) bookmark()
            else -> Unit
        }
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.PRESS) return false
        if (key == KeyCodes.KEY_A && RecipeOptions.bookmarksEnabled()) {
            bookmark()
            return true
        }
        select(lookupKey(key) ?: return false)
        return true
    }

    override fun onClose() {
        popper?.hide()
        popper = null
    }
}
