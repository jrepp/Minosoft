/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe.gui;

import java.util.HashMap;
import java.util.Map;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

/** Maps GUI descriptors inside the owning mod loader. Never transform the Minecraft installation. */
public enum JeiGuiMappings {
    FABRIC_1204, NEOFORGE_1204, FORGE_1122, MEKANISM_CHEMICAL_105;

    private static final String ROOT = "de/bixilon/minosoft/modding/api/recipe/gui/";
    private static final Map<String,String> METHODS = Map.ofEntries(
            Map.entry("method_1551", "getInstance"),
            Map.entry("method_1727", "width"),
            Map.entry("method_7947", "getCount"),
            Map.entry("method_7960", "isEmpty"),
            Map.entry("method_7964", "getHoverName"),
            Map.entry("method_7972", "copy"),
            Map.entry("method_8035", "isAdvanced"),
            Map.entry("method_10852", "append"),
            Map.entry("method_12832", "getPath"),
            Map.entry("method_12836", "getNamespace"),
            Map.entry("method_22903", "pushPose"),
            Map.entry("method_22904", "translate"),
            Map.entry("method_22905", "scale"),
            Map.entry("method_22909", "popPose"),
            Map.entry("method_25290", "blit"),
            Map.entry("method_25291", "blit"),
            Map.entry("method_25293", "blit"),
            Map.entry("method_25294", "fill"),
            Map.entry("method_25298", "blit"),
            Map.entry("method_25302", "blit"),
            Map.entry("method_27692", "withStyle"),
            Map.entry("method_27693", "append"),
            Map.entry("method_27695", "withStyle"),
            Map.entry("method_43469", "translatable"),
            Map.entry("method_43470", "literal"),
            Map.entry("method_43471", "translatable"),
            Map.entry("method_43473", "empty"),
            Map.entry("method_44379", "enableScissor"),
            Map.entry("method_44380", "disableScissor"),
            Map.entry("method_46416", "translate"),
            Map.entry("method_51422", "setColor"),
            Map.entry("method_51427", "renderItem"),
            Map.entry("method_51433", "drawString"),
            Map.entry("method_51439", "drawString"),
            Map.entry("method_51448", "pose"),
            Map.entry("method_51737", "fill"));
    private Map<String,String> names() {
        var names = new HashMap<String,String>();
        if (this == FORGE_1122) {
            names.put("mezz/jei/api/IModPlugin", ROOT + "LegacyApi$Plugin");
            names.put("mezz/jei/api/IModRegistry", ROOT + "LegacyApi$Registry");
            names.put("mezz/jei/api/recipe/IRecipeCategoryRegistration", ROOT + "LegacyApi$Categories");
            names.put("mezz/jei/api/recipe/IRecipeCategory", ROOT + "LegacyApi$Category");
            names.put("mezz/jei/api/recipe/IRecipeWrapper", ROOT + "LegacyApi$Wrapper");
            names.put("mezz/jei/api/recipe/IRecipeWrapperFactory", ROOT + "LegacyApi$Factory");
            names.put("mezz/jei/api/ingredients/IIngredients", ROOT + "LegacyApi$Ingredients");
            names.put("mezz/jei/api/ingredients/VanillaTypes", ROOT + "LegacyApi$Vanilla");
            names.put("mezz/jei/api/gui/IRecipeLayout", ROOT + "LegacyApi$Layout");
            names.put("mezz/jei/api/gui/IGuiItemStackGroup", ROOT + "LegacyApi$Items");
            names.put("mezz/jei/api/gui/IGuiFluidStackGroup", ROOT + "LegacyApi$Fluids");
            names.put("mezz/jei/api/gui/IGuiIngredientGroup", ROOT + "LegacyApi$Group");
            names.put("mezz/jei/api/gui/ITooltipCallback", ROOT + "LegacyApi$Tooltip");
            names.put("mezz/jei/api/gui/IDrawable", ROOT + "LegacyApi$Drawable");
            names.put("mezz/jei/api/recipe/IIngredientType", "mezz/jei/api/ingredients/IIngredientType");
            names.put("net/minecraft/item/ItemStack", ROOT + "JeiMinecraft$Stack");
            names.put("net/minecraftforge/fluids/FluidStack", ROOT + "JeiMinecraft$FluidStack");
            names.put("net/minecraft/util/ResourceLocation", ROOT + "JeiMinecraft$Id");
            return names;
        }
        boolean fabric = this == FABRIC_1204;
        names.put(fabric ? "net/minecraft/class_332" : "net/minecraft/client/gui/GuiGraphics", ROOT + "JeiGraphics");
        names.put(fabric ? "net/minecraft/class_2561" : "net/minecraft/network/chat/Component", ROOT + "JeiMinecraft$Component");
        names.put(fabric ? "net/minecraft/class_5250" : "net/minecraft/network/chat/MutableComponent", ROOT + "JeiMinecraft$Mutable");
        names.put(fabric ? "net/minecraft/class_1836" : "net/minecraft/world/item/TooltipFlag", ROOT + "JeiMinecraft$Flag");
        names.put(fabric ? "net/minecraft/class_124" : "net/minecraft/ChatFormatting", ROOT + "JeiMinecraft$Formatting");
        names.put(fabric ? "net/minecraft/class_2960" : "net/minecraft/resources/ResourceLocation", ROOT + "JeiMinecraft$Id");
        names.put(fabric ? "net/minecraft/class_1799" : "net/minecraft/world/item/ItemStack", ROOT + "JeiMinecraft$Stack");
        names.put(fabric ? "net/minecraft/class_3611" : "net/minecraft/world/level/material/Fluid", ROOT + "JeiMinecraft$Fluid");
        names.put(fabric ? "net/minecraft/class_4587" : "com/mojang/blaze3d/vertex/PoseStack", ROOT + "JeiGraphics$Pose");
        names.put(fabric ? "net/minecraft/class_327" : "net/minecraft/client/gui/Font", ROOT + "JeiMinecraft$Font");
        names.put(fabric ? "net/minecraft/class_310" : "net/minecraft/client/Minecraft", ROOT + "JeiMinecraft$Client");
        names.put(fabric ? "net/minecraft/class_1058" : "net/minecraft/client/renderer/texture/TextureAtlasSprite", ROOT + "JeiMinecraft$Sprite");
        if (!fabric) names.put("net/neoforged/neoforge/fluids/FluidStack", ROOT + "JeiMinecraft$FluidStack");
        if (this == MEKANISM_CHEMICAL_105) {
            names.put("com/google/common/base/Preconditions", ROOT + "MekanismGui");
            names.put("mekanism/api/chemical/ChemicalStack", ROOT + "MekanismGui$Quantity");
            names.put("mekanism/api/chemical/Chemical", ROOT + "MekanismGui$Chemical");
            names.put("mekanism/client/gui/GuiUtils$TilingDirection", ROOT + "MekanismGui$Direction");
            names.put("mekanism/api/text/EnumColor", ROOT + "MekanismGui$Color");
            names.put("mekanism/common/MekanismLang", ROOT + "MekanismGui$Language");
            names.put("mekanism/api/math/MathUtils", ROOT + "MekanismGui");
            names.put("mekanism/client/render/MekanismRenderer", ROOT + "MekanismGui");
            names.put("mekanism/client/gui/GuiUtils", ROOT + "MekanismGui");
            names.put("mekanism/api/text/TextComponentUtil", ROOT + "MekanismGui");
            names.put("mekanism/common/util/text/TextUtils", ROOT + "MekanismGui");
            names.put("mekanism/common/util/ChemicalUtil", ROOT + "MekanismGui");
        }
        return names;
    }

    public byte[] adapt(byte[] input) {
        if (input.length > 4194304) throw new IllegalArgumentException("Oversized JEI class");
        var types = names();
        var reader = new ClassReader(input);
        if (this == FORGE_1122 && reader.getClassName().equals("vazkii/arl/client/jei/JeiPlugin")) {
            types.put("net/minecraft/item/crafting/CraftingManager", ROOT + "LegacyApi$CraftingManager");
            types.put("net/minecraft/util/registry/RegistryNamespaced", ROOT + "LegacyApi$CraftingManager");
            types.put("net/minecraft/item/crafting/IRecipe", ROOT + "LegacyApi$Recipe");
            types.put("vazkii/arl/recipe/MultiRecipe", ROOT + "LegacyApi$MultiRecipe");
            types.put("com/google/common/collect/ImmutableList", "java/util/List");
        }
        if (this == MEKANISM_CHEMICAL_105 && !reader.getClassName().matches(
                "mekanism/client/recipe_viewer/jei/ChemicalStackRenderer(\\$TooltipMode)?"))
            throw new IllegalArgumentException("Expected Mekanism chemical renderer");
        var writer = new ClassWriter(0);
        reader.accept(new ClassRemapper(writer, new Remapper(Opcodes.ASM9) {
            @Override public String map(String name) { return types.getOrDefault(name, name); }
            @Override public String mapMethodName(String owner, String name, String descriptor) {
                return types.containsKey(owner) ? METHODS.getOrDefault(name, name) : name;
            }
            @Override public String mapFieldName(String owner, String name, String descriptor) {
                if (!types.containsKey(owner)) return name;
                return switch (name) {
                    case "field_1772" -> "font";
                    case "field_1074" -> JeiMinecraft.Formatting.values()[0].name();
                    case "field_1058" -> JeiMinecraft.Formatting.values()[1].name();
                    case "field_1077" -> JeiMinecraft.Formatting.values()[2].name();
                    case "field_1062" -> JeiMinecraft.Formatting.values()[3].name();
                    case "field_1079" -> JeiMinecraft.Formatting.values()[4].name();
                    case "field_1064" -> JeiMinecraft.Formatting.values()[5].name();
                    case "field_1065" -> JeiMinecraft.Formatting.values()[6].name();
                    case "field_1080" -> JeiMinecraft.Formatting.values()[7].name();
                    case "field_1063" -> JeiMinecraft.Formatting.values()[8].name();
                    case "field_1078" -> JeiMinecraft.Formatting.values()[9].name();
                    case "field_1060" -> JeiMinecraft.Formatting.values()[10].name();
                    case "field_1075" -> JeiMinecraft.Formatting.values()[11].name();
                    case "field_1061" -> JeiMinecraft.Formatting.values()[12].name();
                    case "field_1076" -> JeiMinecraft.Formatting.values()[13].name();
                    case "field_1054" -> JeiMinecraft.Formatting.values()[14].name();
                    case "field_1068" -> JeiMinecraft.Formatting.values()[15].name();
                    case "field_1051" -> JeiMinecraft.Formatting.values()[16].name();
                    case "field_1067" -> JeiMinecraft.Formatting.values()[17].name();
                    case "field_1055" -> JeiMinecraft.Formatting.values()[18].name();
                    case "field_1073" -> JeiMinecraft.Formatting.values()[19].name();
                    case "field_1056" -> JeiMinecraft.Formatting.values()[20].name();
                    case "field_1070" -> JeiMinecraft.Formatting.values()[21].name();
                    default -> name;
                };
            }
        }), 0);
        return writer.toByteArray();
    }
}
