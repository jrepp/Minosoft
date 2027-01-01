/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.reference;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** Original recipe declaration capture over the shared optional snapshot transport. */
final class RecipeDeclarationSync {
    private RecipeDeclarationSync() {}
    static void register(IEventBus bus) {new ReferenceSnapshotSync("recipe_declarations",RecipeDeclarationSync::capture).register(bus);}
    private static byte[][] capture() throws IOException {
        Path root=FMLPaths.GAMEDIR.get().resolve("minosoft");Files.createDirectories(root);
        Path temporary=Files.createTempDirectory(root,".recipe-sync-");
        Path catalog=temporary.resolve("catalog.json");Path declarations=temporary.resolve("declarations.bin");
        try {
            RegistryExport.write(catalog);
            RecipeDeclarationExport.write(ServerLifecycleHooks.getCurrentServer(),declarations,catalog);
            byte[] catalogBytes=read(catalog,32*1024*1024);byte[] declarationBytes=read(declarations,10*1024*1024);
            return new byte[][] {catalogBytes,declarationBytes};
        } finally {
            Files.deleteIfExists(declarations);Files.deleteIfExists(catalog);Files.deleteIfExists(temporary);
        }
    }

    private static byte[] read(Path path,int maximum) throws IOException {
        try (var input=Files.newInputStream(path)) {
            byte[] bytes=input.readNBytes(maximum+1);
            if (bytes.length>maximum) throw new IOException("Recipe declaration transfer exceeds its budget");
            return bytes;
        }
    }

}
