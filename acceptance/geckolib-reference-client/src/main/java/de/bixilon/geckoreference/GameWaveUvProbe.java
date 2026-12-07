/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.geckoreference;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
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
import java.util.HexFormat;
import java.util.List;

/** Re-links Minecraft's vertex shader with a diagnostic UV fragment shader. */
final class GameWaveUvProbe {
    private GameWaveUvProbe() { }

    static void capture(List<float[]> vertices) {
        if (vertices.size() != 4) throw new IllegalArgumentException("Expected one quad");
        int sourceProgram = GameRenderer.getRenderTypeEyesProgram().getGlRef();
        IntBuffer count = BufferUtils.createIntBuffer(1), attached = BufferUtils.createIntBuffer(16);
        GL20.glGetAttachedShaders(sourceProgram, count, attached);
        int vertexShader = 0;
        for (int i = 0; i < count.get(0); i++) {
            int shader = attached.get(i);
            if (GL20.glGetShaderi(shader, GL20.GL_SHADER_TYPE) == GL20.GL_VERTEX_SHADER) {
                if (vertexShader != 0) throw new IllegalStateException("Multiple game vertex shaders");
                vertexShader = shader;
            }
        }
        if (vertexShader == 0) throw new IllegalStateException("Game vertex shader not found");
        try {
            String source = GL20.glGetShaderSource(vertexShader);
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8)));
            System.out.println("GECKO_WAVE_UV_SHADER_SHA256 value=" + hash);
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM), previousVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousArray = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING), previousFramebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int previousFeedback = GL11.glGetInteger(GL30.GL_TRANSFORM_FEEDBACK_BUFFER_BINDING), previousFeedbackBase = GL30.glGetIntegeri(GL30.GL_TRANSFORM_FEEDBACK_BUFFER_BINDING, 0);
        int previousRenderbuffer = GL11.glGetInteger(GL30.GL_RENDERBUFFER_BINDING), previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousDepthFunction = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE), scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean discard = GL11.glIsEnabled(GL30.GL_RASTERIZER_DISCARD);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        IntBuffer viewport = BufferUtils.createIntBuffer(4); GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        FloatBuffer clear = BufferUtils.createFloatBuffer(4); GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clear);
        int fragment = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER), program = GL20.glCreateProgram();
        int vao = GL30.glGenVertexArrays(), input = GL15.glGenBuffers(), feedback = GL15.glGenBuffers(), framebuffer = GL30.glGenFramebuffers();
        int color = GL11.glGenTextures(), depthBuffer = GL30.glGenRenderbuffers();
        try {
            GL20.glShaderSource(fragment, "#version 150\nin vec2 texCoord0; out vec4 fragColor; void main(){fragColor=vec4(texCoord0,1.0,1.0);}");
            GL20.glCompileShader(fragment);
            if (GL20.glGetShaderi(fragment, GL20.GL_COMPILE_STATUS) != GL11.GL_TRUE) throw new IllegalStateException(GL20.glGetShaderInfoLog(fragment));
            GL20.glAttachShader(program, vertexShader); GL20.glAttachShader(program, fragment);
            GL20.glBindAttribLocation(program, 0, "Position"); GL20.glBindAttribLocation(program, 1, "UV0");
            GL30.glTransformFeedbackVaryings(program, new CharSequence[] {"gl_Position"}, GL30.GL_INTERLEAVED_ATTRIBS); GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) != GL11.GL_TRUE) throw new IllegalStateException(GL20.glGetProgramInfoLog(program));
            GL20.glUseProgram(program); GL30.glBindVertexArray(vao); GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, input);
            FloatBuffer points = BufferUtils.createFloatBuffer(20);
            for (int i = 0; i < 4; i++) {
                float[] v = vertices.get(i);
                if (v.length != 5) throw new IllegalArgumentException("Invalid wave vertex");
                for (float value : v) if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite wave vertex");
                points.put(v);
                System.out.println("GECKO_WAVE_UV_VERTEX vertex=" + i + " x=" + v[0] + " y=" + v[1] + " z=" + v[2] + " u=" + v[3] + " v=" + v[4]);
            }
            points.flip(); GL15.glBufferData(GL15.GL_ARRAY_BUFFER, points, GL15.GL_STATIC_DRAW);
            GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, 20, 0L); GL20.glEnableVertexAttribArray(0);
            GL20.glVertexAttribPointer(1, 2, GL11.GL_FLOAT, false, 20, 12L); GL20.glEnableVertexAttribArray(1);
            FloatBuffer matrix = BufferUtils.createFloatBuffer(16); RenderSystem.getProjectionMatrix().get(matrix);
            GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(program, "ProjMat"), false, matrix);
            matrix.clear(); RenderSystem.getModelViewMatrix().get(matrix);
            GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(program, "ModelViewMat"), false, matrix);
            GL15.glBindBuffer(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, feedback);
            GL15.glBufferData(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 4L * 4 * Float.BYTES, GL15.GL_STREAM_READ);
            GL30.glBindBufferBase(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, feedback);
            GL11.glEnable(GL30.GL_RASTERIZER_DISCARD); GL30.glBeginTransformFeedback(GL11.GL_POINTS);
            GL11.glDrawArrays(GL11.GL_POINTS, 0, 4); GL30.glEndTransformFeedback();
            FloatBuffer clip = BufferUtils.createFloatBuffer(16); GL15.glGetBufferSubData(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 0L, clip);
            for (int i = 0; i < 4; i++) {
                System.out.println("GECKO_WAVE_UV_CLIP vertex=" + i + " x=" + clip.get(i * 4) + " y=" + clip.get(i * 4 + 1) + " z=" + clip.get(i * 4 + 2) + " w=" + clip.get(i * 4 + 3));
            }
            enabled(GL30.GL_RASTERIZER_DISCARD, discard);
            var target = MinecraftClient.getInstance().getFramebuffer();
            int w = target.textureWidth, h = target.textureHeight;
            if (w < 256 || h < 256 || w > 4096 || h > 4096 || (w - 256) % 2 != 0 || (h - 256) % 2 != 0) throw new IllegalStateException("Invalid framebuffer dimensions");
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer); GL11.glBindTexture(GL11.GL_TEXTURE_2D, color);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, w, h, 0, GL11.GL_RGBA, GL11.GL_FLOAT, 0L);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, color, 0);
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, depthBuffer); GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_DEPTH_COMPONENT32F, w, h);
            GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, depthBuffer);
            if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("Incomplete UV probe framebuffer");
            GL11.glViewport(0, 0, w, h); GL11.glEnable(GL11.GL_DEPTH_TEST); GL11.glDepthFunc(GL11.GL_LEQUAL); GL11.glDepthMask(true);
            GL11.glDisable(GL11.GL_BLEND); GL11.glDisable(GL11.GL_CULL_FACE); GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glClearColor(0, 0, 0, 0); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            GL11.glDrawArrays(GL11.GL_TRIANGLE_FAN, 0, 4); GL11.glFinish();
            for (int x : new int[] {94, 95, 96}) {
                FloatBuffer value = BufferUtils.createFloatBuffer(4);
                GL11.glReadPixels((w - 256) / 2 + x, (h - 256) / 2 + 256 - 1 - 187, 1, 1, GL11.GL_RGBA, GL11.GL_FLOAT, value);
                System.out.println("GECKO_WAVE_UV_SAMPLE x=" + x + " y=187 u=" + value.get(0) + " v=" + value.get(1) + " covered=" + value.get(3));
            }
        } finally {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFramebuffer); GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, previousRenderbuffer);
            GL30.glBindBufferBase(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, previousFeedbackBase); GL15.glBindBuffer(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, previousFeedback);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture); GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, previousArray);
            GL30.glBindVertexArray(previousVao); GL20.glUseProgram(previousProgram);
            GL11.glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
            GL11.glClearColor(clear.get(0), clear.get(1), clear.get(2), clear.get(3)); GL11.glDepthMask(depthMask); GL11.glDepthFunc(previousDepthFunction);
            enabled(GL11.GL_DEPTH_TEST, depth); enabled(GL11.GL_BLEND, blend); enabled(GL11.GL_CULL_FACE, cull); enabled(GL11.GL_SCISSOR_TEST, scissor);
            enabled(GL30.GL_RASTERIZER_DISCARD, discard);
            GL30.glDeleteRenderbuffers(depthBuffer); GL11.glDeleteTextures(color); GL30.glDeleteFramebuffers(framebuffer);
            GL15.glDeleteBuffers(feedback); GL15.glDeleteBuffers(input); GL30.glDeleteVertexArrays(vao); GL20.glDeleteProgram(program); GL20.glDeleteShader(fragment);
        }
    }

    private static void enabled(int state, boolean on) { if (on) GL11.glEnable(state); else GL11.glDisable(state); }
}
