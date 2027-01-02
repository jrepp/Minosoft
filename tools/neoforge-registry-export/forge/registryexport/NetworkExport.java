// Copyright (C) 2027 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later
package forge.registryexport;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Exports the channels that the loader and its mods registered, so that no client has to copy them by hand.
 *  The loader keeps them private and moved them between versions, which is why this reads them by name. */
final class NetworkExport {
    private NetworkExport() {}

    static void write(Path out, Gson gson, Map<String, String> mods) throws IOException {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("schema", 1);
        root.put("minecraft", mods.get("minecraft"));
        root.put("loaderVersion", mods.get("neoforge"));
        try {
            var field = Class.forName("net.neoforged.neoforge.network.registration.NetworkRegistry").getDeclaredField("PAYLOAD_REGISTRATIONS");
            field.setAccessible(true);
            for (var phase : ((Map<?, ?>) field.get(null)).entrySet()) {
                root.put(((Enum<?>) phase.getKey()).name().toLowerCase(java.util.Locale.ROOT), channels((Map<?, ?>) phase.getValue()));
            }
        } catch (ClassNotFoundException | NoSuchFieldException unsupported) {
            System.out.println("[registry_export] this loader version does not expose its channels: " + unsupported);
            return;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot read the registered channels", failure);
        }
        Files.writeString(out, gson.toJson(root));
        System.out.println("[registry_export] wrote " + out.toAbsolutePath());
    }

    private static List<Map<String, Object>> channels(Map<?, ?> registrations) throws ReflectiveOperationException {
        List<Map<String, Object>> result = new ArrayList<>();
        for (var entry : registrations.entrySet()) {
            Object registration = entry.getValue();
            Map<String, Object> channel = new LinkedHashMap<>();
            channel.put("id", entry.getKey().toString());
            channel.put("version", call(registration, "version"));
            if (((Optional<?>) call(registration, "flow")).orElse(null) instanceof Enum<?> flow) {
                channel.put("flow", flow.name().toLowerCase(java.util.Locale.ROOT));
            }
            channel.put("optional", call(registration, "optional"));
            result.add(channel);
        }
        result.sort(Comparator.comparing(channel -> channel.get("id").toString()));
        return result;
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        return target.getClass().getMethod(name).invoke(target);
    }
}
