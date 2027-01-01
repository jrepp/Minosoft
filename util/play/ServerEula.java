/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of
 * Minecraft.
 */

import java.io.Console;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Explicit acceptance shared by dedicated-server loader lanes. */
final class ServerEula {
    private ServerEula() {}

    static void accept(Path serverDirectory, Map<String, String> environment) throws IOException {
        Path eula = serverDirectory.resolve("eula.txt");
        boolean accepted = Files.isRegularFile(eula) && Files.readAllLines(eula).stream().anyMatch(line -> line.trim().matches("eula\\s*=\\s*true"));
        if (accepted) return;
        if (!environment.getOrDefault("MINECRAFT_EULA_ACCEPTED", "false").equals("true")) {
            Console console = System.console();
            require(console != null, "Minecraft's EULA has not been accepted. Read https://aka.ms/MinecraftEULA and set MINECRAFT_EULA_ACCEPTED=true for non-interactive start.");
            String reply = console.readLine("Minecraft requires accepting https://aka.ms/MinecraftEULA%nDo you accept the Minecraft EULA? [y/N] ");
            require(reply != null && Set.of("y", "yes").contains(reply.trim().toLowerCase(Locale.ROOT)), "Minecraft's EULA was not accepted.");
        }
        Files.writeString(eula, "eula=true" + System.lineSeparator(), StandardCharsets.UTF_8);
        System.out.println("Minecraft EULA acceptance saved to " + eula + ".");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }
}
