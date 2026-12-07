/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package de.bixilon.geckoreference;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.render.GameRenderer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/** Runs the game's already-compiled vertex shader under transform feedback. */
final class GameClipProbe {
    private GameClipProbe() { }

    static void capture(List<float[]> vertices) {
        if (vertices.size() != 8) throw new IllegalArgumentException("Expected eight vertices");
        int sourceProgram = GameRenderer.getRenderTypeEyesProgram().getGlRef();
        IntBuffer count = BufferUtils.createIntBuffer(1);
        IntBuffer attached = BufferUtils.createIntBuffer(16);
        GL20.glGetAttachedShaders(sourceProgram, count, attached);
        int vertexShader = 0;
        for (int i = 0; i < count.get(0); i++) {
            int shader = attached.get(i);
            if (GL20.glGetShaderi(shader, GL20.GL_SHADER_TYPE) == GL20.GL_VERTEX_SHADER) {
                if (vertexShader != 0) throw new IllegalStateException("Multiple game vertex shaders");
                vertexShader = shader;
            }
        }
        if (vertexShader == 0) throw new IllegalStateException("Game vertex shader not attached");
        try {
            String source = GL20.glGetShaderSource(vertexShader);
            if (source.isEmpty() || source.length() > 1_000_000) throw new IllegalStateException("Invalid game shader source");
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8)));
            System.out.println("GECKO_GPU_SHADER_SHA256 value=" + hash);
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousArray = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int previousFeedback = GL11.glGetInteger(GL30.GL_TRANSFORM_FEEDBACK_BUFFER_BINDING);
        int previousFeedbackBase = GL30.glGetIntegeri(GL30.GL_TRANSFORM_FEEDBACK_BUFFER_BINDING, 0);
        boolean previousDiscard = GL11.glIsEnabled(GL30.GL_RASTERIZER_DISCARD);
        int program = GL20.glCreateProgram();
        int vao = GL30.glGenVertexArrays();
        int input = GL15.glGenBuffers();
        int output = GL15.glGenBuffers();
        try {
            GL20.glAttachShader(program, vertexShader);
            GL20.glBindAttribLocation(program, 0, "Position");
            GL30.glTransformFeedbackVaryings(program, new CharSequence[] {"gl_Position"}, GL30.GL_INTERLEAVED_ATTRIBS);
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) != GL11.GL_TRUE)
                throw new IllegalStateException("Game clip probe link failed: " + GL20.glGetProgramInfoLog(program));
            GL20.glUseProgram(program);
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, input);
            FloatBuffer points = BufferUtils.createFloatBuffer(24);
            for (float[] vertex : vertices) {
                if (vertex.length != 3) throw new IllegalArgumentException("Invalid game vertex");
                points.put(vertex);
            }
            points.flip();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, points, GL15.GL_STATIC_DRAW);
            GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, 0, 0L);
            GL20.glEnableVertexAttribArray(0);
            FloatBuffer matrix = BufferUtils.createFloatBuffer(16);
            RenderSystem.getProjectionMatrix().get(matrix);
            GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(program, "ProjMat"), false, matrix);
            matrix.clear();
            RenderSystem.getModelViewMatrix().get(matrix);
            GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(program, "ModelViewMat"), false, matrix);
            GL15.glBindBuffer(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, output);
            GL15.glBufferData(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 8L * 4 * Float.BYTES, GL15.GL_STREAM_READ);
            GL30.glBindBufferBase(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, output);
            GL11.glEnable(GL30.GL_RASTERIZER_DISCARD);
            GL30.glBeginTransformFeedback(GL11.GL_POINTS);
            GL11.glDrawArrays(GL11.GL_POINTS, 0, 8);
            GL30.glEndTransformFeedback();
            FloatBuffer result = BufferUtils.createFloatBuffer(32);
            GL15.glGetBufferSubData(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 0L, result);
            for (int i = 0; i < 8; i++) {
                float x = result.get(i * 4), y = result.get(i * 4 + 1);
                float z = result.get(i * 4 + 2), w = result.get(i * 4 + 3);
                if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z) || !Float.isFinite(w))
                    throw new IllegalStateException("Non-finite game clip vertex");
                System.out.println("GECKO_GPU_CLIP quad=" + (i < 4 ? 7 : 9) + " vertex=" + (i % 4) +
                        " x=" + x + " y=" + y + " z=" + z + " w=" + w);
            }
        } finally {
            if (!previousDiscard) GL11.glDisable(GL30.GL_RASTERIZER_DISCARD);
            GL30.glBindBufferBase(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, previousFeedbackBase);
            GL15.glBindBuffer(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, previousFeedback);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, previousArray);
            GL30.glBindVertexArray(previousVao);
            GL20.glUseProgram(previousProgram);
            GL15.glDeleteBuffers(output); GL15.glDeleteBuffers(input);
            GL30.glDeleteVertexArrays(vao); GL20.glDeleteProgram(program);
        }
    }
}
