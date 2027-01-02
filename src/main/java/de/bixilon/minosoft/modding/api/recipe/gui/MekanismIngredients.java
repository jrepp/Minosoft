/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe.gui;

import de.bixilon.minosoft.modding.api.recipe.gui.MekanismGui.Chemical;
import de.bixilon.minosoft.modding.api.recipe.gui.MekanismGui.Quantity;
import java.util.*;
import java.util.stream.Stream;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.helpers.IColorHelper;
import mezz.jei.api.ingredients.*;
import mezz.jei.api.ingredients.subtypes.UidContext;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

/** Only the 10.5.20.41 ingredient phase. All game registry reads use the current pack snapshot. */
public final class MekanismIngredients {
    private MekanismIngredients() {}
    private static final String PREFIX = "mekanism/client/recipe_viewer/jei/";
    private static final String PLUGIN = PREFIX + "MekanismJEI";
    private static final String RENDERER = PREFIX + "ChemicalStackRenderer";
    private static final String HELPER = PREFIX + "ChemicalStackHelper";
    private static final Map<String, String> REGISTRIES = Map.of(
            "GAS", "gas", "INFUSION", "infuse_type", "PIGMENT", "pigment", "SLURRY", "slurry");

    public interface Registry {
        Stream<Chemical> stream();
    }

    public record Helper(String registry, IIngredientType<Quantity> type) implements IIngredientHelper<Quantity> {
        public void setColorHelper(IColorHelper helper) { Objects.requireNonNull(helper); }
        public IIngredientType<Quantity> getIngredientType() { return type; }
        public String getDisplayName(Quantity value) { return value.type().name(); }
        public String getUniqueId(Quantity value, UidContext context) { return registry + "/" + value.type().id(); }
        public JeiMinecraft.Id getResourceLocation(Quantity value) { return value.type().id(); }
        public Quantity copyIngredient(Quantity value) { return value; }
        public String getErrorInfo(Quantity value) { return value.toString(); }
    }

    private static final class PhaseLoader extends ClassLoader {
        PhaseLoader() { super(IModPlugin.class.getClassLoader()); }
        Class<?> install(String name, byte[] bytes) {
            return defineClass(name.replace('/', '.'), bytes, 0, bytes.length);
        }
    }

    public static IModPlugin load(Map<String, byte[]> classes, Map<String, List<Chemical>> materials) throws ReflectiveOperationException {
        var loader = new PhaseLoader();
        for (String path : List.of(RENDERER, RENDERER + "$TooltipMode")) {
            loader.install(path, JeiGuiMappings.MEKANISM_CHEMICAL_105.adapt(classes.get(path)));
        }
        var plugin = loader.install(PLUGIN, phase(classes.get(PLUGIN)));
        for (var entry : REGISTRIES.entrySet()) {
            String key = entry.getKey();
            var chemicals = List.copyOf(materials.get(entry.getValue()));
            Registry registry = chemicals::stream;
            IIngredientType<Quantity> type = new IIngredientType<>() {
                public Class<Quantity> getIngredientClass() { return Quantity.class; }
            };
            String field = key.equals("INFUSION") ? "INFUSE_TYPE" : key;
            plugin.getField(field + "_REGISTRY").set(null, registry);
            plugin.getField("TYPE_" + key).set(null, type);
            plugin.getField(key + "_STACK_HELPER").set(null, new Helper(entry.getValue(), type));
        }
        return (IModPlugin)plugin.getConstructor().newInstance();
    }

    private static byte[] phase(byte[] input) {
        var reader = new ClassReader(input);
        if (!PLUGIN.equals(reader.getClassName())) throw new IllegalArgumentException();
        var out = new ClassWriter(0);
        var mapper = new Remapper(Opcodes.ASM9) {
            @Override public String map(String name) {
                if (name.startsWith(HELPER)) return Type.getInternalName(Helper.class);
                return switch (name) {
                    case "net/minecraft/core/Registry" -> Type.getInternalName(Registry.class);
                    case "mekanism/api/MekanismAPI" -> PLUGIN;
                    case "mekanism/api/chemical/Chemical", "mekanism/api/providers/IChemicalProvider" -> Type.getInternalName(Chemical.class);
                    case "mekanism/api/chemical/ChemicalStack" -> Type.getInternalName(Quantity.class);
                    case "mekanism/common/util/ChemicalUtil" -> Type.getInternalName(MekanismGui.class);
                    default -> name;
                };
            }
        };
        var remapped = new ClassRemapper(out, mapper);
        remapped.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, PLUGIN, null, "java/lang/Object", new String[]{Type.getInternalName(IModPlugin.class)});
        for (String key : REGISTRIES.keySet()) {
            String field = key.equals("INFUSION") ? "INFUSE_TYPE" : key;
            field(out, field + "_REGISTRY", Registry.class);
            field(out, "TYPE_" + key, IIngredientType.class);
            field(out, key + "_STACK_HELPER", Helper.class);
        }
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public MethodVisitor visitMethod(int access, String method, String desc, String signature, String[] exceptions) {
                return switch (method) {
                    case "<init>", "registerIngredients", "registerIngredientType", "lambda$registerIngredientType$7",
                         "lambda$registerIngredientType$8" -> remapped.visitMethod(access, method, desc, null, exceptions);
                    default -> null;
                };
            }
        }, ClassReader.SKIP_DEBUG);
        remapped.visitEnd();
        return out.toByteArray();
    }

    private static void field(ClassWriter out, String name, Class<?> type) {
        out.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, name, Type.getDescriptor(type), null, null).visitEnd();
    }
}
