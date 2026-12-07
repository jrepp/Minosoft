/* Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later */
package de.bixilon.geckoreference.mixin;

import net.minecraft.client.gl.ShaderProgram;
import de.bixilon.geckoreference.ReferenceDrawObservation;
import org.lwjgl.opengl.GL20;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ShaderProgram.class)
abstract class ReferenceShaderProgramMixin {
    @Inject(method = "bind", at = @At("RETURN"))
    private void geckoFogUniforms(CallbackInfo callback) {
        if (!ReferenceDrawObservation.fixtureLayer || !Boolean.getBoolean("gecko.reference.world")) return;
        var shader = (ShaderProgram) (Object) this;
        int program = shader.getGlRef();
        if (ReferenceDrawObservation.entityLightPending && !ReferenceDrawObservation.entityLightObserved) {
            var directions = new StringBuilder();
            for (var name : new String[]{"Light0_Direction", "Light1_Direction"}) {
                int location = GL20.glGetUniformLocation(program, name);
                if (location < 0) throw new IllegalStateException("Entity shader light uniform unavailable: " + name);
                var value = org.lwjgl.BufferUtils.createFloatBuffer(3);
                GL20.glGetUniformfv(program, location, value);
                if (directions.length() > 0) directions.append(';');
                for (int i = 0; i < 3; i++) {
                    if (!Float.isFinite(value.get(i))) throw new IllegalStateException("Invalid entity shader light direction");
                    if (i > 0) directions.append(',');
                    directions.append(value.get(i));
                }
            }
            try {
                var resources = net.minecraft.client.MinecraftClient.getInstance().getResourceManager();
                var output = java.nio.file.Path.of(System.getProperty("gecko.reference.output"));
                var hashes = new StringBuilder();
                for (var entry : new String[][]{{"shaders/core/" + shader.getName() + ".vsh", "minecraft-entity-light-vertex.glsl"},
                                                {"shaders/include/light.glsl", "minecraft-entity-light-include.glsl"}}) {
                    try (var input = resources.getResourceOrThrow(new net.minecraft.util.Identifier("minecraft", entry[0])).getInputStream()) {
                        var bytes = input.readAllBytes();
                        java.nio.file.Files.write(output.resolveSibling(entry[1]), bytes, java.nio.file.StandardOpenOption.CREATE_NEW);
                        if (hashes.length() > 0) hashes.append(',');
                        hashes.append(java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)));
                    }
                }
                System.out.println("GECKO_ENTITY_LIGHT_UNIFORM shader=" + shader.getName() + " directions=" + directions + " sourceSha256=" + hashes);
                ReferenceDrawObservation.entityLightObserved = true;
            } catch (java.io.IOException | java.security.NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
        }
        if (ReferenceDrawObservation.blockLightPending && !ReferenceDrawObservation.blockLightObserved) {
            var directions = new StringBuilder();
            for (var name : new String[]{"Light0_Direction", "Light1_Direction"}) {
                int location = GL20.glGetUniformLocation(program, name);
                if (location < 0) throw new IllegalStateException("Block shader light uniform unavailable: " + name);
                var value = org.lwjgl.BufferUtils.createFloatBuffer(3);
                GL20.glGetUniformfv(program, location, value);
                if (directions.length() > 0) directions.append(';');
                for (int i = 0; i < 3; i++) {
                    if (!Float.isFinite(value.get(i))) throw new IllegalStateException("Invalid block shader light direction");
                    if (i > 0) directions.append(',');
                    directions.append(value.get(i));
                }
            }
            try {
                var resources = net.minecraft.client.MinecraftClient.getInstance().getResourceManager();
                var output = java.nio.file.Path.of(System.getProperty("gecko.reference.output"));
                var hashes = new StringBuilder();
                for (var entry : new String[][]{{"shaders/core/" + shader.getName() + ".vsh", "minecraft-block-light-vertex.glsl"},
                                                {"shaders/include/light.glsl", "minecraft-block-light-include.glsl"}}) {
                    try (var input = resources.getResourceOrThrow(new net.minecraft.util.Identifier("minecraft", entry[0])).getInputStream()) {
                        var bytes = input.readAllBytes();
                        java.nio.file.Files.write(output.resolveSibling(entry[1]), bytes, java.nio.file.StandardOpenOption.CREATE_NEW);
                        var hash = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
                        if (hashes.length() > 0) hashes.append(',');
                        hashes.append(hash);
                    }
                }
                System.out.println("GECKO_BLOCK_LIGHT_UNIFORM shader=" + shader.getName() + " directions=" + directions + " sourceSha256=" + hashes);
                ReferenceDrawObservation.blockLightObserved = true;
            } catch (java.io.IOException | java.security.NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
        }
        if (ReferenceDrawObservation.observed) return;
        int shape = GL20.glGetUniformLocation(program, "FogShape");
        int start = GL20.glGetUniformLocation(program, "FogStart");
        int end = GL20.glGetUniformLocation(program, "FogEnd");
        if (shape < 0 || start < 0 || end < 0) throw new IllegalStateException("Fixture shader fog uniforms are unavailable: " + shader.getName());
        System.out.println("GECKO_WORLD_FOG_UNIFORM shader=" + shader.getName() + " shape=" + GL20.glGetUniformi(program, shape)
                + " start=" + GL20.glGetUniformf(program, start) + " end=" + GL20.glGetUniformf(program, end));
        int colorLocation = GL20.glGetUniformLocation(program, "FogColor");
        if (colorLocation < 0) throw new IllegalStateException("Fixture shader fog color is unavailable");
        var color = org.lwjgl.BufferUtils.createFloatBuffer(4);
        GL20.glGetUniformfv(program, colorLocation, color);
        for (int i = 0; i < 4; i++) if (!Float.isFinite(color.get(i))) throw new IllegalStateException("Invalid fixture fog color");
        System.out.println("GECKO_WORLD_FOG_COLOR rgba=" + color.get(0) + "," + color.get(1) + "," + color.get(2) + "," + color.get(3));
        for (var name : new String[]{"ModelViewMat", "ProjMat", "IViewRotMat"}) {
            int location = GL20.glGetUniformLocation(program, name);
            if (location < 0) throw new IllegalStateException("Fixture shader matrix unavailable: " + name);
            int size = name.equals("IViewRotMat") ? 9 : 16;
            var values = org.lwjgl.BufferUtils.createFloatBuffer(size);
            GL20.glGetUniformfv(program, location, values);
            var row = new StringBuilder();
            for (int i = 0; i < size; i++) {
                float value = values.get(i);
                if (!Float.isFinite(value)) throw new IllegalStateException("Nonfinite fixture shader matrix: " + name);
                if (i > 0) row.append(',');
                row.append(value);
            }
            System.out.println("GECKO_WORLD_DRAW_MATRIX name=" + name + " columnMajor=" + row);
        }
        ReferenceDrawObservation.observed = true;
    }
}
