/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.characters;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.AffineTransformation;
import org.joml.Matrix4f;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** Opt-in character test server mod. Vanilla display packets also work with registry-free clients. */
public final class CharacterTestMod implements ModInitializer {
    private final Map<String, CharacterCatalog.Definition> catalog = new LinkedHashMap<>();
    private final Map<String, Map<String, AffineTransformation[][]>> animationFrames = new LinkedHashMap<>();
    private final Map<String, Rig> rigs = new LinkedHashMap<>();
    private final Map<java.util.UUID, Integer> previews = new LinkedHashMap<>();

    @Override
    public void onInitialize() {
        String directory = System.getenv("MINOSOFT_CHARACTER_CATALOG");
        if (directory == null || directory.isBlank()) return;
        try (var paths = Files.list(Path.of(directory))) {
            var modelIds = new java.util.HashSet<Integer>();
            List<Path> files = paths.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().limit(17).toList();
            if (files.isEmpty() || files.size() > 16) throw new IllegalArgumentException("Expected 1..16 character catalogs");
            for (Path path : files) {
                var character = CharacterCatalog.read(path);
                if (catalog.putIfAbsent(character.id(), character) != null) throw new IllegalArgumentException("Duplicate character id");
                for (var part : character.parts()) if (!modelIds.add(part.customModelData())) throw new IllegalArgumentException("Overlapping character model data ranges");
                animationFrames.put(character.id(), prepareFrames(character));
            }
        } catch (IOException error) {
            throw new IllegalStateException("Could not load character catalog", error);
        }
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(
            literal("character").requires(source -> source.hasPermissionLevel(2))
                .then(literal("list").executes(context -> list(context.getSource())))
                .then(literal("spawn").then(argument("character", StringArgumentType.word())
                    .suggests((context,builder) -> { catalog.keySet().forEach(builder::suggest); return builder.buildFuture(); })
                    .executes(this::spawn)))
                .then(literal("play").then(argument("character", StringArgumentType.word())
                    .then(argument("clip", StringArgumentType.word()).executes(this::play))))
                .then(literal("remove").then(argument("character", StringArgumentType.word()).executes(context -> remove(context.getSource(), StringArgumentType.getString(context,"character")))))
        ));
        String preview = System.getenv("MINOSOFT_CHARACTER_PREVIEW");
        if (preview != null && !catalog.containsKey(preview)) throw new IllegalArgumentException("Unknown preview character");
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (preview != null && previews.size() < 4) previews.put(handler.player.getUuid(), 20);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> previews.remove(handler.player.getUuid()));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            var pending = previews.entrySet().iterator();
            while (pending.hasNext()) {
                var entry = pending.next();
                if (entry.getValue() > 0) { entry.setValue(entry.getValue() - 1); continue; }
                pending.remove();
                var player = server.getPlayerManager().getPlayer(entry.getKey());
                if (player == null || rigs.containsKey(preview)) continue;
                double yaw = Math.toRadians(player.getYaw());
                var position = player.getPos().add(-Math.sin(yaw) * 4, 0, Math.cos(yaw) * 4);
                server.getCommandManager().executeWithPrefix(player.getCommandSource().withPosition(position), "character spawn " + preview);
            }
            var iterator = rigs.values().iterator();
            while (iterator.hasNext()) {
                Rig rig = iterator.next();
                if (!rig.tick()) { rig.close(); iterator.remove(); }
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> { rigs.values().forEach(Rig::close); rigs.clear(); previews.clear(); });
        System.out.println("CHARACTER_CATALOG_READY characters=" + catalog.keySet());
    }

    private int list(ServerCommandSource source) {
        catalog.forEach((id, character) -> source.sendFeedback(() -> Text.literal(id + ": " + character.clips().keySet() + " parts=" + character.parts().size() + " active=" + rigs.containsKey(id)), false));
        return catalog.size();
    }

    private int spawn(CommandContext<ServerCommandSource> context) {
        String id = StringArgumentType.getString(context,"character");
        var character = catalog.get(id);
        ServerCommandSource source = context.getSource();
        if (character == null || rigs.containsKey(id) || rigs.size() >= 4) return error(source,"Unknown character, already spawned, or four-rig limit reached");
        var position = source.getPosition();
        ServerWorld world = source.getWorld();
        var block = net.minecraft.util.math.BlockPos.ofFloored(position);
        if (!world.getChunkManager().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)) return error(source,"Character location must be loaded");
        String initial = character.clips().containsKey("idle") ? "idle" : character.clips().keySet().iterator().next();
        var rig = new Rig(animationFrames.get(id).get(initial));
        try {
            for (int index = 0; index < character.parts().size(); index++) {
                var display = new PartDisplay(world, character.parts().get(index));
                rig.parts.add(display);
                display.setPosition(position);
                display.setYaw(source.getRotation().y);
                display.addCommandTag("minosoft_character_test");
                display.frame(rig.frames[0][index]);
                if (!world.spawnEntity(display)) throw new IllegalStateException("Server rejected character part");
            }
            rigs.put(id, rig);
        } catch (RuntimeException error) {
            rig.close();
            return error(source,"Character spawn failed: " + error.getMessage());
        }
        source.sendFeedback(() -> Text.literal("Spawned " + id + " (" + character.parts().size() + " parts, " + initial + ")"), false);
        System.out.println("CHARACTER_SPAWN id=" + id + " parts=" + rig.parts.size() + " sourceSha256=" + character.sourceSha256());
        return rig.parts.size();
    }

    private int play(CommandContext<ServerCommandSource> context) {
        String id = StringArgumentType.getString(context,"character"), clip = StringArgumentType.getString(context,"clip");
        Rig rig = rigs.get(id);
        if (rig == null || !catalog.get(id).clips().containsKey(clip)) return error(context.getSource(),"Unknown active character or clip");
        rig.frames = animationFrames.get(id).get(clip); rig.tick = 0;
        context.getSource().sendFeedback(() -> Text.literal(id + " playing " + clip), false);
        System.out.println("CHARACTER_PLAY id=" + id + " clip=" + clip);
        return 1;
    }

    private int remove(ServerCommandSource source, String id) {
        Rig rig = rigs.remove(id);
        if (rig == null) return error(source,"Character is not active");
        rig.close();
        source.sendFeedback(() -> Text.literal("Removed " + id), false);
        System.out.println("CHARACTER_REMOVE id=" + id);
        return 1;
    }

    private static int error(ServerCommandSource source, String message) { source.sendError(Text.literal(message)); return 0; }

    static Map<String, AffineTransformation[][]> prepareFrames(CharacterCatalog.Definition character) {
        Map<String, AffineTransformation[][]> clips = new LinkedHashMap<>();
        character.clips().forEach((name, source) -> {
            var frames = new AffineTransformation[source.length][character.parts().size()];
            for (int frame = 0; frame < source.length; frame++) {
                for (int part = 0; part < character.parts().size(); part++) {
                    var transform = new AffineTransformation(new Matrix4f().setTransposed(source[frame][part]));
                    // Decompose once at startup, never in the server tick loop.
                    transform.getTranslation(); transform.getLeftRotation(); transform.getScale(); transform.getRightRotation();
                    frames[frame][part] = transform;
                }
            }
            clips.put(name, frames);
        });
        return clips;
    }

    private static final class Rig {
        private final List<PartDisplay> parts = new ArrayList<>();
        private AffineTransformation[][] frames;
        private int tick;
        private Rig(AffineTransformation[][] frames) { this.frames = frames; }
        private boolean tick() {
            for (var part : parts) if (part.isRemoved() || !((ServerWorld) part.getWorld()).getChunkManager().isChunkLoaded(part.getBlockX() >> 4, part.getBlockZ() >> 4)) return false;
            for (int index = 0; index < parts.size(); index++) parts.get(index).frame(frames[tick][index]);
            tick = (tick + 1) % frames.length;
            return true;
        }
        private void close() { parts.forEach(PartDisplay::discard); parts.clear(); }
    }

    private static final class PartDisplay extends DisplayEntity.ItemDisplayEntity {
        private PartDisplay(ServerWorld world, CharacterCatalog.Part part) {
            super(EntityType.ITEM_DISPLAY, world);
            var state = new NbtCompound();
            var item = new NbtCompound(); item.putString("id","minecraft:paper"); item.putByte("Count",(byte)1);
            var tag = new NbtCompound(); tag.putInt("CustomModelData",part.customModelData());
            tag.putString("minosoft:character_material",part.material()); item.put("tag",tag);
            state.put("item",item); state.putString("item_display","fixed");
            state.putInt("interpolation_duration",1); state.putInt("start_interpolation",0);
            state.putFloat("view_range",0.5f); state.putFloat("width",8); state.putFloat("height",8);
            if (!part.material().equals("default")) {
                var brightness = new NbtCompound(); brightness.putInt("block",15); brightness.putInt("sky",15); state.put("brightness",brightness);
            }
            super.readCustomDataFromNbt(state);
        }
        private void frame(AffineTransformation transform) {
            setTransformation(transform);
            setStartInterpolation(0);
        }
        @Override public boolean shouldSave() { return false; }
    }
}
