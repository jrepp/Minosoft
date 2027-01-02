/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.modding.api.item.InventoryActions
import de.bixilon.minosoft.modding.api.recipe.RecipePages
import de.bixilon.minosoft.modding.api.recipe.ResourceSlot
import de.bixilon.minosoft.gui.rendering.gui.gui.popper.Popper
import de.bixilon.minosoft.gui.rendering.gui.gui.popper.text.TextPopper
import de.bixilon.minosoft.config.settings.BooleanConfigControl
import de.bixilon.minosoft.config.settings.ConfigEntry
import de.bixilon.minosoft.config.settings.SettingsSchema
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.data.registries.identified.Namespaces.minosoft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.identified.displayIdentifier
import de.bixilon.minosoft.data.registries.identified.displayLabel
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.theme.ThemePainter
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.HorizontalAlignments
import de.bixilon.minosoft.gui.rendering.gui.elements.input.cycle.CycleSelectorElement
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.items.RawItemElement
import de.bixilon.minosoft.gui.rendering.gui.elements.grid.ClippedVirtualGridElement
import de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement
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
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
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
        scope.own(FabricRecipeTransfers.register(id, CraftingGridTransfer))
        for ((key, label) in listOf(KeyCodes.KEY_R to "Recipes", KeyCodes.KEY_U to "Uses")) {
            val mode = requireNotNull(lookupKey(key))
            scope.own(InventoryActions.register(minosoft("jei_" + mode.name.lowercase()), key, label) { renderer, slot ->
                renderer.session.registries.item[slot.item]?.let { renderer.lookup(it, mode) }
            })
        }
        val invoked = AtomicBoolean()
        scope.own(
            FabricScreens.register(id, SCREEN_ID, "Just Enough Items") { renderer ->
                FabricModDiagnostics.hookInvoked(id, HOOK, 0L)
                if (invoked.compareAndSet(false, true)) {
                    Log.log(LogMessageType.MOD_LOADING, LogLevels.INFO) {
                        "JEI_HOOK_INVOKED hook=$HOOK recipes=${renderer.session.registries.recipes.size}"
                    }
                }
                JeiRecipeMenu(renderer)
            },
        )
        scope.own(
            FabricContainerScreenExtensions.register(id, EXTENSION_ID) { context ->
                FabricContainerScreenExtension(
                    offset = Vec2f(-106f, -4f),
                    element = JeiIngredientOverlayElement(context.renderer),
                    creativeTabLabel = "Recipes",
                )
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
                            read = JeiOptions::bookmarksEnabled,
                            write = JeiOptions::setBookmarksEnabled,
                        ),
                        ConfigEntry(
                            id = "ingredient_tooltips",
                            label = "Ingredient tooltips",
                            defaultValue = true,
                            control = BooleanConfigControl,
                            read = JeiOptions::tooltipsEnabled,
                            write = JeiOptions::setTooltipsEnabled,
                        ),
                    ),
                    persist = JeiOptions::persist,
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
    private val EXTENSION_ID = minosoft("jei_container")
    private const val HOOK = "recipe-viewer"
}

internal enum class JeiLookup { RECIPES, USES }

internal fun lookupKey(key: KeyCodes): JeiLookup? = when (key) {
    KeyCodes.KEY_R -> JeiLookup.RECIPES
    KeyCodes.KEY_U -> JeiLookup.USES
    else -> null
}

private fun GUIRenderer.lookup(item: Item, mode: JeiLookup) {
    gui.push(JeiRecipeMenu(this, focus = RecipeTarget.Stack(item), lookup = mode))
}

internal class JeiRecipeMenu(
    guiRenderer: GUIRenderer,
    initialQuery: String = "",
    private var focus: RecipeTarget? = null,
    private var lookup: JeiLookup = JeiLookup.RECIPES,
) : Menu(guiRenderer, preferredElementWidth = 320.0f, panel = true) {
    private val allRecipes = run {
        val providers = RecipePages.snapshot()
        val registry = guiRenderer.session.registries.recipes
        registry.toList().flatMap { recipe ->
            val id = registry.getResourceLocation(recipe) ?: return@flatMap emptyList()
            RecipeDisplay.pages(id, recipe, providers)
        }.sortedBy { it.identifier.toString() }
    }
    private val categories = listOf(ALL_CATEGORIES) + allRecipes.map(RecipeDisplay::category).distinct().sorted()
    private val search = TextInputElement(guiRenderer, maxLength = 128).apply {
        size = Vec2f(WIDTH, 14f)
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
    private data class Page(val item: RecipeTarget?, val mode: JeiLookup, val selection: RecipeDisplay?, val scroll: Float,
                            val query: String, val category: String, val bookmarks: Boolean)
    private val history = ArrayDeque<Page>()
    private var restoring = false

    init {
        this += heading
        if (browser) {
            search.value = initialQuery
            search.onChangeCallback = { if (!restoring) refreshRecipes() }
            this += search
            this += category
            if (JeiOptions.bookmarksEnabled()) this += bookmarkFilter
        }
        this += panel
        this += status
        this += transfer
        this += back
        refreshRecipes()
    }

    override fun forceSilentApply() {
        val filters = if (browser) {
            search.prefMaxSize = Vec2f(minOf(WIDTH, size.x / 2), 14f)
            if (JeiOptions.bookmarksEnabled()) 72f else 47f
        } else 0f
        val height = (size.y - 112f - filters).coerceIn(48f, VIEWPORT_HEIGHT)
        if (panel.size.y != height) panel.size = Vec2f(panel.size.x, height)
        super.forceSilentApply()
    }

    private fun browse(item: RecipeTarget, mode: JeiLookup) {
        if (focus == item && lookup == mode) return
        if (history.size == 64) history.removeFirst()
        history.addLast(Page(focus, lookup, selected, panel.scroll.offset, search.value, category.value, bookmarksOnly))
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
        refreshRecipes()
        panel.scroll.scrollTo(page.scroll)
        panel.cacheUpToDate = false
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (activeElement !== search && type == KeyChangeTypes.PRESS) {
            when (key) {
                KeyCodes.KEY_BACKSPACE -> goBack()
                KeyCodes.KEY_PAGE_UP, KeyCodes.KEY_PAGE_DOWN -> {
                    panel.onMouseLeave()
                    panel.scroll.scrollBy(panel.size.y * if (key == KeyCodes.KEY_PAGE_UP) -1f else 1f)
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

    private fun refreshRecipes() {
        val terms = search.value.trim().lowercase().split(Regex("\\s+")).filter(String::isNotEmpty)
        val selectedCategory = category.value
        val item = focus
        val visible = allRecipes.filter { recipe ->
            (item == null || recipe.matches(item, lookup)) &&
            (selectedCategory == ALL_CATEGORIES || recipe.category == selectedCategory) &&
                (!bookmarksOnly || JeiOptions.bookmarked(recipe.identifier)) &&
                (terms.isEmpty() || recipe.searchText.let { text -> terms.all(text::contains) })
        }
        if (visible.none { it === selected }) selected = visible.firstOrNull()
        panel.onMouseLeave()
        panel.setRows(visible.take(ClippedScrollPanelElement.MAX_ROWS).map { recipe ->
            JeiRecipeCardElement(
                guiRenderer,
                recipe,
                selected = recipe === selected,
                preferred = item.takeIf { lookup == JeiLookup.USES },
                browse = ::browse,
                bookmarked = JeiOptions.bookmarked(recipe.identifier),
                onSelect = {
                    selected = recipe
                    refreshRecipes()
                },
                onBookmark = {
                    JeiOptions.toggleBookmark(recipe.identifier)
                    JeiOptions.persist()
                    refreshRecipes()
                },
            )
        })
        val selectedRecipe = visible.firstOrNull { it === selected }
        transfer.disabled = selectedRecipe == null || !FabricRecipeTransfers.supported(
            FabricRecipeTransferContext(guiRenderer, selectedRecipe.recipe),
        )
        val label = item?.label
        val mode = if (lookup == JeiLookup.RECIPES) "Recipes" else "Uses"
        heading.text = (if (label == null) "Search recipes" else "$mode  /  $label") + "   (" + visible.size + ")"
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
        if (FabricRecipeTransfers.transfer(FabricRecipeTransferContext(guiRenderer, recipe.recipe))) {
            guiRenderer.gui.pop()
        } else {
            status.text = "§cNo active container transfer handler accepted ${recipe.identifier}."
        }
    }

    private companion object {
        const val WIDTH = 320.0f
        const val VIEWPORT_HEIGHT = 190.0f
        const val ALL_CATEGORIES = "*"
    }
}

// Search by original mod, human label or runtime ID. Selection and bookmarks keep the exact registered item.
internal fun ingredientSearchText(runtime: ResourceLocation, source: ResourceLocation, label: String?): String =
    buildString {
        append(runtime).append(' ').append(runtime.path.replace('_', ' '))
        append(" @").append(source.namespace).append(' ').append(source)
        append(' ').append(source.path.replace('_', ' '))
        if (label != null) append(' ').append(label)
    }.lowercase()

internal fun Item.ingredientText() = ingredientSearchText(identifier, displayIdentifier, displayLabel)

private class JeiIngredientOverlayElement(
    guiRenderer: GUIRenderer,
) : Element(guiRenderer), AbstractLayout<Element> {
    private val allItems: List<Item> = guiRenderer.session.registries.item
        .distinctBy { it.identifier }
        .filterNot { it.identifier.namespace == "minecraft" && it.identifier.path == "air" }
        .sortedBy { it.identifier.toString() }
    private val searchIndex = allItems.associateWith { it.ingredientText() }
    private val recipes = ButtonElement(guiRenderer, "Recipes") {
        guiRenderer.gui.push(JeiRecipeMenu(guiRenderer))
    }.apply {
        size = Vec2f(WIDTH, BUTTON_HEIGHT)
        parent = this@JeiIngredientOverlayElement
    }
    private val search = TextInputElement(guiRenderer, maxLength = 64).apply {
        prefMaxSize = Vec2f(WIDTH, SEARCH_HEIGHT)
        parent = this@JeiIngredientOverlayElement
    }
    private val searchHint = TextElement(guiRenderer, "§7Search items", background = null)
    private val grid = ClippedVirtualGridElement(
        guiRenderer = guiRenderer,
        viewportSize = Vec2f(WIDTH, GRID_HEIGHT),
        columns = COLUMNS,
        cellHeight = CELL_SIZE,
        createCell = { item: Item ->
            JeiIngredientCellElement(
                guiRenderer,
                ItemStack(item, 1),
                bookmarked = JeiOptions.ingredientBookmarked(item.identifier),
                select = { mode -> guiRenderer.lookup(item, mode) },
                bookmark = {
                    JeiOptions.toggleIngredientBookmark(item.identifier)
                    JeiOptions.persist()
                    refresh()
                },
            )
        },
    ).apply { parent = this@JeiIngredientOverlayElement }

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
        val terms = search.value.trim().lowercase().split(Regex("\\s+")).filter(String::isNotEmpty)
        val filtered = allItems.filter { item ->
            terms.all(searchIndex.getValue(item)::contains)
        }.sortedWith(compareByDescending<Item> { JeiOptions.ingredientBookmarked(it.identifier) }.thenBy { it.identifier.toString() })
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

private class JeiIngredientCellElement(
    guiRenderer: GUIRenderer,
    private val stack: ItemStack,
    private val bookmarked: Boolean,
    private val select: (JeiLookup) -> Unit,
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
        if (JeiOptions.tooltipsEnabled()) popper = ItemInfoPopper(guiRenderer, absolute, stack).apply { show() }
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
            MouseButtons.LEFT -> select(JeiLookup.RECIPES)
            MouseButtons.RIGHT -> select(JeiLookup.USES)
            MouseButtons.MIDDLE -> if (JeiOptions.bookmarksEnabled()) bookmark()
            else -> Unit
        }
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.PRESS) return false
        if (key == KeyCodes.KEY_A && JeiOptions.bookmarksEnabled()) {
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

private class JeiRecipeCardElement(
    guiRenderer: GUIRenderer,
    private val recipe: RecipeDisplay,
    private val selected: Boolean,
    preferred: RecipeTarget?,
    browse: (RecipeTarget, JeiLookup) -> Unit,
    bookmarked: Boolean,
    private val onSelect: () -> Unit,
    private val onBookmark: () -> Unit,
) : Element(guiRenderer), AbstractLayout<JeiStackElement> {
    private val output = recipe.outputs.firstOrNull()?.item
    private val name = output?.displayLabel ?: (output?.displayIdentifier ?: recipe.resourcesOut.firstOrNull()?.choices?.first()?.resource?.id ?: recipe.identifier).path.replace('_', ' ')
    private val title = TextElement(
        guiRenderer,
        "${if (bookmarked) "★ " else ""}$name    §7${recipe.method}${recipe.resourceSummary()}",
        background = null,
        parent = this,
    )
    private val inputs = recipe.alternatives.size + recipe.resourcesIn.size
    private val stacks = buildList<JeiStackElement?> {
        fun addStack(stack: ItemStack?) {
            add(stack?.let { JeiStackElement(guiRenderer, browse, stack = it) })
        }
        fun addResource(slot: ResourceSlot) {
            val resource = slot.displayed((preferred as? RecipeTarget.Material)?.key)
            add(JeiStackElement(guiRenderer, browse, material = RecipeSymbol(resource, slot)))
        }
        recipe.cells((preferred as? RecipeTarget.Stack)?.item?.identifier).forEach(::addStack)
        recipe.resourcesIn.forEach(::addResource)
        recipe.outputs.forEach(::addStack)
        recipe.resourcesOut.forEach(::addResource)
    }.onEach { it?.parent = this }
    private var positions = emptyList<Vec2f>()

    override var activeElement: JeiStackElement? = null
    override var activeDragElement: JeiStackElement? = null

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

    override fun getAt(position: Vec2f): Pair<JeiStackElement, Vec2f>? {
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
                MouseButtons.RIGHT -> if (JeiOptions.bookmarksEnabled()) onBookmark()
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

private class JeiStackElement(
    guiRenderer: GUIRenderer,
    private val browse: (RecipeTarget, JeiLookup) -> Unit,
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
        if (JeiOptions.tooltipsEnabled()) {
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
            MouseButtons.LEFT -> JeiLookup.RECIPES
            MouseButtons.RIGHT -> JeiLookup.USES
            else -> return false
        }
        browse(target, mode)
        return true
    }
}

private object JeiOptions {
    private val store by lazy {
        FabricAdapterOptionStore(
            "jei",
            mapOf(
                "bookmarks_enabled" to "true",
                "ingredient_tooltips" to "true",
                "bookmarks" to "",
                "ingredient_bookmarks" to "",
            ),
        )
    }

    fun bookmarksEnabled() = store.boolean("bookmarks_enabled")
    fun tooltipsEnabled() = store.boolean("ingredient_tooltips")
    fun setBookmarksEnabled(value: Boolean) = store.set("bookmarks_enabled", value)
    fun setTooltipsEnabled(value: Boolean) = store.set("ingredient_tooltips", value)
    fun bookmarked(identifier: ResourceLocation) = identifier.toString() in bookmarks()
    fun ingredientBookmarked(identifier: ResourceLocation) = identifier.toString() in ingredientBookmarks()
    fun toggleBookmark(identifier: ResourceLocation) {
        val bookmarks = bookmarks().toMutableSet()
        if (!bookmarks.add(identifier.toString())) bookmarks.remove(identifier.toString())
        store.set("bookmarks", bookmarks.sorted().joinToString(","))
    }
    fun toggleIngredientBookmark(identifier: ResourceLocation) {
        val bookmarks = ingredientBookmarks().toMutableSet()
        if (!bookmarks.add(identifier.toString())) bookmarks.remove(identifier.toString())
        store.set("ingredient_bookmarks", bookmarks.sorted().joinToString(","))
    }

    fun persist() = store.persist()
    private fun bookmarks() = store.string("bookmarks").split(',').filter(String::isNotBlank).toSet()
    private fun ingredientBookmarks() = store.string("ingredient_bookmarks").split(',').filter(String::isNotBlank).toSet()
}
