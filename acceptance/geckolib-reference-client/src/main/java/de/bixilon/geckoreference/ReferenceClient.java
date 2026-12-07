/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package de.bixilon.geckoreference;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.joml.Quaternionf;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.nio.file.Path;
import java.nio.file.Files;

/** An opt-in capture inside the real Minecraft client, with no account or world required. */
public final class ReferenceClient implements ClientModInitializer {
    private boolean opened;

    @Override public void onInitializeClient() {
        if (Boolean.getBoolean("gecko.reference.world")) {
            WorldProbe.init();
            return;
        }
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!opened && client.currentScreen instanceof TitleScreen && client.getOverlay() == null) {
                opened = true;
                client.setScreen(Boolean.getBoolean("gecko.reference.candidate") ? new CandidateScreen() :
                        Boolean.getBoolean("gecko.reference.scaleLadder") ? new ScaleLadderScreen() : new CaptureScreen());
            }
        });
    }

    private static final class Fixture implements GeoAnimatable {
        private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
        private final String clip;
        private boolean firstTick = true;
        private double tick;
        private final boolean triggerApi;
        private AnimationController<Fixture> controller;
        Fixture(String clip) { this(clip, false); }
        Fixture(String clip, boolean triggerApi) { this.clip = clip; this.triggerApi = triggerApi; }
        @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
            if (clip != null) {
                var animation = RawAnimation.begin().thenLoop(clip);
                controller = new AnimationController<>(this, "acceptance", 0, state -> state.setAndContinue(animation));
                if (triggerApi) controller.triggerableAnim("acceptance_trigger", RawAnimation.begin().thenPlay("animation.fixture.trigger"));
                controllers.add(controller);
            }
        }
        @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
        @Override public double getTick(Object object) { return tick; }
    }

    private static class FixtureModel extends GeoModel<Fixture> {
        private final String geometry;
        private final String animation;
        FixtureModel(String geometry) { this(geometry, "animations/fixture.animation.json"); }
        FixtureModel(String geometry, String animation) { this.geometry = geometry; this.animation = animation; }
        // These fixture clips contain no MoLang queries; the client has no world.
        @Override public void applyMolangQueries(Fixture fixture, double time) { }
        @Override public Identifier getModelResource(Fixture fixture) { return new Identifier("gecko_reference", geometry); }
        @Override public Identifier getTextureResource(Fixture fixture) { return new Identifier("gecko_reference", "textures/entity/fixture.png"); }
        @Override public Identifier getAnimationResource(Fixture fixture) { return new Identifier("gecko_reference", animation); }
    }

    /** Static, unshaded candidate views in the pinned reference client. */
    private static final class CandidateScreen extends Screen {
        private final Fixture fixture = new Fixture(null);
        private final FixtureModel model = new FixtureModel("geo/candidate.geo.json", "animations/candidate.animation.json") {
            @Override public Identifier getTextureResource(Fixture fixture) {
                return new Identifier("gecko_reference", "textures/entity/candidate.png");
            }
        };
        private final GeoObjectRenderer<Fixture> renderer = new GeoObjectRenderer<>(model);
        private final java.util.List<Fixture> animatedFixtures = new java.util.ArrayList<>();
        private final java.util.List<ControlledRenderer> animatedRenderers = new java.util.ArrayList<>();
        private final java.util.List<double[]> sampleTimes = new java.util.ArrayList<>();
        private final java.util.List<String> clipNames = new java.util.ArrayList<>();
        private int frame;
        private final RenderLayer unshaded = new RenderLayer("gecko_reference_candidate_unshaded",
                VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL, VertexFormat.DrawMode.QUADS,
                2048, false, false, () -> {
                    RenderSystem.setShader(GameRenderer::getRenderTypeEyesProgram);
                    RenderSystem.setShaderTexture(0, model.getTextureResource(fixture));
                    RenderSystem.disableBlend(); RenderSystem.enableDepthTest(); RenderSystem.depthMask(true); RenderSystem.disableCull();
                }, RenderSystem::enableCull) { };
        CandidateScreen() {
            super(Text.literal("Candidate GeckoLib capture"));
            try {
                var plan = com.google.gson.JsonParser.parseString(Files.readString(Path.of(System.getProperty("gecko.reference.candidatePlan")))).getAsJsonArray();
                for (var entry : plan) {
                    var clip = entry.getAsJsonObject();
                    var name = clip.get("name").getAsString();
                    var times = clip.getAsJsonArray("times");
                    if (name.isEmpty() || times.size() != 4) throw new IllegalArgumentException("Invalid candidate animation plan");
                    double[] samples = new double[4];
                    for (int i = 0; i < 4; i++) {
                        samples[i] = times.get(i).getAsDouble();
                        if (!Double.isFinite(samples[i]) || samples[i] < 0) throw new IllegalArgumentException("Invalid candidate sample time");
                    }
                    clipNames.add(name); sampleTimes.add(samples);
                    animatedFixtures.add(new Fixture(name)); animatedRenderers.add(new ControlledRenderer(model));
                }
            } catch (java.io.IOException error) { throw new IllegalStateException("Cannot read candidate animation plan", error); }
        }
        @Override public boolean shouldPause() { return false; }
        @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
            context.fill(0, 0, width, height, 0xff333333);
            var matrices = context.getMatrices(); matrices.push();
            double centerX = Double.parseDouble(System.getProperty("gecko.reference.centerX"));
            double centerY = Double.parseDouble(System.getProperty("gecko.reference.centerY"));
            double scale = 128.0 * Double.parseDouble(System.getProperty("gecko.reference.projectionScale")) /
                    MinecraftClient.getInstance().getWindow().getScaleFactor();
            int yaw = frame < 8 ? (frame / 2) * 90 : 0;
            double radians = Math.toRadians(yaw);
            double offset = .5 * (1 - Math.cos(radians) - Math.sin(radians));
            matrices.translate(width / 2.0 + scale * (0.5 - centerX - offset), height / 2.0 + scale * (0.51 + centerY), 100);
            matrices.scale((float) scale, (float) -scale, (float) scale);
            matrices.multiply(new Quaternionf().rotationY((float) Math.toRadians(180 + yaw)));
            var consumers = context.getVertexConsumers();
            String name;
            String clipName = "none";
            double sampledSeconds = 0;
            if (frame < 8) {
                renderer.render(matrices, fixture, consumers, unshaded, consumers.getBuffer(unshaded), 0xf000f0);
                name = "candidate-yaw-" + yaw + (frame % 2 == 1 ? "-repeat" : "") + ".png";
            } else {
                int index = (frame - 8) / 10, phase = (frame - 8) % 10;
                int sample = phase < 2 ? 0 : (phase - 2) / 2;
                var animated = animatedFixtures.get(index);
                sampledSeconds = sampleTimes.get(index)[sample];
                animated.tick = phase == 0 ? 0 : phase == 1 ? 1 : 1 + 20 * sampledSeconds;
                animatedRenderers.get(index).render(matrices, animated, consumers, unshaded, consumers.getBuffer(unshaded), 0xf000f0);
                clipName = clipNames.get(index);
                name = phase < 2 ? null : "candidate-clip-" + (index + 1) + "-sample-" + (sample + 1) + (phase % 2 == 1 ? "-repeat" : "") + ".png";
            }
            matrices.pop(); context.draw();
            if (name != null) try (var image = ScreenshotRecorder.takeScreenshot(MinecraftClient.getInstance().getFramebuffer())) {
                Path output = Path.of(System.getProperty("gecko.reference.output")).resolveSibling(name);
                if (Files.exists(output)) throw new IllegalStateException("Capture already exists: " + output);
                image.writeTo(output);
                System.out.println("GECKO_CANDIDATE_FRAME name=" + name + " yaw=" + yaw + " seconds=" + sampledSeconds + " clip=" + clipName);
            } catch (Exception error) { throw new RuntimeException("Candidate capture failed", error); }
            if (++frame == 8 + 10 * clipNames.size()) MinecraftClient.getInstance().scheduleStop();
        }
    }

    /** Separate opt-in game framebuffer capture for the generated scale ladder. */
    private static final class ScaleLadderScreen extends Screen {
        private static final String[] CLIPS = {
            "scale_double_reflection", "scale_negative_x", "scale_negative_xy", "scale_negative_xyz", "scale_negative_y", "scale_negative_z",
            "scale_nonuniform_positive", "scale_tiny_positive", "scale_uniform_negative", "scale_uniform_positive",
            "scale_zero_all", "scale_zero_x", "scale_zero_y", "scale_zero_z", "trigger", "wave"
        };
        private final Fixture neutral = new Fixture(null);
        private final FixtureModel model = new FixtureModel("geo/fixture-scale-ladder.geo.json", "animations/fixture-scale-ladder.animation.json");
        private final GeoObjectRenderer<Fixture> neutralRenderer = new GeoObjectRenderer<>(model);
        private final Fixture[] fixtures = new Fixture[CLIPS.length];
        private final ControlledRenderer[] renderers = new ControlledRenderer[CLIPS.length];
        private int frames;
        private boolean depthLogged;
        private final RenderLayer unshaded = new RenderLayer("gecko_reference_scale_unshaded",
                VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL, VertexFormat.DrawMode.QUADS,
                2048, false, false, () -> {
                    RenderSystem.setShader(GameRenderer::getRenderTypeEyesProgram);
                    RenderSystem.setShaderTexture(0, model.getTextureResource(neutral));
                    RenderSystem.disableBlend(); RenderSystem.enableDepthTest(); RenderSystem.depthMask(true); RenderSystem.disableCull();
                    if (!depthLogged) {
                        int framebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
                        int attachment = framebuffer == 0 ? GL11.GL_DEPTH : GL30.GL_DEPTH_ATTACHMENT;
                        int bits = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_FRAMEBUFFER, attachment, GL30.GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE);
                        int type = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_FRAMEBUFFER, attachment, GL30.GL_FRAMEBUFFER_ATTACHMENT_COMPONENT_TYPE);
                        var viewport = BufferUtils.createIntBuffer(4); GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
                        System.out.println("GECKO_SCALE_DEPTH func=" + GL11.glGetInteger(GL11.GL_DEPTH_FUNC) + " bits=" + bits + " type=" + type +
                                " viewport=" + viewport.get(0) + "," + viewport.get(1) + "," + viewport.get(2) + "," + viewport.get(3));
                        depthLogged = true;
                    }
                }, RenderSystem::enableCull) { };
        ScaleLadderScreen() {
            super(Text.literal("GeckoLib scale ladder capture"));
            for (int i = 0; i < CLIPS.length; i++) {
                fixtures[i] = new Fixture("animation.fixture." + CLIPS[i]);
                renderers[i] = new ControlledRenderer(new FixtureModel("geo/fixture-scale-ladder.geo.json", "animations/fixture-scale-ladder.animation.json"));
            }
        }
        @Override public boolean shouldPause() { return false; }
        @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
            context.fill(0, 0, width, height, 0xff333333);
            var matrices = context.getMatrices(); matrices.push();
            double centerX = Double.parseDouble(System.getProperty("gecko.reference.centerX"));
            double centerY = Double.parseDouble(System.getProperty("gecko.reference.centerY"));
            double nativeScale = Double.parseDouble(System.getProperty("gecko.reference.projectionScale"));
            double depthScaleDivisor = Double.parseDouble(System.getProperty("gecko.reference.depthScaleDivisor", "1"));
            if (!Double.isFinite(depthScaleDivisor) || depthScaleDivisor <= 0) throw new IllegalArgumentException("Invalid scale depth divisor");
            double guiScale = MinecraftClient.getInstance().getWindow().getScaleFactor();
            if (frames == 0) System.out.println("GECKO_SCALE_CAMERA centerX=" + centerX + " centerY=" + centerY + " scale=" + nativeScale + " guiScale=" + guiScale);
            if (frames == 0) System.out.println("GECKO_SCALE_DEPTH_DIVISOR value=" + depthScaleDivisor);
            float scale = (float) (128.0 * nativeScale / guiScale);
            int yaw = frames < 8 ? (frames / 2) * 90 : 0;
            double yawRadians = Math.toRadians(yaw);
            // GeoObjectRenderer adds a half-block X/Z offset inside the yaw.
            // Keep the subject's world origin fixed as the view rotates.
            double yawOffset = .5 * (1 - Math.cos(yawRadians) - Math.sin(yawRadians));
            matrices.translate(width / 2.0 + scale * (0.5 - centerX - yawOffset), height / 2.0 + scale * (0.51 + centerY), 100);
            matrices.scale(scale, -scale, (float) (scale / depthScaleDivisor));
            matrices.multiply(new Quaternionf().rotationY((float) Math.toRadians(180 + yaw)));
            var consumers = context.getVertexConsumers();
            String name = null;
            String sampledClip = "none";
            double sampledTick = 0;
            ControlledRenderer sampledRenderer = null;
            if (frames < 8) {
                neutralRenderer.render(matrices, neutral, consumers, unshaded, consumers.getBuffer(unshaded), 0xf000f0);
                name = "yaw-" + yaw + (frames % 2 == 1 ? "-repeat" : "") + ".png";
            } else {
                int index = (frames - 8) / 10, phase = (frames - 8) % 10;
                if (index >= CLIPS.length) throw new IllegalStateException("Scale ladder frame overflow");
                int sample = phase < 2 ? 0 : (phase - 2) / 2;
                double lengthTicks = CLIPS[index].equals("trigger") ? 20 : 40;
                fixtures[index].tick = phase == 0 ? 0 : phase == 1 ? 1 : 1 + lengthTicks * sample / 4.0;
                sampledClip = "animation.fixture." + CLIPS[index]; sampledTick = fixtures[index].tick;
                sampledRenderer = renderers[index];
                renderers[index].render(matrices, fixtures[index], consumers, unshaded, consumers.getBuffer(unshaded), 0xf000f0);
                if (phase >= 2) name = "clip-" + (index + 1) + "-sample-" + (sample + 1) + (phase % 2 == 1 ? "-repeat" : "") + ".png";
            }
            matrices.pop(); context.draw();
            if (name != null) try (var image = ScreenshotRecorder.takeScreenshot(MinecraftClient.getInstance().getFramebuffer())) {
                Path output = Path.of(System.getProperty("gecko.reference.output")).resolveSibling(name);
                if (Files.exists(output)) throw new IllegalStateException("Capture already exists: " + output);
                image.writeTo(output);
                System.out.println("GECKO_SCALE_FRAME name=" + name + " clip=" + sampledClip + " tick=" + sampledTick + " yaw=" + yaw);
                if (sampledRenderer != null) for (String boneName : new String[] {"root", "arm"}) {
                    var bone = sampledRenderer.controlledModel.getBone(boneName).orElseThrow();
                    System.out.println("GECKO_SCALE_BONE name=" + name + " bone=" + boneName +
                            " x=" + bone.getScaleX() + " y=" + bone.getScaleY() + " z=" + bone.getScaleZ());
                }
            } catch (Exception error) { throw new RuntimeException("Scale ladder capture failed", error); }
            if (++frames == 168) MinecraftClient.getInstance().scheduleStop();
        }
    }

    /** Counts actual GeckoLib layer callbacks without drawing an additional layer. */
    private static final class CountingLayer extends software.bernie.geckolib.renderer.layer.GeoRenderLayer<Fixture> {
        int before, after, bones;
        boolean drawTintedPass, drawTranslucentPass, drawTexturePass, drawEyesPass;
        RenderLayer translucentLayer, textureLayer, eyesLayer;
        CountingLayer(GeoObjectRenderer<Fixture> renderer) { super(renderer); }
        void reset() { before = after = bones = 0; }
        @Override public void preRender(MatrixStack matrices, Fixture fixture, BakedGeoModel model, RenderLayer layer,
                VertexConsumerProvider consumers, VertexConsumer vertices, float partial, int light, int overlay) { before++; }
        @Override public void render(MatrixStack matrices, Fixture fixture, BakedGeoModel model, RenderLayer layer,
                VertexConsumerProvider consumers, VertexConsumer vertices, float partial, int light, int overlay) {
            after++;
            if (drawTintedPass) getRenderer().actuallyRender(matrices, fixture, model, layer, consumers, vertices,
                    true, partial, light, overlay, 0f, 1f, 0f, 1f);
            if (drawTranslucentPass) getRenderer().actuallyRender(matrices, fixture, model, translucentLayer, consumers,
                    consumers.getBuffer(translucentLayer), true, partial, light, overlay, 0f, 1f, 0f, 128f / 255f);
            if (drawTexturePass) getRenderer().actuallyRender(matrices, fixture, model, textureLayer, consumers,
                    consumers.getBuffer(textureLayer), true, partial, light, overlay, 1f, 1f, 1f, 1f);
            if (drawEyesPass) getRenderer().actuallyRender(matrices, fixture, model, eyesLayer, consumers,
                    consumers.getBuffer(eyesLayer), true, partial, light, overlay, 1f, 1f, 1f, 1f);
        }
        @Override public void renderForBone(MatrixStack matrices, Fixture fixture, software.bernie.geckolib.cache.object.GeoBone bone,
                RenderLayer layer, VertexConsumerProvider consumers, VertexConsumer vertices, float partial, int light, int overlay) { bones++; }
    }

    private static final class OrderedTintLayer extends software.bernie.geckolib.renderer.layer.GeoRenderLayer<Fixture> {
        private final RenderLayer translucent;
        private final StringBuilder trace;
        private final boolean green;
        OrderedTintLayer(GeoObjectRenderer<Fixture> renderer, RenderLayer translucent, StringBuilder trace, boolean green) {
            super(renderer); this.translucent = translucent; this.trace = trace; this.green = green;
        }
        @Override public void render(MatrixStack matrices, Fixture fixture, BakedGeoModel model, RenderLayer layer,
                VertexConsumerProvider consumers, VertexConsumer vertices, float partial, int light, int overlay) {
            trace.append(green ? 'G' : 'R');
            getRenderer().actuallyRender(matrices, fixture, model, translucent, consumers,
                    consumers.getBuffer(translucent), true, partial, light, overlay,
                    green ? 0f : 1f, green ? 1f : 0f, 0f, 128f / 255f);
        }
    }

    /** Injects a deterministic tick into GeckoLib's real animation processor. */
    private static final class ControlledRenderer extends GeoObjectRenderer<Fixture> {
        private final FixtureModel controlledModel;
        ControlledRenderer(FixtureModel model) { super(model); this.controlledModel = model; }
        @Override public void actuallyRender(MatrixStack matrices, Fixture fixture, BakedGeoModel baked,
                RenderLayer layer, VertexConsumerProvider providers, VertexConsumer vertices, boolean rerender,
                float partial, int light, int overlay, float red, float green, float blue, float alpha) {
            var state = new AnimationState<>(fixture, 0, 0, partial, false);
            // GeoModel adds the client's partial tick at startup. Cancel it
            // once so the subsequently supplied fixed tick values share an epoch.
            double value = fixture.firstTick ? -MinecraftClient.getInstance().getTickDelta() : fixture.tick;
            fixture.firstTick = false;
            state.setData(DataTickets.TICK, value);
            controlledModel.handleAnimations(fixture, getInstanceId(fixture), state);
            // The pose was already evaluated above; prevent a second evaluation
            // against RenderUtils' wall clock while using GeckoLib's renderer.
            super.actuallyRender(matrices, fixture, baked, layer, providers, vertices, true,
                    partial, light, overlay, red, green, blue, alpha);
        }
    }

    /** Test-only filter over GeckoLib's completed quad vertex stream. */
    private static final class QuadFilter implements VertexConsumer {
        private final VertexConsumer target;
        private final int mode;
        private final boolean traceVertices;
        private int seen;
        private int emitted;
        private final java.util.List<float[]> tracedPositions = new java.util.ArrayList<>();
        private final java.util.List<float[]> waveVertices = new java.util.ArrayList<>();
        private final java.util.List<Runnable> quad7 = new java.util.ArrayList<>();
        private final java.util.List<Runnable> quad9 = new java.util.ArrayList<>();
        QuadFilter(VertexConsumer target, int mode, boolean traceVertices) { this.target = target; this.mode = mode; this.traceVertices = traceVertices; }
        @Override public void vertex(float x, float y, float z, float r, float g, float b, float a,
                float u, float v, int overlay, int light, float nx, float ny, float nz) {
            int vertex = seen++;
            int quad = vertex / 4;
            if (mode == 5 && quad == 1) waveVertices.add(new float[] {x, y, z, u, v});
            if (traceVertices && (quad == 7 || quad == 9)) {
                tracedPositions.add(new float[] {x, y, z});
                System.out.println("GECKO_VERTEX quad=" + quad + " vertex=" + (vertex % 4) + " x=" + x + " y=" + y + " z=" + z + " u=" + u + " v=" + v);
            }
            boolean selected = switch (mode) {
                case 0 -> quad == 7;
                case 1 -> quad == 9;
                case 2 -> quad == 7 || quad == 9;
                case 3 -> quad != 7 && quad != 9;
                case 4 -> quad == 7 || quad == 9;
                case 5 -> true;
                default -> throw new IllegalStateException("Unknown quad filter");
            };
            if (selected) {
                emitted++;
                if (mode == 4) {
                    (quad == 7 ? quad7 : quad9).add(() -> target.vertex(x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz));
                } else {
                    target.vertex(x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz);
                }
            }
        }
        void verify() {
            if (mode == 5) {
                if (seen != 48 || emitted != 48 || waveVertices.size() != 4) throw new IllegalStateException("Unexpected wave vertex stream");
                return;
            }
            int expected = mode < 2 ? 4 : mode == 3 ? 40 : 8;
            if (seen != 48 || emitted != expected) throw new IllegalStateException("Unexpected GeckoLib quad stream: " + seen + "/" + emitted);
            System.out.println("GECKO_QUAD_FILTER mode=" + mode + " seen=" + seen + " emitted=" + emitted);
            if (traceVertices) GameClipProbe.capture(tracedPositions);
            if (mode == 4) {
                quad9.forEach(Runnable::run);
                quad7.forEach(Runnable::run);
            }
        }
        @Override public VertexConsumer vertex(double x, double y, double z) { throw new UnsupportedOperationException(); }
        @Override public VertexConsumer color(int r, int g, int b, int a) { throw new UnsupportedOperationException(); }
        @Override public VertexConsumer texture(float u, float v) { throw new UnsupportedOperationException(); }
        @Override public VertexConsumer overlay(int u, int v) { throw new UnsupportedOperationException(); }
        @Override public VertexConsumer light(int u, int v) { throw new UnsupportedOperationException(); }
        @Override public VertexConsumer normal(float x, float y, float z) { throw new UnsupportedOperationException(); }
        @Override public void next() { throw new UnsupportedOperationException(); }
        @Override public void fixedColor(int r, int g, int b, int a) { throw new UnsupportedOperationException(); }
        @Override public void unfixColor() { throw new UnsupportedOperationException(); }
    }

    private static final class CaptureScreen extends Screen {
        private final Fixture fixture = new Fixture(null);
        private final Fixture animatedFixture = new Fixture("animation.fixture.wave");
        private final Fixture triggerFixture = new Fixture("animation.fixture.trigger");
        private final Fixture apiTriggerFixture = new Fixture("animation.fixture.wave", true);
        private final Fixture liveLayerFixture = new Fixture(null);
        private final GeoObjectRenderer<Fixture> liveLayerRenderer = new GeoObjectRenderer<>(new FixtureModel("geo/fixture-explicit.geo.json"));
        private final CountingLayer liveLayer = new CountingLayer(liveLayerRenderer);
        private final Fixture orderFixture = new Fixture(null);
        private final GeoObjectRenderer<Fixture> greenRedRenderer = new GeoObjectRenderer<>(new FixtureModel("geo/fixture-explicit.geo.json"));
        private final GeoObjectRenderer<Fixture> redGreenRenderer = new GeoObjectRenderer<>(new FixtureModel("geo/fixture-explicit.geo.json"));
        private final StringBuilder orderTrace = new StringBuilder();
        private final ControlledRenderer apiTriggerRenderer = new ControlledRenderer(new FixtureModel("geo/fixture-explicit.geo.json"));
        private final FixtureModel[] models = {new FixtureModel("geo/fixture.geo.json"), new FixtureModel("geo/fixture-explicit.geo.json")};
        private final GeoObjectRenderer<Fixture> original = new GeoObjectRenderer<>(models[0]);
        private final GeoObjectRenderer<Fixture> explicit = new GeoObjectRenderer<>(models[1]);
        private final java.util.List<GeoObjectRenderer<Fixture>> ladder = java.util.List.of(
                new GeoObjectRenderer<>(new FixtureModel("geo/fixture-rotation-ladder.geo.json")),
                new GeoObjectRenderer<>(new FixtureModel("geo/fixture-bone-rotation-ladder.geo.json")),
                new GeoObjectRenderer<>(new FixtureModel("geo/fixture-per-face.geo.json"))
        );
        private final java.util.List<Fixture> ladderAnimatedFixtures = java.util.List.of(
                new Fixture("animation.fixture.wave"), new Fixture("animation.fixture.wave"), new Fixture("animation.fixture.wave"));
        private final java.util.List<ControlledRenderer> ladderAnimated = java.util.List.of(
                new ControlledRenderer(new FixtureModel("geo/fixture-rotation-ladder.geo.json")),
                new ControlledRenderer(new FixtureModel("geo/fixture-bone-rotation-ladder.geo.json")),
                new ControlledRenderer(new FixtureModel("geo/fixture-per-face.geo.json")));
        private final java.util.List<Fixture> ladderTriggerFixtures = java.util.List.of(
                new Fixture("animation.fixture.trigger"), new Fixture("animation.fixture.trigger"), new Fixture("animation.fixture.trigger"));
        private final java.util.List<ControlledRenderer> ladderTrigger = java.util.List.of(
                new ControlledRenderer(new FixtureModel("geo/fixture-rotation-ladder.geo.json")),
                new ControlledRenderer(new FixtureModel("geo/fixture-bone-rotation-ladder.geo.json")),
                new ControlledRenderer(new FixtureModel("geo/fixture-per-face.geo.json")));
        private final ControlledRenderer animated = new ControlledRenderer(new FixtureModel("geo/fixture-explicit.geo.json"));
        private final ControlledRenderer trigger = new ControlledRenderer(new FixtureModel("geo/fixture-explicit.geo.json"));
        private int frames;
        private int savedDepthFunction;
        private boolean depthLogged;
        private boolean rasterLogged;
        private java.util.List<float[]> waveUvVertices;
        // Diagnostic only: Minecraft's eyes shader does not apply directional
        // lighting. Use opaque depth-writing state for this opaque fixture.
        private final RenderLayer unshaded = new RenderLayer("gecko_reference_unshaded",
                VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL, VertexFormat.DrawMode.QUADS,
                2048, false, false,
                () -> {
                    RenderSystem.setShader(GameRenderer::getRenderTypeEyesProgram);
                    RenderSystem.setShaderTexture(0, models[1].getTextureResource(fixture));
                    RenderSystem.disableBlend();
                    if (frames >= 362) GL11.glColorMask(false, false, false, false);
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthMask(true);
                    RenderSystem.disableCull();
                    savedDepthFunction = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
                    if (!depthLogged) {
                        int framebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
                        int attachment = framebuffer == 0 ? GL11.GL_DEPTH : GL30.GL_DEPTH_ATTACHMENT;
                        int bits = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_FRAMEBUFFER, attachment, GL30.GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE);
                        int type = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_FRAMEBUFFER, attachment, GL30.GL_FRAMEBUFFER_ATTACHMENT_COMPONENT_TYPE);
                        System.out.println("GECKO_DEPTH_STATE func=" + savedDepthFunction + " framebuffer=" + framebuffer + " bits=" + bits + " type=" + type);
                        depthLogged = true;
                    }
                    if (frames == 227 && !rasterLogged) {
                        var viewport = BufferUtils.createIntBuffer(4);
                        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
                        System.out.println("GECKO_RASTER_STATE subpixel=" + GL11.glGetInteger(GL11.GL_SUBPIXEL_BITS) +
                                " sampleBuffers=" + GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_SAMPLE_BUFFERS) +
                                " samples=" + GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_SAMPLES) +
                                " multisample=" + GL11.glIsEnabled(org.lwjgl.opengl.GL13.GL_MULTISAMPLE) +
                                " scissor=" + GL11.glIsEnabled(GL11.GL_SCISSOR_TEST) +
                                " viewport=" + viewport.get(0) + "," + viewport.get(1) + "," + viewport.get(2) + "," + viewport.get(3));
                        rasterLogged = true;
                    }
                    if (frames == 232 || frames == 235) GL11.glDepthFunc(GL11.GL_LESS);
                    if (frames == 233 || frames == 236 || frames >= 352) GL11.glDepthFunc(GL11.GL_LEQUAL);
                    // Diagnostic-only controls compress depth precision while
                    // leaving the baseline image and X/Y projection unchanged.
                    if (frames == 224) GL11.glDepthRange(0.45, 0.55);
                    if (frames == 225) GL11.glDepthRange(0.495, 0.505);
                }, () -> {
                    GL11.glDepthRange(0, 1);
                    GL11.glColorMask(true, true, true, true);
                    GL11.glDepthFunc(savedDepthFunction);
                    RenderSystem.enableCull();
                }) { };
        // Diagnostic translucent pass: straight alpha, depth test on, depth writes off.
        private final RenderLayer translucentControl = new RenderLayer("gecko_reference_translucent_control",
                VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL, VertexFormat.DrawMode.QUADS,
                2048, false, true, () -> {
                    RenderSystem.setShader(GameRenderer::getRenderTypeEyesProgram);
                    RenderSystem.setShaderTexture(0, models[1].getTextureResource(fixture));
                    RenderSystem.enableBlend();
                    GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                    RenderSystem.enableDepthTest();
                    GL11.glDepthFunc(GL11.GL_LEQUAL);
                    RenderSystem.depthMask(false);
                    RenderSystem.disableCull();
                }, () -> {
                    RenderSystem.depthMask(true);
                    RenderSystem.disableBlend();
                    RenderSystem.enableCull();
                }) { };
        private final RenderLayer textureControl = new RenderLayer("gecko_reference_distinct_texture_control",
                VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL, VertexFormat.DrawMode.QUADS,
                2048, false, true, () -> {
                    RenderSystem.setShader(GameRenderer::getRenderTypeEyesProgram);
                    RenderSystem.setShaderTexture(0, new Identifier("gecko_reference", "textures/entity/layer-control.png"));
                    RenderSystem.enableBlend();
                    GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                    RenderSystem.enableDepthTest(); GL11.glDepthFunc(GL11.GL_LEQUAL);
                    RenderSystem.depthMask(false); RenderSystem.disableCull();
                }, () -> { RenderSystem.depthMask(true); RenderSystem.disableBlend(); RenderSystem.enableCull(); }) { };
        private final RenderLayer eyesControl = new RenderLayer("gecko_reference_distinct_eyes_control",
                VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL, VertexFormat.DrawMode.QUADS,
                2048, false, true, () -> {
                    RenderSystem.setShader(GameRenderer::getRenderTypeEyesProgram);
                    RenderSystem.setShaderTexture(0, new Identifier("gecko_reference", "textures/entity/layer-control.png"));
                    RenderSystem.enableBlend(); GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE);
                    RenderSystem.enableDepthTest(); GL11.glDepthFunc(GL11.GL_LEQUAL);
                    RenderSystem.depthMask(false); RenderSystem.enableCull();
                }, () -> { RenderSystem.depthMask(true); RenderSystem.disableBlend(); RenderSystem.enableCull(); }) { };
        CaptureScreen() {
            super(Text.literal("GeckoLib reference capture"));
            liveLayer.translucentLayer = translucentControl;
            liveLayer.textureLayer = textureControl;
            liveLayer.eyesLayer = eyesControl;
            liveLayerRenderer.addRenderLayer(liveLayer);
            greenRedRenderer.addRenderLayer(new OrderedTintLayer(greenRedRenderer, translucentControl, orderTrace, true));
            greenRedRenderer.addRenderLayer(new OrderedTintLayer(greenRedRenderer, translucentControl, orderTrace, false));
            redGreenRenderer.addRenderLayer(new OrderedTintLayer(redGreenRenderer, translucentControl, orderTrace, false));
            redGreenRenderer.addRenderLayer(new OrderedTintLayer(redGreenRenderer, translucentControl, orderTrace, true));
        }
        @Override public boolean shouldPause() { return false; }
        @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
            context.fill(0, 0, width, height, 0xff333333);
            var matrices = context.getMatrices();
            matrices.push();
            boolean matched = Boolean.getBoolean("gecko.reference.match");
            if (matched) {
                // Native capture uses a 256-pixel orthographic frame and a
                // standing 180-degree yaw. GeoObjectRenderer.preRender adds
                // (0.5, 0.51, 0.5) before that model rotation.
                double centerX = Double.parseDouble(System.getProperty("gecko.reference.centerX"));
                double centerY = Double.parseDouble(System.getProperty("gecko.reference.centerY"));
                double nativeScale = Double.parseDouble(System.getProperty("gecko.reference.projectionScale"));
                double guiScale = MinecraftClient.getInstance().getWindow().getScaleFactor();
                float scale = (float) (128.0 * nativeScale / guiScale);
                if (frames == 218) {
                    var projection = RenderSystem.getProjectionMatrix();
                    var modelView = RenderSystem.getModelViewMatrix();
                    System.out.println("GECKO_PROJECTION guiScale=" + guiScale + " scale=" + scale +
                            " projection=" + java.util.Arrays.toString(projection.get(new float[16])) +
                            " modelView=" + java.util.Arrays.toString(modelView.get(new float[16])));
                }
                // Four isolated subpixel camera probes at the 0.25s sample.
                // These do not replace the unperturbed acceptance capture.
                double probeX = frames == 220 ? 0.001 / guiScale : frames == 221 ? -0.001 / guiScale : 0;
                double probeY = frames == 222 ? 0.001 / guiScale : frames == 223 ? -0.001 / guiScale : 0;
                matrices.translate(width / 2.0 + scale * (0.5 - centerX) + probeX,
                        height / 2.0 + scale * (0.51 + centerY) + probeY, 100);
                matrices.scale(scale, -scale, scale);
                matrices.multiply(new Quaternionf().rotationY((float) Math.PI));
            } else {
                matrices.translate(width / 2.0 - 79, height / 2.0 + 63, 100);
                matrices.scale(90, -90, 90);
                matrices.multiply(new Quaternionf().rotationY((float) Math.toRadians(35)));
            }
            var consumers = context.getVertexConsumers();
            var layer = frames >= 60 ? unshaded : RenderLayer.getEntityCutoutNoCull(models[0].getTextureResource(fixture));
            if (frames >= 362) {
                liveLayer.reset();
                liveLayer.drawTintedPass = false; liveLayer.drawTranslucentPass = false; liveLayer.drawTexturePass = false; liveLayer.drawEyesPass = true;
                liveLayerRenderer.render(matrices, liveLayerFixture, consumers, layer, consumers.getBuffer(layer), 0xf000f0);
                System.out.println("GECKO_EYES_LAYER frame=" + frames + " before=" + liveLayer.before + " bones=" + liveLayer.bones + " after=" + liveLayer.after);
            } else if (frames >= 360) {
                liveLayer.reset();
                liveLayer.drawTintedPass = false; liveLayer.drawTranslucentPass = false; liveLayer.drawTexturePass = true;
                liveLayerRenderer.render(matrices, liveLayerFixture, consumers, layer, consumers.getBuffer(layer), 0xf000f0);
                System.out.println("GECKO_TEXTURE_LAYER frame=" + frames + " before=" + liveLayer.before + " bones=" + liveLayer.bones + " after=" + liveLayer.after);
            } else if (frames >= 356) {
                orderTrace.setLength(0);
                var renderer = frames < 358 ? greenRedRenderer : redGreenRenderer;
                renderer.render(matrices, orderFixture, consumers, layer, consumers.getBuffer(layer), 0xf000f0);
                System.out.println("GECKO_LAYER_ORDER frame=" + frames + " callbacks=" + orderTrace);
            } else if (frames >= 348) {
                liveLayer.reset();
                liveLayer.drawTintedPass = frames >= 352 && frames < 354;
                liveLayer.drawTranslucentPass = frames >= 354;
                liveLayerRenderer.render(matrices, liveLayerFixture, consumers, layer, consumers.getBuffer(layer), 0xf000f0);
                System.out.println("GECKO_LAYER_API frame=" + frames + " before=" + liveLayer.before + " bones=" + liveLayer.bones + " after=" + liveLayer.after + " tinted=" + liveLayer.drawTintedPass + " translucent=" + liveLayer.drawTranslucentPass);
            } else if (frames >= 330) {
                if (frames == 334) {
                    boolean accepted = apiTriggerFixture.controller.tryTriggerAnimation("acceptance_trigger");
                    System.out.println("GECKO_TRIGGER_ACCEPTED value=" + accepted);
                    if (!accepted) throw new IllegalStateException("GeckoLib trigger API rejected fixture trigger");
                }
                apiTriggerFixture.tick = frames == 330 ? 0 : frames == 331 ? 1 : frames < 334 ? 11 :
                        frames < 336 ? 12 : frames < 338 ? 17 : frames < 340 ? 22 : frames < 342 ? 32 : frames < 344 ? 37 : frames < 346 ? 38 : 39;
                apiTriggerRenderer.render(matrices, apiTriggerFixture, consumers, layer, consumers.getBuffer(layer), 0xf000f0);
                if (frames >= 332) {
                    var active = apiTriggerFixture.controller.getCurrentAnimation();
                    String name = active == null ? "none" : active.animation().name();
                    System.out.println("GECKO_TRIGGER_API frame=" + frames + " tick=" + apiTriggerFixture.tick +
                            " triggered=" + apiTriggerFixture.controller.isPlayingTriggeredAnimation() +
                            " state=" + apiTriggerFixture.controller.getAnimationState() + " clip=" + name);
                    for (String boneName : new String[] {"root", "arm"}) {
                        var bone = apiTriggerRenderer.controlledModel.getBone(boneName).orElseThrow();
                        System.out.println("GECKO_TRIGGER_BONE frame=" + frames + " bone=" + boneName +
                                " rx=" + bone.getRotX() + " ry=" + bone.getRotY() + " rz=" + bone.getRotZ() +
                                " px=" + bone.getPosX() + " py=" + bone.getPosY() + " pz=" + bone.getPosZ() +
                                " sx=" + bone.getScaleX() + " sy=" + bone.getScaleY() + " sz=" + bone.getScaleZ());
                    }
                }
            } else if (frames >= 300) {
                int index = (frames - 300) / 10;
                int phase = (frames - 300) % 10;
                Fixture selected = ladderTriggerFixtures.get(index);
                selected.tick = phase == 0 ? 0 : phase < 4 ? 1 : phase < 6 ? 6 : phase < 8 ? 11 : 16;
                ladderTrigger.get(index).render(matrices, selected, consumers, layer, consumers.getBuffer(layer), 0xf000f0);
            } else if (frames >= 270) {
                int index = (frames - 270) / 10;
                int phase = (frames - 270) % 10;
                Fixture selected = ladderAnimatedFixtures.get(index);
                selected.tick = phase == 0 ? 0 : phase < 4 ? 1 : phase < 6 ? 11 : phase < 8 ? 21 : 31;
                ladderAnimated.get(index).render(matrices, selected, consumers, layer, consumers.getBuffer(layer), 0xf000f0);
            } else if (frames >= 264) {
                ladder.get((frames - 264) / 2).render(matrices, fixture, consumers, layer, consumers.getBuffer(layer), 0xf000f0);
            } else if (frames >= 260) {
                // First retry at the same tick, then advance by a tiny amount
                // to test whether GeckoLib reapplies the instance pose.
                animatedFixture.tick = frames < 262 ? 31 : 31.000001;
                animated.render(matrices, animatedFixture, consumers, layer, consumers.getBuffer(layer), 0xf000f0);
            } else if (frames >= 180) {
                triggerFixture.tick = frames < 181 ? 0 : frames < 200 ? 1 : frames < 237 ? 6 : frames < 240 ? 11 : 16;
                var actual = consumers.getBuffer(layer);
                int mode = frames >= 226 && frames <= 229 ? frames - 226 : frames == 231 ? 4 : frames == 232 || frames == 233 ? 2 : -1;
                QuadFilter filter = mode < 0 ? null : new QuadFilter(actual, mode, frames == 228);
                trigger.render(matrices, triggerFixture, consumers, layer, filter == null ? actual : filter, 0xf000f0);
                if (filter != null) filter.verify();
            } else if (frames >= 100) {
                animatedFixture.tick = frames < 101 ? 0 : frames < 120 ? 1 : frames < 140 ? 11 : frames < 160 ? 21 : 31;
                var actual = consumers.getBuffer(layer);
                QuadFilter filter = matched && frames == 139 ? new QuadFilter(actual, 5, false) : null;
                animated.render(matrices, animatedFixture, consumers, layer, filter == null ? actual : filter, 0xf000f0);
                if (filter != null) { filter.verify(); waveUvVertices = java.util.List.copyOf(filter.waveVertices); }
            } else {
                (frames >= 20 && frames < 40 || frames >= 60 ? explicit : original).render(matrices, fixture, consumers, layer, consumers.getBuffer(layer), 0xf000f0);
            }
            matrices.pop();
            context.draw();
            if (++frames == 20 || frames == 40 || frames == 60 || frames == 80 || frames == 100 || frames == 119 || frames == 120 || frames == 139 || frames == 140 || frames == 159 || frames == 160 || frames == 179 || frames == 180 || frames == 199 || frames == 200 || frames == 219 || frames == 220 || frames == 221 || frames == 222 || frames == 223 || frames == 224 || frames == 225 || frames == 226 || frames == 227 || frames == 228 || frames == 229 || frames == 230 || frames == 231 || frames == 232 || frames == 233 || frames == 234 || frames == 235 || frames == 236 || frames == 237 || frames == 239 || frames == 240 || frames == 259 || frames == 260 || frames == 261 || frames == 262 || frames == 263 || frames == 264 || frames == 265 || frames == 266 || frames == 267 || frames == 268 || frames == 269 || frames == 270 || (frames >= 273 && frames <= 330 && (frames - 271) % 10 >= 2) || (frames >= 333 && frames <= 348) || (frames >= 351 && frames <= 364)) {
                if (matched && frames >= 227 && frames <= 237) {
                    var framebuffer = MinecraftClient.getInstance().getFramebuffer();
                    int x = (framebuffer.textureWidth - 256) / 2 + 121;
                    int y = framebuffer.textureHeight - 1 - ((framebuffer.textureHeight - 256) / 2 + 55);
                    var depth = BufferUtils.createFloatBuffer(1);
                    GL11.glReadPixels(x, y, 1, 1, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, depth);
                    float value = depth.get(0);
                    System.out.println("GECKO_DEPTH_SAMPLE frame=" + frames + " value=" + value + " bits=" + Float.floatToRawIntBits(value));
                }
                try (var image = ScreenshotRecorder.takeScreenshot(MinecraftClient.getInstance().getFramebuffer())) {
                    var output = Path.of(System.getProperty("gecko.reference.output"));
                    if (frames == 40) output = output.resolveSibling("minecraft-explicit-mirror.png");
                    if (frames == 60) output = output.resolveSibling("minecraft-repeat.png");
                    if (frames == 80) output = output.resolveSibling("minecraft-unshaded.png");
                    if (frames == 100) output = output.resolveSibling("minecraft-unshaded-repeat.png");
                    if (frames == 119) output = output.resolveSibling("minecraft-wave-0-repeat.png");
                    if (frames == 120) output = output.resolveSibling("minecraft-wave-0.png");
                    if (frames == 139) output = output.resolveSibling("minecraft-wave-05-repeat.png");
                    if (frames == 140) output = output.resolveSibling("minecraft-wave-05.png");
                    if (frames == 159) output = output.resolveSibling("minecraft-wave-10-repeat.png");
                    if (frames == 160) output = output.resolveSibling("minecraft-wave-10.png");
                    if (frames == 179) output = output.resolveSibling("minecraft-wave-15-repeat.png");
                    if (frames == 180) output = output.resolveSibling("minecraft-wave-15.png");
                    if (frames == 199) output = output.resolveSibling("minecraft-trigger-0-repeat.png");
                    if (frames == 200) output = output.resolveSibling("minecraft-trigger-0.png");
                    if (frames == 219) output = output.resolveSibling("minecraft-trigger-025-repeat.png");
                    if (frames == 220) output = output.resolveSibling("minecraft-trigger-025.png");
                    if (frames == 221) output = output.resolveSibling("minecraft-trigger-025-probe-xplus.png");
                    if (frames == 222) output = output.resolveSibling("minecraft-trigger-025-probe-xminus.png");
                    if (frames == 223) output = output.resolveSibling("minecraft-trigger-025-probe-yplus.png");
                    if (frames == 224) output = output.resolveSibling("minecraft-trigger-025-probe-yminus.png");
                    if (frames == 225) output = output.resolveSibling("minecraft-trigger-025-probe-depth01.png");
                    if (frames == 226) output = output.resolveSibling("minecraft-trigger-025-probe-depth001.png");
                    if (frames == 227) output = output.resolveSibling("minecraft-trigger-025-only-quad7.png");
                    if (frames == 228) output = output.resolveSibling("minecraft-trigger-025-only-quad9.png");
                    if (frames == 229) output = output.resolveSibling("minecraft-trigger-025-only-quads7-9.png");
                    if (frames == 230) output = output.resolveSibling("minecraft-trigger-025-without-quads7-9.png");
                    if (frames == 231) output = output.resolveSibling("minecraft-trigger-025-full-after.png");
                    if (frames == 232) output = output.resolveSibling("minecraft-trigger-025-only-quads9-7.png");
                    if (frames == 233) output = output.resolveSibling("minecraft-trigger-025-only-quads7-9-less.png");
                    if (frames == 234) output = output.resolveSibling("minecraft-trigger-025-only-quads7-9-lequal.png");
                    if (frames == 235) output = output.resolveSibling("minecraft-trigger-025-full-after-depth.png");
                    if (frames == 236) output = output.resolveSibling("minecraft-trigger-025-full-less.png");
                    if (frames == 237) output = output.resolveSibling("minecraft-trigger-025-full-lequal.png");
                    if (frames == 239) output = output.resolveSibling("minecraft-trigger-05-repeat.png");
                    if (frames == 240) output = output.resolveSibling("minecraft-trigger-05.png");
                    if (frames == 259) output = output.resolveSibling("minecraft-trigger-075-repeat.png");
                    if (frames == 260) output = output.resolveSibling("minecraft-trigger-075.png");
                    if (frames == 261) output = output.resolveSibling("minecraft-wave-resume.png");
                    if (frames == 262) output = output.resolveSibling("minecraft-wave-resume-repeat.png");
                    if (frames == 263) output = output.resolveSibling("minecraft-wave-advanced.png");
                    if (frames == 264) output = output.resolveSibling("minecraft-wave-advanced-repeat.png");
                    if (frames == 265 || frames == 266) output = output.resolveSibling("minecraft-ladder-rotation" + (frames == 266 ? "-repeat" : "") + ".png");
                    if (frames == 267 || frames == 268) output = output.resolveSibling("minecraft-ladder-bone-rotation" + (frames == 268 ? "-repeat" : "") + ".png");
                    if (frames == 269 || frames == 270) output = output.resolveSibling("minecraft-ladder-per-face" + (frames == 270 ? "-repeat" : "") + ".png");
                    if (frames >= 273 && frames <= 330) {
                        int renderedFrame = frames - 1;
                        boolean triggerClip = renderedFrame >= 300;
                        int offset = renderedFrame - (triggerClip ? 300 : 270);
                        int index = offset / 10;
                        int phase = offset % 10;
                        String name = new String[] {"rotation", "bone-rotation", "per-face"}[index];
                        String sample = (triggerClip ? new String[] {"0", "025", "05", "075"} : new String[] {"0", "05", "10", "15"})[(phase - 2) / 2];
                        output = output.resolveSibling("minecraft-ladder-" + name + (triggerClip ? "-trigger-" : "-wave-") + sample + (phase % 2 == 1 ? "-repeat" : "") + ".png");
                    }
                    if (frames >= 333 && frames <= 348) {
                        int phase = (frames - 333) / 2;
                        String name = new String[] {"wave", "start", "running", "quarter", "three-quarter", "finish", "after", "resume"}[phase];
                        output = output.resolveSibling("minecraft-trigger-api-" + name + (frames % 2 == 0 ? "-repeat" : "") + ".png");
                    }
                    if (frames >= 351) {
                        String kind = frames <= 352 ? "neutral" : frames <= 354 ? "tinted" : frames <= 356 ? "translucent" : frames <= 358 ? "green-red" : frames <= 360 ? "red-green" : frames <= 362 ? "texture" : "eyes";
                        output = output.resolveSibling("minecraft-live-layer-" + kind + (frames % 2 == 0 ? "-repeat" : "") + ".png");
                    }
                    if (Files.exists(output)) throw new IllegalStateException("Capture already exists: " + output);
                    image.writeTo(output);
                } catch (Exception e) {
                    throw new RuntimeException("Reference capture failed", e);
                }
                if (matched && frames == 140) GameWaveUvProbe.capture(java.util.Objects.requireNonNull(waveUvVertices));
                if (frames == 364) MinecraftClient.getInstance().scheduleStop();
            }
        }
    }
}
