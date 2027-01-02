/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe.gui;

import de.bixilon.minosoft.modding.api.recipe.gui.LegacyApi.*;
import java.util.*;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.recipe.RecipeIngredientRole;

final class LegacyLayout implements Layout {
    private final IRecipeLayoutBuilder builder;
    private final LegacyJei.Values ingredients;
    private final Map<Object, Slots> groups = new LinkedHashMap<>();
    private int remaining = 48;
    LegacyLayout(IRecipeLayoutBuilder builder, LegacyJei.Values ingredients) {
        this.builder = builder;
        this.ingredients = ingredients;
    }
    public Items getItemStacks() { return group(Vanilla.ITEM); }
    public Fluids getFluidStacks() { return group(Vanilla.FLUID); }
    public Group getIngredientsGroup(IIngredientType<?> type) { return group(type); }
    public Group getIngredientsGroup(Class<?> type) { return group(type); }
    public void setShapeless() { builder.setShapeless(); }
    private Slots group(Object type) {
        if (groups.size() >= 48 && !groups.containsKey(type)) throw new IllegalArgumentException();
        return groups.computeIfAbsent(type, Slots::new);
    }
    void automatic() {
        int input = 0, output = 0;
        for (var entry : ingredients.groups.entrySet()) {
            var slots = group(entry.getKey().type());
            boolean in = entry.getKey().input();
            for (var list : entry.getValue()) {
                int n = in ? input++ : output++;
                int id = slots.entries.size();
                slots.init(id, in, (in ? 0 : 90) + n % 3 * 18, n / 3 * 18);
                slots.set(id, list);
            }
        }
    }
    void publish() { groups.values().forEach(Slots::publish); }

    private record Cell(boolean input, int x, int y, List<?> values) {}
    private final class Slots implements Items, Fluids {
        private final Object type;
        private final Map<Integer,Cell> entries = new TreeMap<>();
        private final List<Tooltip> callbacks = new ArrayList<>();
        Slots(Object type) { this.type = type; }
        public void init(int index, boolean input, int x, int y) {
            if (--remaining < 0 || index < 0 || entries.putIfAbsent(index,new Cell(input,x,y,List.of())) != null)
                throw new IllegalArgumentException("Invalid legacy recipe slot");
        }
        public void init(int index, boolean input, int x, int y, int width, int height, int capacity, boolean show, Drawable image) {
            if (width <= 0 || height <= 0 || capacity <= 0) throw new IllegalArgumentException();
            init(index,input,x,y);
        }
        public void set(int index, Object value) { set(index, value == null ? List.of() : List.of(value)); }
        public void set(int index, List<?> values) {
            var old = Objects.requireNonNull(entries.get(index));
            if (values.size() > 4096) throw new IllegalArgumentException();
            entries.put(index,new Cell(old.input,old.x,old.y,List.copyOf(values)));
        }
        public void set(Ingredients source) {
            int inputs = 0, outputs = 0;
            for (var entry : entries.entrySet()) {
                boolean input = entry.getValue().input;
                var lists = source.get(type,input);
                if (lists.isEmpty() && type instanceof IIngredientType<?> kind) lists = source.get(kind.getIngredientClass(), input);
                int i = input ? inputs++ : outputs++;
                if (i < lists.size()) set(entry.getKey(), lists.get(i));
            }
        }
        public void addTooltipCallback(Tooltip callback) {
            if (callbacks.size() >= 16) throw new IllegalArgumentException();
            callbacks.add(callback);
        }
        void publish() {
            for (var entry : entries.entrySet()) {
                var cell = entry.getValue();
                int index = entry.getKey();
                if (!cell.input && cell.values.isEmpty()) continue;
                var slot = builder.addSlot(cell.input ? RecipeIngredientRole.INPUT : RecipeIngredientRole.OUTPUT, cell.x, cell.y);
                slot.addIngredientsUnsafe(cell.values);
                for (var callback : callbacks) slot.addTooltipCallback((view, lines) -> {
                    var text = new ArrayList<>(lines.stream().map(JeiMinecraft.Component::getString).toList());
                    callback.onTooltip(index,cell.input,view.getDisplayedIngredient().orElseThrow().getIngredient(),text);
                    if (text.size() > 64) throw new IllegalArgumentException();
                    lines.clear();
                    for (var line : text) lines.add(JeiMinecraft.Component.literal(line));
                });
            }
        }
    }
}
