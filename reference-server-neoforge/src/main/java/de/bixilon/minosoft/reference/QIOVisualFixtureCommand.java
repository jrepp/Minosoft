/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.reference;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import java.util.UUID;

/** Operator-only fixture uses original computer APIs; the authority still derives emission and active state. */
final class QIOVisualFixtureCommand {
    private static final String NAME="CF_QIO_VISUAL";
    private QIOVisualFixtureCommand() {}
    static void register(RegisterCommandsEvent event) {
        if(!Boolean.getBoolean("minosoft.reference.exportFactoryMenus"))return;
        event.getDispatcher().register(Commands.literal("minosoft_reference_qio").requires(source ->source.hasPermission(4))
            .then(Commands.argument("position",BlockPosArgument.blockPos()).then(Commands.argument("action",StringArgumentType.word())
                .then(Commands.argument("color",IntegerArgumentType.integer(0,17)).executes(context -> {
                    var tile=context.getSource().getLevel().getBlockEntity(BlockPosArgument.getLoadedBlockPos(context,"position"));
                    String action=StringArgumentType.getString(context,"action");int color=IntegerArgumentType.getInteger(context,"color");
                    try {
                        Class<?> base=Class.forName("mekanism.common.tile.qio.TileEntityQIOComponent");
                        Class<?> adapter=Class.forName("mekanism.common.tile.qio.TileEntityQIORedstoneAdapter");
                        if(!adapter.isInstance(tile))throw new IllegalArgumentException("Fixture requires an original QIO Redstone Adapter");
                        Object owner=tile.getClass().getMethod("getOwnerUUID").invoke(tile);if(!(owner instanceof UUID))throw new IllegalArgumentException("Source fixture has no owner");
                        Object freq=tile.getClass().getMethod("getQIOFrequency").invoke(tile);
                        if(action.equals("create")) {
                            if(freq!=null)throw new IllegalArgumentException("Fixture already has a frequency");
                            var method=base.getDeclaredMethod("createFrequency",String.class);method.setAccessible(true);method.invoke(tile,NAME);
                        } else {
                            if(freq==null || !NAME.equals(freq.getClass().getMethod("getName").invoke(freq)) || !owner.equals(freq.getClass().getMethod("getOwner").invoke(freq)))throw new IllegalArgumentException("Fixture frequency is not owned by this scenario");
                            switch(action) {
                                case "color" -> {Class<?> type=Class.forName("mekanism.api.text.EnumColor");var method=base.getDeclaredMethod("setFrequencyColor",type);method.setAccessible(true);method.invoke(tile,type.getEnumConstants()[color]);}
                                case "invert" -> adapter.getMethod("invertSignal").invoke(tile);
                                case "remove" -> {
                                    Object component=tile.getClass().getMethod("getFrequencyComponent").invoke(tile);
                                    Class<?> type=Class.forName("mekanism.common.lib.frequency.FrequencyType");Object qio=type.getField("QIO").get(null);
                                    Object identity=freq.getClass().getMethod("getIdentity").invoke(freq);
                                    component.getClass().getMethod("removeFrequencyFromData",type,Class.forName("mekanism.common.lib.frequency.Frequency$FrequencyIdentity"),UUID.class).invoke(component,qio,identity,owner);
                                    if(!Boolean.TRUE.equals(freq.getClass().getMethod("isRemoved").invoke(freq)))throw new IllegalStateException("Owned QIO frequency was not removed");
                                }
                                default -> throw new IllegalArgumentException("Unknown source QIO fixture action");
                            }
                        }
                        context.getSource().sendSuccess(() ->Component.literal("QIO fixture action: "+action+" color="+color),false);return 1;
                    } catch(ReflectiveOperationException failure){throw new IllegalStateException("Original QIO fixture API failed",failure);}
                })))));
    }
}
