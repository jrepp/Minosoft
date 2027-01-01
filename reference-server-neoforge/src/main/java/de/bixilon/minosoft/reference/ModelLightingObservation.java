/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.reference;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import java.io.IOException;

/** Runs the pinned original ExtraFaceData codec outside the consumer. */
final class ModelLightingObservation {
    private ModelLightingObservation() {}
    static JsonArray observe() throws IOException {
        JsonArray result = new JsonArray();
        try {
            Class<?> type=Class.forName("net.neoforged.neoforge.client.model.ExtraFaceData");
            Object defaults=type.getField("DEFAULT").get(null);
            for(int block=0;block<=15;block++) for(int sky=0;sky<=15;sky++) for(boolean ao:new boolean[]{false,true}) {
                JsonObject input=new JsonObject();input.addProperty("block_light",block);input.addProperty("sky_light",sky);input.addProperty("ambient_occlusion",ao);
                Object value=type.getMethod("read",JsonElement.class,type).invoke(null,input,defaults);
                JsonObject sample=new JsonObject();sample.add("input",input);sample.addProperty("block",(int)type.getMethod("blockLight").invoke(value));sample.addProperty("sky",(int)type.getMethod("skyLight").invoke(value));sample.addProperty("ambientOcclusion",(boolean)type.getMethod("ambientOcclusion").invoke(value));sample.addProperty("color",(int)type.getMethod("color").invoke(value));result.add(sample);
            }
        } catch(ReflectiveOperationException error) { throw new IOException("Cannot observe original model lighting",error); }
        return result;
    }
}
