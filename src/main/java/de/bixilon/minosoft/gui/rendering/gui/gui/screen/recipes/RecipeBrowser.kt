/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.modding.api.recipe.RecipePages
import de.bixilon.minosoft.modding.api.recipe.ResourceSlot
import de.bixilon.minosoft.gui.rendering.gui.gui.popper.Popper
import de.bixilon.minosoft.gui.rendering.gui.gui.popper.text.TextPopper
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.data.registries.identified.displayIdentifier
import de.bixilon.minosoft.data.registries.identified.displayLabel
import de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.theme.ThemePainter
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.HorizontalAlignments
import de.bixilon.minosoft.gui.rendering.gui.elements.input.cycle.CycleSelectorElement
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.items.RawItemElement
import de.bixilon.minosoft.gui.rendering.gui.elements.scroll.ClippedScrollPanelElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.gui.AbstractLayout
import de.bixilon.minosoft.gui.rendering.gui.gui.elements.input.TextInputElement
import de.bixilon.minosoft.gui.rendering.gui.gui.popper.item.ItemInfoPopper
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.Menu
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseActions
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseButtons
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.system.window.CursorShapes
import de.bixilon.minosoft.gui.rendering.system.window.KeyChangeTypes
import de.bixilon.minosoft.recipes.crafting.ShapedRecipe
import de.bixilon.minosoft.recipes.crafting.ShapelessRecipe

import de.bixilon.minosoft.modding.api.recipe.RecipeTransfers
import de.bixilon.minosoft.modding.api.recipe.RecipeTransferContext

internal val recipeShortcuts = mapOf(KeyCodes.KEY_R to "Recipes", KeyCodes.KEY_U to "Uses")

internal enum class RecipeLookup { RECIPES, USES }

internal fun lookupKey(key: KeyCodes): RecipeLookup? = when (key) {
    KeyCodes.KEY_R -> RecipeLookup.RECIPES
    KeyCodes.KEY_U -> RecipeLookup.USES
    else -> null
}

internal fun GUIRenderer.lookup(item: Item, mode: RecipeLookup) {
    gui.push(RecipeBrowser(this, focus = RecipeTarget.Stack(item), lookup = mode))
}

internal class RecipeBrowser(
    guiRenderer: GUIRenderer,
    initialQuery: String = "",
    private var focus: RecipeTarget? = null,
    private var lookup: RecipeLookup = RecipeLookup.RECIPES,
) : Menu(guiRenderer, preferredElementWidth = 320.0f, panel = true) {
    private val allRecipes = run {
        val providers = RecipePages.snapshot()
        val registry = guiRenderer.session.registries.recipes
        registry.namedSnapshot().entries.sortedBy { it.key.toString() }.flatMap { (id, recipe) ->
            RecipeDisplay.pages(id, recipe, providers)
        }
    }
    private val originalContainer = guiRenderer.session.player.items.opened
    private var resultOffset = 0
    private var resultCount = 0
    private val categories = listOf(ALL_CATEGORIES) + allRecipes.map(RecipeDisplay::category).distinct().sorted()
    private val search = TextInputElement(guiRenderer, maxLength = 128).apply {
        prefSize = Vec2f(WIDTH, 14f)
        prefMaxSize = Vec2f(WIDTH, 14.0f)
    }
    private val category = CycleSelectorElement(
        guiRenderer,
        options = categories,
        initialValue = ALL_CATEGORIES,
        label = { if (it == ALL_CATEGORIES) "All categories" else it.replace('_', ' ') },
    ) { refreshRecipes() }
    private val status = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
    private val panel = ClippedScrollPanelElement(guiRenderer, Vec2f(WIDTH, VIEWPORT_HEIGHT))
    private val bookmarkFilter = ButtonElement(guiRenderer, "Bookmarks: all", onSubmit = ::toggleBookmarkFilter)
    private val transfer = ButtonElement(guiRenderer, "Transfer selected recipe", disabled = true, onSubmit = ::transferSelected)
    private var bookmarksOnly = false
    private var selected: RecipeDisplay? = null

    private val browser = focus == null
    private val heading = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
    private val back = ButtonElement(guiRenderer, "Back", onSubmit = ::goBack)
    private data class Page(val item: RecipeTarget?, val mode: RecipeLookup, val selection: RecipeDisplay?, val scroll: Float,
                            val query: String, val category: String, val bookmarks: Boolean, val offset: Int = 0)
    private val history = ArrayDeque<Page>()
    private var restoring = false

    init {
        this += heading
        if (browser) {
            search.value = initialQuery
            search.onChangeCallback = { if (!restoring) refreshRecipes() }
            this += search
            this += category
            if (RecipeOptions.bookmarksEnabled()) this += bookmarkFilter
        }
        this += panel
        this += status
        this += transfer
        this += back
        refreshRecipes()
    }

    override fun forceSilentApply() {
        val filters = if (browser) {
            val field = Vec2f(minOf(WIDTH, size.x / 2), 14f)
            if (search.prefSize != field) search.prefSize = field
            if (search.prefMaxSize != field) search.prefMaxSize = field
            if (RecipeOptions.bookmarksEnabled()) 72f else 47f
        } else 0f
        val height = (size.y - 112f - filters).coerceIn(48f, VIEWPORT_HEIGHT)
        if (panel.size.y != height) panel.size = Vec2f(panel.size.x, height)
        super.forceSilentApply()
    }

    private fun browse(item: RecipeTarget, mode: RecipeLookup) {
        if (focus == item && lookup == mode) return
        if (history.size == 64) history.removeFirst()
        history.addLast(Page(focus, lookup, selected, panel.scroll.offset, search.value, category.value, bookmarksOnly, resultOffset))
        showPage(Page(item, mode, null, 0f, "", ALL_CATEGORIES, false))
    }

    private fun goBack() {
        showPage(history.removeLastOrNull() ?: return guiRenderer.gui.pop())
    }

    private fun showPage(page: Page) {
        focus = page.item
        lookup = page.mode
        selected = page.selection
        restoring = true
        search.value = page.query
        restoring = false
        category.setValue(page.category, notify = false)
        bookmarksOnly = page.bookmarks
        bookmarkFilter.text = if (bookmarksOnly) "Bookmarks: only" else "Bookmarks: all"
        refreshRecipes(page.offset)
        panel.scroll.scrollTo(page.scroll)
        panel.cacheUpToDate = false
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (activeElement !== search && type == KeyChangeTypes.PRESS) {
            when (key) {
                KeyCodes.KEY_BACKSPACE -> goBack()
                KeyCodes.KEY_PAGE_UP, KeyCodes.KEY_PAGE_DOWN -> {
                    panel.onMouseLeave()
                    val direction = if (key == KeyCodes.KEY_PAGE_UP) -1 else 1
                    val start = panel.scroll.offset
                    panel.scroll.scrollBy(panel.size.y * direction)
                    if (start == panel.scroll.offset) turnPage(direction)
                    panel.cacheUpToDate = false
                }
                else -> return super.onKey(key, type)
            }
            return true
        }
        return super.onKey(key, type)
    }

    private fun toggleBookmarkFilter() {
        bookmarksOnly = !bookmarksOnly
        bookmarkFilter.text = if (bookmarksOnly) "Bookmarks: only" else "Bookmarks: all"
        refreshRecipes()
    }

    private fun turnPage(direction: Int) {
        val next = resultOffset + direction * PAGE_SIZE
        if (next !in 0 until resultCount) return
        refreshRecipes(next)
        if (direction < 0) panel.scroll.scrollTo(panel.scroll.maximumOffset)
        panel.cacheUpToDate = false
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        val before = panel.scroll.offset
        val inside = getAt(position)?.first === panel
        val handled = super.onScroll(position, scrollOffset)
        if (inside && before == panel.scroll.offset && scrollOffset.y != 0f) {
            turnPage(if (scrollOffset.y < 0f) 1 else -1)
        }
        return handled
    }

    private fun refreshRecipes() = refreshRecipes(0)

    private fun refreshRecipes(offset: Int, preserveScroll: Boolean = false) {
        val marks = RecipeOptions.bookmarks()
        val query = RecipeQuery(search.value)
        val selectedCategory = category.value
        val item = focus
        val visible = allRecipes.filter { recipe ->
            (item == null || recipe.matches(item, lookup)) &&
            (selectedCategory == ALL_CATEGORIES || recipe.category == selectedCategory) &&
                (!bookmarksOnly || recipe.identifier.toString() in marks) &&
                query.matches(recipe)
        }
        resultCount = visible.size
        resultOffset = offset.coerceIn(0, (resultCount - 1).coerceAtLeast(0) / PAGE_SIZE * PAGE_SIZE)
        val end = minOf(resultOffset + PAGE_SIZE, resultCount)
        val window = visible.subList(resultOffset, end)
        if (window.none { it === selected }) selected = window.firstOrNull()
        panel.onMouseLeave()
        if (!preserveScroll) panel.scroll.scrollTo(0f)
        val rows = mutableListOf<Element>()
        if (resultOffset > 0) rows += ButtonElement(guiRenderer, "Previous recipes") { turnPage(-1) }
        for (recipe in window) {
            rows += RecipeCard(
                guiRenderer,
                recipe,
                selected = recipe === selected,
                preferred = item.takeIf { lookup == RecipeLookup.USES },
                browse = ::browse,
                bookmarked = recipe.identifier.toString() in marks,
                onSelect = {
                    selected = recipe
                    refreshRecipes(resultOffset, preserveScroll = true)
                },
                onBookmark = {
                    if (RecipeOptions.bookmarksEnabled() && RecipeOptions.toggleBookmark(recipe.identifier)) {
                        refreshRecipes(resultOffset, preserveScroll = true)
                    } else status.text = "Could not save bookmark"
                },
            )
        }
        if (end < resultCount) rows += ButtonElement(guiRenderer, "Next recipes") { turnPage(1) }
        panel.setRows(rows)
        val selectedRecipe = selected
        transfer.disabled = selectedRecipe == null || !RecipeTransfers.supported(
            RecipeTransferContext(guiRenderer, selectedRecipe.recipe, selectedRecipe.identifier),
        )
        val label = item?.label
        val mode = if (lookup == RecipeLookup.RECIPES) "Recipes" else "Uses"
        val range = if (resultCount > PAGE_SIZE) "${resultOffset + 1}-$end / $resultCount" else resultCount.toString()
        heading.text = (if (label == null) "Search recipes" else "$mode  /  $label") + "   ($range)"
        status.text = if (visible.isEmpty()) "No matching recipes" else "Left / R   Recipes     Right / U   Uses"
        back.text = history.lastOrNull()?.let { previous ->
            "Back  /  " + (previous.item?.label ?: "Search")
        } ?: "Back"
        transfer.text = when {
            !transfer.disabled -> "Transfer recipe   (Shift for max)"
            selectedRecipe == null -> "No recipe selected"
            (selectedRecipe.recipe is ShapedRecipe || selectedRecipe.recipe is ShapelessRecipe) &&
                guiRenderer.session.registries.recipes.isUnlocked(selectedRecipe.identifier) == false -> "Unlock recipe to transfer"
            (selectedRecipe.recipe as? ShapedRecipe)?.let { it.width > 2 || it.height > 2 } == true -> "Requires a crafting table"
            else -> "Transfer unavailable here"
        }
    }

    private fun transferSelected() {
        val recipe = selected ?: return
        if (guiRenderer.session.player.items.opened !== originalContainer) {
            status.text = "Container changed. Reopen recipes."
            transfer.disabled = true
            return
        }
        if (RecipeTransfers.transfer(RecipeTransferContext(guiRenderer, recipe.recipe, recipe.identifier))) {
            guiRenderer.gui.pop()
        } else {
            status.text = "§cNo active container transfer handler accepted ${recipe.identifier}."
        }
    }

    private companion object {
        const val WIDTH = 320.0f
        const val VIEWPORT_HEIGHT = 190.0f
        const val PAGE_SIZE = 12
        const val ALL_CATEGORIES = "*"
    }
}

private class RecipeCard(
    guiRenderer: GUIRenderer,
    private val recipe: RecipeDisplay,
    private val selected: Boolean,
    preferred: RecipeTarget?,
    browse: (RecipeTarget, RecipeLookup) -> Unit,
    bookmarked: Boolean,
    private val onSelect: () -> Unit,
    private val onBookmark: () -> Unit,
) : Element(guiRenderer), AbstractLayout<RecipeCell> {
    private val output = recipe.outputs.firstOrNull()?.item
    private val name = output?.displayLabel ?: (output?.displayIdentifier ?: recipe.resourcesOut.firstOrNull()?.choices?.first()?.resource?.id ?: recipe.identifier).path.replace('_', ' ')
    private val title = TextElement(
        guiRenderer,
        "${if (bookmarked) "★ " else ""}$name    §7${recipe.method}${recipe.resourceSummary()}",
        background = null,
        parent = this,
    )
    private val inputs = recipe.alternatives.size + recipe.resourcesIn.size
    private val stacks = buildList<RecipeCell?> {
        fun addStack(stack: ItemStack?) {
            add(stack?.let { RecipeCell(guiRenderer, browse, stack = it) })
        }
        fun addResource(slot: ResourceSlot) {
            val resource = slot.displayed((preferred as? RecipeTarget.Material)?.key)
            add(RecipeCell(guiRenderer, browse, material = RecipeSymbol(resource, slot)))
        }
        recipe.cells((preferred as? RecipeTarget.Stack)?.item?.identifier).forEach(::addStack)
        recipe.resourcesIn.forEach(::addResource)
        recipe.outputs.forEach(::addStack)
        recipe.resourcesOut.forEach(::addResource)
    }.onEach { it?.parent = this }
    private var positions = emptyList<Vec2f>()

    override var activeElement: RecipeCell? = null
    override var activeDragElement: RecipeCell? = null

    init {
        _size = Vec2f(WIDTH, HEIGHT)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val painter = ThemePainter(consumer, options)
        painter.fill(offset, size, GuiTheme.ROW)
        if (selected) painter.fill(offset, Vec2f(2f, size.y), GuiTheme.ACCENT)
        title.render(offset + Vec2f(PADDING + 2f, 4f), consumer, options)
        for ((index, position) in positions.withIndex()) {
            val start = offset + position
            if (index >= inputs) {
                painter.fill(start - 1f, Vec2f(20f), GuiTheme.ACCENT_BOTTOM)
            }
            if (index == inputs && index > 0) {
                painter.fill(start + Vec2f(-21f, 8f), Vec2f(13f, 2f), GuiTheme.TEXT_MUTED)
                for (step in 0..4) {
                    painter.fill(start + Vec2f(-12f + step, 4f + step), Vec2f(2f, 10f - step * 2f), GuiTheme.TEXT_MUTED)
                }
            }
            painter.slot(start + 1f, Vec2f(16f))
            stacks[index]?.render(start, consumer, options)
        }
    }

    override fun forceSilentApply() {
        val width = minOf(WIDTH, maxSize.x)
        title.prefMaxSize = Vec2f((width - PADDING * 2 - 2f).coerceAtLeast(1.0f), -1.0f)
        title.forceSilentApply()
        positions = recipeIconPositions(width, title.size.y, inputs, stacks.size - inputs, recipe.columns)
        stacks.forEachIndexed { index, stack ->
            stack?.offset = positions[index]
            stack?.silentApply()
        }
        _size = Vec2f(width, (positions.maxOfOrNull { it.y } ?: title.size.y) + CELL_SIZE + 7f)
        cacheUpToDate = false
    }

    override fun getAt(position: Vec2f): Pair<RecipeCell, Vec2f>? {
        for (stack in stacks) {
            if (stack == null) continue
            val inner = position - stack.offset
            if (inner.x >= 0.0f && inner.y >= 0.0f && inner.x < CELL_SIZE && inner.y < CELL_SIZE) return stack to inner
        }
        return null
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (action == MouseActions.PRESS && getAt(position) == null) {
            when (button) {
                MouseButtons.LEFT -> onSelect()
                MouseButtons.RIGHT -> if (RecipeOptions.bookmarksEnabled()) onBookmark()
                else -> Unit
            }
            return true
        }
        return super<AbstractLayout>.onMouseAction(position, button, action, count)
    }

    private companion object {
        const val WIDTH = 320.0f
        const val HEIGHT = 42.0f
        const val CELL_SIZE = 18.0f
        const val PADDING = 4.0f
    }
}

private class RecipeCell(
    guiRenderer: GUIRenderer,
    private val browse: (RecipeTarget, RecipeLookup) -> Unit,
    private val stack: ItemStack? = null,
    private var material: RecipeSymbol? = null,
) : Element(guiRenderer) {
    private val raw = stack?.let { RawItemElement(guiRenderer, RawItemElement.DEFAULT_SIZE, it, this) }
    private val target get() = stack?.let { RecipeTarget.Stack(it.item) } ?: RecipeTarget.Material(requireNotNull(material).quantity.resource)
    private var pointer: Vec2f? = null
    var offset = Vec2f.EMPTY
    private var popper: Popper? = null

    init {
        _size = Vec2f(18.0f)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        raw?.render(offset + 1.0f, consumer, options)
        material?.draw(ThemePainter(consumer, options), offset)
    }

    override fun forceSilentApply() {
        raw?.silentApply()
        cacheUpToDate = false
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        pointer = absolute
        context.window.cursorShape = CursorShapes.HAND
        if (RecipeOptions.tooltipsEnabled()) {
            popper = if (stack != null) ItemInfoPopper(guiRenderer, absolute, stack)
                else TextPopper(guiRenderer, absolute, requireNotNull(material).tooltip())
            popper?.show()
        }
        return true
    }

    override fun onMouseLeave(): Boolean {
        pointer = null
        context.window.resetCursor()
        popper?.hide()
        popper = null
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.PRESS) return false
        browse(target, lookupKey(key) ?: return false)
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (action != MouseActions.PRESS) return true
        if (button == MouseButtons.MIDDLE) {
            val current = material ?: return false
            val next = current.next()
            if (next === current) return false
            material = next
            cacheUpToDate = false
            popper?.hide()
            pointer?.let { onMouseEnter(position, it) }
            return true
        }
        val mode = when (button) {
            MouseButtons.LEFT -> RecipeLookup.RECIPES
            MouseButtons.RIGHT -> RecipeLookup.USES
            else -> return false
        }
        browse(target, mode)
        return true
    }
}
