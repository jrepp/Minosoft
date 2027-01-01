/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.reference;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Explicit, operator-only fixture seed using original policy setters on an already loaded source tile. */
final class SecurityPolicyFixtureCommand {
    private SecurityPolicyFixtureCommand() {}
    static void register(RegisterCommandsEvent event) {
        if(!Boolean.getBoolean("minosoft.reference.exportFactoryMenus"))return;
        event.getDispatcher().register(Commands.literal("minosoft_reference_security")
            .requires(source -> source.hasPermission(4))
            .then(Commands.argument("position",BlockPosArgument.blockPos())
                .then(Commands.argument("mode",StringArgumentType.word())
                    .then(Commands.argument("override",BoolArgumentType.bool()).executes(context -> {
                        var pos=BlockPosArgument.getLoadedBlockPos(context,"position");
                        var tile=context.getSource().getLevel().getBlockEntity(pos);
                        if(tile==null)throw new IllegalArgumentException("Missing source fixture tile");
                        String selected=StringArgumentType.getString(context,"mode");
                        if(!selected.equals("PUBLIC") && !selected.equals("PRIVATE") && !selected.equals("TRUSTED"))throw new IllegalArgumentException("Invalid source policy");
                        boolean overridden=BoolArgumentType.getBool(context,"override");
                        try {
                            Object component=tile.getClass().getMethod("getSecurity").invoke(tile);
                            Object frequency=component.getClass().getMethod("getFrequency").invoke(component);
                            if(frequency==null)throw new IllegalArgumentException("Source fixture has no owner frequency");
                            Class<?> type=Class.forName("mekanism.api.security.SecurityMode");Object selectedMode=null;
                            for(Object mode:type.getEnumConstants())if(((Enum<?>)mode).name().equals(selected))selectedMode=mode;
                            frequency.getClass().getMethod("setSecurityMode",type).invoke(frequency,selectedMode);
                            frequency.getClass().getMethod("setOverridden",boolean.class).invoke(frequency,overridden);
                            context.getSource().sendSuccess(() -> Component.literal("Reference policy applied: "+selected+" override="+overridden),false);
                            return 1;
                        } catch(ReflectiveOperationException failure) {throw new IllegalStateException("Original source policy fixture failed",failure);}
                    })))));
    }
}
