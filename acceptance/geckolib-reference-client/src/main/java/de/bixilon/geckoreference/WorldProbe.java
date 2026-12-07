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
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.geckoreference;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.gen.WorldPresets;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Opt-in integrated-server entity tracking and real-world rendering exploration. */
public final class WorldProbe {
    private static int draws, drawsAtRemoval;
    private static final java.util.LinkedHashSet<String> pendingWorldFrames = new java.util.LinkedHashSet<>();
    private static final java.util.Set<String> completedWorldFrames = new java.util.HashSet<>();
    private static int previousWorldFrameDraws;
    private static int previousBlockFrameDraws;
    private static final java.util.Map<String, CompletedBlockFrame> completedBlockFrames = new java.util.HashMap<>();
    private record CompletedBlockFrame(String pose, com.google.gson.JsonArray vertices, com.google.gson.JsonArray normals,
            com.google.gson.JsonArray packedNormals, com.google.gson.JsonObject camera, int draw) {}
    private static boolean requested, created, spawned, tracked, removalRequested, clientRemoved, finalCaptureSaved;
    private static volatile boolean remoteAligned;
    private static boolean alignedFrameSaved;
    private static boolean referenceWindowSized;
    private static boolean itemRenderRequested, itemRenderSaved, shutdownRequested;
    private static boolean blockPlaced, blockTracked, blockRemovalRequested, blockRemoved;
    private static int blockDraws, blockDrawsAtRemoval, blockTrackedTick, blockRemovedTick;
    private static int blockLastSeenDraws, blockLastDrawTick;
    private static volatile net.minecraft.util.math.BlockPos placedBlockPos;
    private static net.minecraft.block.BlockState replacedBlockState;
    private static boolean fogObserved;
    private static boolean fogEffectsObserved;
    private static volatile UUID alignedRemoteUuid;
    private static int suppressedRemoteDraws;
    private static int ticks, entityId, trackedTick, removedTick;
    private static volatile Vec3d anchor;
    private static boolean anchorRequested;
    private static UUID fixtureUuid;
    private static com.google.gson.JsonObject renderedCamera;
    private static com.google.gson.JsonObject alignedCaptureCamera;
    private static com.google.gson.JsonObject renderedFixturePose;
    private static int cameraRenderSamples;
    private static boolean placedPacketSaved, removedPacketSaved;
    private static net.minecraft.util.math.BlockPos facingBlockPos;
    private static java.util.List<net.minecraft.block.BlockState> facingStates;
    private static int facingSent, facingReceived;
    private static boolean facingFinished;
    private static net.minecraft.util.math.BlockPos visualFacingPos;
    private static final net.minecraft.util.math.Direction[] VISUAL_FACINGS = {net.minecraft.util.math.Direction.NORTH,
            net.minecraft.util.math.Direction.EAST, net.minecraft.util.math.Direction.SOUTH, net.minecraft.util.math.Direction.WEST,
            net.minecraft.util.math.Direction.UP, net.minecraft.util.math.Direction.DOWN};
    private static int visualFacingIndex, visualFacingTick, visualFacingFinishedTick;
    private static boolean visualFacingStarted, visualFacingFinished;
    private static net.minecraft.util.math.Direction lastRenderedBlockFacing;
    private static ItemClockProbe itemClock;
    private static BlockClockProbe blockClock;

    /** Called on the client handler; retain the packet once it reaches the render thread. */
    public static void recordBlockUpdate(net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket packet) {
        if (MinecraftClient.getInstance().isOnThread() && facingBlockPos != null && facingBlockPos.equals(packet.getPos()) && facingReceived < facingSent) {
            var expected = facingStates.get(facingReceived);
            if (packet.getState() != expected) throw new IllegalStateException("Unexpected facing block update");
            var buffer = new net.minecraft.network.PacketByteBuf(io.netty.buffer.Unpooled.buffer());
            try {
                packet.write(buffer);
                var bytes = new byte[buffer.readableBytes()]; buffer.readBytes(bytes);
                var output = Path.of(System.getProperty("gecko.reference.output")).resolveSibling("minecraft-facing-" + facingReceived + ".packet");
                Files.write(output, bytes, java.nio.file.StandardOpenOption.CREATE_NEW);
                var digest = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
                System.out.println("GECKO_FACING_PACKET index=" + facingReceived + " state=" + net.minecraft.block.Block.getRawIdFromState(expected) + " bytes=" + bytes.length + " sha256=" + digest);
                facingReceived++;
            } catch (Exception error) { throw new IllegalStateException("Could not retain facing block packet", error); }
            finally { buffer.release(); }
        }
        if (!Boolean.getBoolean("gecko.reference.placedBlock") || !MinecraftClient.getInstance().isOnThread()
                || placedBlockPos == null || !placedBlockPos.equals(packet.getPos())) return;
        boolean placed = packet.getState().isOf(WorldFixture.BLOCK);
        if (!placed && !packet.getState().isAir()) return;
        if (placed ? placedPacketSaved : removedPacketSaved) throw new IllegalStateException("Duplicate fixture block update");
        var buffer = new net.minecraft.network.PacketByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            packet.write(buffer);
            var bytes = new byte[buffer.readableBytes()]; buffer.readBytes(bytes);
            var name = placed ? "placed" : "removed";
            var output = Path.of(System.getProperty("gecko.reference.output")).resolveSibling("minecraft-block-" + name + ".packet");
            Files.write(output, bytes, java.nio.file.StandardOpenOption.CREATE_NEW);
            if (placed) { recordBlockPalette(); recordFabricDirect(); }
            if (placed) placedPacketSaved = true; else removedPacketSaved = true;
            var digest = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
            System.out.println("GECKO_BLOCK_PACKET kind=" + name + " state=" + net.minecraft.block.Block.getRawIdFromState(packet.getState()) + " bytes=" + bytes.length + " sha256=" + digest);
        } catch (Exception error) { throw new IllegalStateException("Could not retain fixture block packet", error); }
        finally { buffer.release(); }
    }

    /** Snapshot actual client IDs and state properties, without inferring a wire mapping. */
    private static void recordBlockPalette() throws java.io.IOException {
        var registry = net.minecraft.registry.Registries.BLOCK;
        var rows = new com.google.gson.JsonArray();
        for (var block : registry) {
            var id = registry.getId(block);
            var row = new com.google.gson.JsonObject();
            row.addProperty("id", id.toString());
            row.addProperty("rawId", registry.getRawId(block));
            var propertyValues = new com.google.gson.JsonObject();
            block.getStateManager().getProperties().stream().sorted(java.util.Comparator.comparing(net.minecraft.state.property.Property::getName)).forEach(property -> {
                var values = new com.google.gson.JsonArray();
                property.getValues().forEach(value -> values.add(value.toString()));
                propertyValues.add(property.getName(), values);
            });
            row.add("propertyValues", propertyValues);
            var states = new com.google.gson.JsonArray();
            for (var state : block.getStateManager().getStates()) {
                var stateRow = new com.google.gson.JsonObject();
                stateRow.addProperty("rawId", net.minecraft.block.Block.getRawIdFromState(state));
                var properties = new com.google.gson.JsonObject();
                state.getEntries().forEach((property, value) -> properties.addProperty(property.getName(), value.toString()));
                stateRow.add("properties", properties);
                states.add(stateRow);
            }
            row.add("states", states);
            rows.add(row);
        }
        var output = Path.of(System.getProperty("gecko.reference.output")).resolveSibling("minecraft-block-palette.json");
        Files.writeString(output, rows.toString(), java.nio.file.StandardOpenOption.CREATE_NEW);
        System.out.println("GECKO_BLOCK_PALETTE blocks=" + rows.size());
    }

    /** Serialize Fabric's active registry map using its own direct packet handler. */
    private static void recordFabricDirect() throws Exception {
        var definitions = Path.of(System.getProperty("gecko.reference.output")).resolveSibling("minecraft-world-entity-types.json");
        if (!Files.exists(definitions)) {
            var server = MinecraftClient.getInstance().getServer();
            if (server == null) throw new IllegalStateException("Entity definition server is unavailable");
            server.executeSync(() -> {
                try { recordEntityDefinitions(server.getOverworld()); }
                catch (java.io.IOException error) { throw new IllegalStateException("Could not record entity definitions", error); }
            });
        }
        var registryMap = net.fabricmc.fabric.impl.registry.sync.RegistrySyncManager.createAndPopulateRegistryMap();
        if (registryMap == null || registryMap.isEmpty()) throw new IllegalStateException("Fabric registry map is empty");
        var json = new com.google.gson.JsonObject();
        registryMap.forEach((registry, entries) -> {
            var values = new com.google.gson.JsonObject();
            entries.object2IntEntrySet().forEach(entry -> values.addProperty(entry.getKey().toString(), entry.getIntValue()));
            json.add(registry.toString(), values);
        });
        var fragments = new java.util.ArrayList<byte[]>();
        new net.fabricmc.fabric.impl.registry.sync.packet.DirectRegistryPacketHandler().sendPacket(packet -> {
            var buffer = new net.minecraft.network.PacketByteBuf(io.netty.buffer.Unpooled.buffer());
            try {
                packet.write(buffer);
                var channel = buffer.readIdentifier();
                if (!channel.toString().equals("fabric:registry/sync/direct")) throw new IllegalStateException("Unexpected registry channel " + channel);
                var bytes = new byte[buffer.readableBytes()]; buffer.readBytes(bytes); fragments.add(bytes);
            } finally { buffer.release(); }
        }, registryMap);
        if (fragments.size() < 2 || fragments.get(fragments.size() - 1).length != 0) throw new IllegalStateException("Fabric direct terminator missing");
        var combined = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < fragments.size() - 1; i++) {
            if (fragments.get(i).length == 0) throw new IllegalStateException("Empty Fabric registry fragment");
            combined.write(fragments.get(i));
        }
        var bytes = combined.toByteArray();
        var base = Path.of(System.getProperty("gecko.reference.output"));
        Files.write(base.resolveSibling("minecraft-fabric-direct.packet"), bytes, java.nio.file.StandardOpenOption.CREATE_NEW);
        Files.writeString(base.resolveSibling("minecraft-fabric-registries.json"), json.toString(), java.nio.file.StandardOpenOption.CREATE_NEW);
        var digest = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        System.out.println("GECKO_FABRIC_DIRECT fragments=" + fragments.size() + " bytes=" + bytes.length + " sha256=" + digest + " registries=" + json.size());
    }

    static void init() {
        EntityRendererRegistry.register(WorldFixture.TYPE, WorldRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry.register(WorldFixture.BLOCK_ENTITY, context -> new PlacedBlockRenderer());
        net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register((context, tickDelta) -> {
            if (!itemRenderRequested || itemRenderSaved) return;
            if (itemClock == null) throw new IllegalStateException("Item renderer probe was not initialized");
            itemClock.render(context);
            if (blockClock == null) throw new IllegalStateException("Block renderer probe was not initialized");
            blockClock.render(context, tickDelta);
            itemRenderSaved = true;
        });
        WorldRenderEvents.END.register(context -> {
            if (fogObserved && !fogEffectsObserved) observeEffectFog(context);
            if (!remoteAligned) return;
            var eye = context.camera().getPos();
            var sample = new com.google.gson.JsonObject();
            var position = new com.google.gson.JsonObject();
            position.addProperty("x", eye.x); position.addProperty("y", eye.y); position.addProperty("z", eye.z);
            sample.add("eye", position);
            var projection = new com.google.gson.JsonArray();
            for (int row = 0; row < 4; row++) for (int column = 0; column < 4; column++)
                projection.add(context.projectionMatrix().get(column, row));
            sample.add("projectionRowMajor", projection);
            var framebuffer = MinecraftClient.getInstance().getFramebuffer();
            sample.addProperty("width", framebuffer.textureWidth);
            sample.addProperty("height", framebuffer.textureHeight);
            sample.addProperty("tickDelta", context.tickDelta());
            sample.addProperty("renderSequence", ++cameraRenderSamples);
            if (renderedFixturePose != null) sample.add("fixturePose", renderedFixturePose.deepCopy());
            sample.addProperty("blockDraw", blockDraws);
            renderedCamera = sample;
        });
        ClientTickEvents.END_CLIENT_TICK.register(WorldProbe::tick);
    }

    private static void observeEffectFog(net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext context) {
        var client = MinecraftClient.getInstance();
        var player = client.player;
        if (player == null || player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.BLINDNESS)
                || player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.DARKNESS))
            throw new IllegalStateException("Expected an unmodified player for fog effect controls");
        var initialShape = com.mojang.blaze3d.systems.RenderSystem.getShaderFogShape();
        float initialStart = com.mojang.blaze3d.systems.RenderSystem.getShaderFogStart();
        float initialEnd = com.mojang.blaze3d.systems.RenderSystem.getShaderFogEnd();
        try {
            for (float distance : new float[]{32f, 64f, 192f, 1024f}) {
                net.minecraft.client.render.BackgroundRenderer.applyFog(context.camera(), net.minecraft.client.render.BackgroundRenderer.FogType.FOG_TERRAIN,
                        distance, false, context.tickDelta());
                System.out.println("GECKO_WORLD_FOG_DISTANCE distance=" + distance
                        + " shape=" + com.mojang.blaze3d.systems.RenderSystem.getShaderFogShape().getId()
                        + " start=" + com.mojang.blaze3d.systems.RenderSystem.getShaderFogStart()
                        + " end=" + com.mojang.blaze3d.systems.RenderSystem.getShaderFogEnd());
            }
            for (var effect : new net.minecraft.entity.effect.StatusEffect[]{net.minecraft.entity.effect.StatusEffects.BLINDNESS, net.minecraft.entity.effect.StatusEffects.DARKNESS}) {
                player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(effect, 200));
                try {
                    net.minecraft.client.render.BackgroundRenderer.applyFog(context.camera(), net.minecraft.client.render.BackgroundRenderer.FogType.FOG_TERRAIN,
                            initialEnd, false, context.tickDelta());
                    System.out.println("GECKO_WORLD_FOG_EFFECT effect=" + (effect == net.minecraft.entity.effect.StatusEffects.BLINDNESS ? "blindness" : "darkness")
                            + " shape=" + com.mojang.blaze3d.systems.RenderSystem.getShaderFogShape().getId()
                            + " start=" + com.mojang.blaze3d.systems.RenderSystem.getShaderFogStart()
                            + " end=" + com.mojang.blaze3d.systems.RenderSystem.getShaderFogEnd());
                } finally {
                    player.removeStatusEffect(effect);
                }
            }
            fogEffectsObserved = true;
        } finally {
            com.mojang.blaze3d.systems.RenderSystem.setShaderFogShape(initialShape);
            com.mojang.blaze3d.systems.RenderSystem.setShaderFogStart(initialStart);
            com.mojang.blaze3d.systems.RenderSystem.setShaderFogEnd(initialEnd);
        }
    }

    public static boolean suppressRemoteAvatar(net.minecraft.entity.Entity entity) {
        var remote = alignedRemoteUuid;
        if (remote == null || !remote.equals(entity.getUuid())) return false;
        suppressedRemoteDraws++;
        return true;
    }

    /** Observations for this disposable acceptance run; no production registry fallback. */
    private static void recordEntityDefinitions(net.minecraft.server.world.ServerWorld world) throws java.io.IOException {
        var rows = new com.google.gson.JsonArray();
        var registry = net.minecraft.registry.Registries.ENTITY_TYPE;
        for (var id : registry.getIds().stream().sorted(java.util.Comparator.comparing(Identifier::toString)).toList()) {
            if (!id.getNamespace().equals("gecko_reference") && !id.getNamespace().equals("geckolib")) continue;
            var type = registry.get(id);
            var entity = type.create(world);
            if (entity == null) throw new IllegalStateException("Could not instantiate fixture registry type " + id);
            var row = new com.google.gson.JsonObject();
            row.addProperty("id", id.toString());
            row.addProperty("width", type.getWidth());
            row.addProperty("height", type.getHeight());
            row.addProperty("kind", entity instanceof net.minecraft.entity.LivingEntity ? "LIVING" : "ENTITY");
            rows.add(row);
        }
        if (rows.size() == 0 || rows.size() > 32) throw new IllegalStateException("Unexpected fixture registry size " + rows.size());
        var output = Path.of(System.getProperty("gecko.reference.output")).resolveSibling("minecraft-world-entity-types.json");
        Files.writeString(output, rows.toString(), java.nio.file.StandardOpenOption.CREATE_NEW);
        System.out.println("GECKO_WORLD_ENTITY_TYPES count=" + rows.size());
        recordCommandArguments();
    }

    private static void recordCommandArguments() throws java.io.IOException {
        var registry = net.minecraft.registry.Registries.COMMAND_ARGUMENT_TYPE;
        var rows = new com.google.gson.JsonArray();
        for (var serializer : registry) {
            var row = new com.google.gson.JsonObject();
            row.addProperty("id", registry.getId(serializer).toString());
            row.addProperty("rawId", registry.getRawId(serializer));
            row.addProperty("class", serializer.getClass().getName());
            rows.add(row);
        }
        var bytes = rows.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Files.write(Path.of(System.getProperty("gecko.reference.output")).resolveSibling("minecraft-command-arguments.json"), bytes, java.nio.file.StandardOpenOption.CREATE_NEW);
        try {
            var digest = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
            System.out.println("GECKO_COMMAND_ARGUMENTS count=" + rows.size() + " sha256=" + digest);
        } catch (java.security.NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }

    private static void tick(MinecraftClient client) {
        if (Boolean.getBoolean("gecko.reference.alignRemote") && !referenceWindowSized) {
            client.getWindow().setWindowedSize(900, 500);
            referenceWindowSized = true;
        }
        if (!requested && client.currentScreen instanceof TitleScreen && client.getOverlay() == null) {
            requested = true;
            System.out.println("GECKO_WORLD_CREATE_REQUESTED");
            CreateWorldScreen.create(client, client.currentScreen);
        }
        if (requested && !created && client.currentScreen instanceof CreateWorldScreen screen && client.getOverlay() == null) {
            var button = screen.children().stream().filter(ButtonWidget.class::isInstance).map(ButtonWidget.class::cast)
                    .filter(b -> b.active && b.getMessage().getString().equals(Text.translatable("selectWorld.create").getString())).findFirst();
            if (button.isPresent()) {
                var creator = screen.getWorldCreator();
                creator.setWorldName("Gecko acceptance disposable");
                creator.setSeed("123456");
                creator.setGameMode(WorldCreator.Mode.CREATIVE);
                creator.setGenerateStructures(false);
                creator.getNormalWorldTypes().stream().filter(t -> t.preset().matchesKey(WorldPresets.FLAT)).findFirst().ifPresent(creator::setWorldType);
                created = true;
                System.out.println("GECKO_WORLD_CREATE_STARTED");
                button.get().onPress();
            }
        }
        if (!created || client.world == null || client.player == null || client.currentScreen != null || client.getOverlay() != null) return;
        client.options.hudHidden = true;
        // Flight stabilizes the disposable observer; keep its configured FOV
        // independent of Minecraft's flight-speed FOV effect.
        client.options.getFovEffectScale().setValue(0.0);
        if (anchor == null && !anchorRequested) {
            anchorRequested = true;
            var current = client.player.getPos();
            var server = client.getServer();
            if (server == null) throw new IllegalStateException("Integrated server is unavailable");
            var hostUuid = client.player.getUuid();
            server.executeSync(() -> {
                var world = server.getOverworld();
                int x = net.minecraft.util.math.MathHelper.floor(current.x);
                int z = net.minecraft.util.math.MathHelper.floor(current.z);
                int surface = world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, x, z);
                if (surface <= world.getBottomY() || surface >= world.getTopY())
                    throw new IllegalStateException("Fixture anchor surface is not loaded");
                var resolvedAnchor = new Vec3d(current.x, surface, current.z);
                var host = server.getPlayerManager().getPlayer(hostUuid);
                if (host == null) throw new IllegalStateException("Reference player is missing");
                host.getAbilities().allowFlying = true;
                host.getAbilities().flying = true;
                host.sendAbilitiesUpdate();
                host.teleport(world, resolvedAnchor.x, resolvedAnchor.y, resolvedAnchor.z, 0.0f, 12.0f);
                host.setVelocity(0, 0, 0);
                anchor = resolvedAnchor;
                System.out.println("GECKO_WORLD_ANCHOR x=" + anchor.x + " y=" + anchor.y + " z=" + anchor.z + " flying=true");
            });
        }
        if (anchor == null) return;
        client.player.setYaw(0); client.player.prevYaw = 0;
        client.player.setPitch(12); client.player.prevPitch = 12;
        client.player.setVelocity(0, 0, 0);
        client.player.setPosition(anchor);
        ticks++;
        if (ticks == 40) {
            var fixtureServer = client.getServer();
            if (fixtureServer == null) throw new IllegalStateException("Integrated server is unavailable");
            fixtureServer.executeSync(() -> {
                var world = fixtureServer.getOverworld();
                world.getGameRules().get(net.minecraft.world.GameRules.DO_MOB_SPAWNING).set(false, fixtureServer);
                var nearby = world.getEntitiesByClass(net.minecraft.entity.LivingEntity.class,
                        new net.minecraft.util.math.Box(net.minecraft.util.math.BlockPos.ofFloored(anchor)).expand(128),
                        entity -> !(entity instanceof net.minecraft.entity.player.PlayerEntity));
                nearby.forEach(net.minecraft.entity.Entity::discard);
                System.out.println("GECKO_REFERENCE_INITIAL_CLEAR_MOBS count=" + nearby.size());
            });
            int fixedTime = Integer.getInteger("gecko.reference.fixedTime", -1);
            String fixedWeather = System.getProperty("gecko.reference.fixedWeather", "clear");
            if (!fixedWeather.equals("clear") && !fixedWeather.equals("rain") && !fixedWeather.equals("thunder")) throw new IllegalArgumentException("Invalid fixed weather");
            if (fixedTime >= 0) {
                if (fixedTime >= 24000) throw new IllegalArgumentException("Invalid fixed time");
                var server = client.getServer();
                if (server == null) throw new IllegalStateException("Integrated server is unavailable");
                server.executeSync(() -> {
                    var world = server.getOverworld();
                    world.getGameRules().get(net.minecraft.world.GameRules.DO_DAYLIGHT_CYCLE).set(false, server);
                    world.getGameRules().get(net.minecraft.world.GameRules.DO_WEATHER_CYCLE).set(false, server);
                    world.setTimeOfDay(fixedTime);
                    boolean rain = !fixedWeather.equals("clear");
                    boolean thunder = fixedWeather.equals("thunder");
                    world.setWeather(rain ? 0 : 12000, rain ? 12000 : 0, rain, thunder);
                    System.out.println("GECKO_WORLD_FIXED_ENV time=" + fixedTime + " rain=" + rain + " thunder=" + thunder);
                });
            }
            int port = Integer.getInteger("gecko.reference.loopbackPort", 0);
            if (port < 0 || port > 65535) throw new IllegalArgumentException("Invalid loopback port");
            if (port != 0) {
                var server = client.getServer();
                if (server == null) throw new IllegalStateException("Integrated server is unavailable");
                server.executeSync(() -> {
                    try {
                        if (Boolean.getBoolean("gecko.reference.offlineLoopback")) {
                            server.setOnlineMode(false);
                            recordEntityDefinitions(server.getOverworld());
                        }
                        server.getNetworkIo().bind(java.net.InetAddress.getByName("127.0.0.1"), port);
                        System.out.println("GECKO_WORLD_LOOPBACK_READY port=" + port + " online=" + server.isOnlineMode());
                    } catch (java.io.IOException error) {
                        throw new IllegalStateException("Could not bind fixture loopback server", error);
                    }
                });
            }
        }
        int spawnTick = Integer.getInteger("gecko.reference.spawnTick", 60);
        if (spawnTick < 60 || spawnTick > 600) throw new IllegalArgumentException("Invalid fixture spawn tick");
        if (!spawned && ticks >= spawnTick) {
            requestWorldFrame("minecraft-world-empty.png");
            if (!completedWorldFrames.contains("minecraft-world-empty.png")) return;
            var server = client.getServer();
            if (server == null) throw new IllegalStateException("Integrated server is unavailable");
            server.executeSync(() -> {
                var world = server.getOverworld();
                var fixture = new WorldFixture.FixtureEntity(WorldFixture.TYPE, world);
                fixture.setNoGravity(true);
                int fixtureYaw = Integer.getInteger("gecko.reference.entityYaw", 180);
                if (fixtureYaw != 0 && fixtureYaw != 90 && fixtureYaw != 180 && fixtureYaw != 270) throw new IllegalArgumentException("Invalid fixture yaw");
                fixture.refreshPositionAndAngles(anchor.x, anchor.y, anchor.z + 2, fixtureYaw, 0);
                if (!world.spawnEntity(fixture)) throw new IllegalStateException("Server rejected fixture spawn");
                entityId = fixture.getId();
                fixtureUuid = fixture.getUuid();
                System.out.println("GECKO_WORLD_SERVER_SPAWN id=" + entityId + " uuid=" + fixtureUuid);

            });
            spawned = true;
        }
        if (spawned && !tracked && client.world.getEntityById(entityId) instanceof WorldFixture.FixtureEntity entity) {
            if (!entity.getUuid().equals(fixtureUuid)) throw new IllegalStateException("Client tracked the wrong fixture");
            tracked = true;
            trackedTick = ticks;
            System.out.println("GECKO_WORLD_CLIENT_TRACKED id=" + entityId + " uuid=" + fixtureUuid + " tick=" + ticks);
            var server = client.getServer();
            if (server == null) throw new IllegalStateException("Integrated server disappeared");
            server.executeSync(() -> {
                var fixture = server.getOverworld().getEntity(fixtureUuid);
                if (!(fixture instanceof WorldFixture.FixtureEntity)) throw new IllegalStateException("Server fixture disappeared");
                var first = new net.minecraft.network.PacketByteBuf(io.netty.buffer.Unpooled.buffer());
                var second = new net.minecraft.network.PacketByteBuf(io.netty.buffer.Unpooled.buffer());
                try {
                    fixture.createSpawnPacket().write(first);
                    fixture.createSpawnPacket().write(second);
                    if (!first.equals(second)) throw new IllegalStateException("Repeated spawn packets differ without a state change");
                    System.out.println("GECKO_WORLD_SPAWN_REPEAT id=" + entityId + " uuid=" + fixtureUuid);
                } finally {
                    first.release();
                    second.release();
                }
            });
        }
        if (tracked && !remoteAligned && Boolean.getBoolean("gecko.reference.alignRemote")) {
            var server = client.getServer();
            if (server == null || !Boolean.getBoolean("gecko.reference.offlineLoopback"))
                throw new IllegalStateException("Remote alignment requires the disposable offline server");
            var hostUuid = client.player.getUuid();
            server.executeSync(() -> {
                if (remoteAligned) return;
                var players = server.getPlayerManager().getPlayerList();
                var remote = players.stream().filter(player -> !player.getUuid().equals(hostUuid)).findFirst().orElse(null);
                if (remote == null) return;
                var host = server.getPlayerManager().getPlayer(hostUuid);
                if (host == null) throw new IllegalStateException("Reference player is missing");
                // The two cameras share one position. Hide their avatars and
                // disable mutual collision so neither obstructs or moves the
                // other during this disposable comparison.
                var scoreboard = server.getScoreboard();
                var team = scoreboard.addTeam("gecko_acceptance");
                team.setCollisionRule(net.minecraft.scoreboard.AbstractTeam.CollisionRule.NEVER);
                team.setShowFriendlyInvisibles(false);
                scoreboard.addScoreHolderToTeam(host.getGameProfile().getName(), team);
                scoreboard.addScoreHolderToTeam(remote.getGameProfile().getName(), team);
                host.setInvisible(true);
                remote.setInvisible(true);
                remote.getAbilities().allowFlying = true;
                remote.getAbilities().flying = true;
                remote.sendAbilitiesUpdate();
                remote.teleport(server.getOverworld(), anchor.x, anchor.y, anchor.z, 0.0f, 12.0f);
                remote.setVelocity(0, 0, 0);
                alignedRemoteUuid = remote.getUuid();
                remoteAligned = true;
                System.out.println("GECKO_WORLD_REMOTE_ALIGNED uuid=" + remote.getUuid());
            });
        }
        if (remoteAligned && !alignedFrameSaved && renderedCamera != null) {
            requestWorldFrame("minecraft-world-aligned.png");
            if (!completedWorldFrames.contains("minecraft-world-aligned.png")) return;
            if (alignedCaptureCamera == null) throw new IllegalStateException("Aligned frame camera was not retained");
            var pose = new com.google.gson.JsonObject();
            pose.addProperty("x", client.player.getX());
            pose.addProperty("y", client.player.getY());
            pose.addProperty("z", client.player.getZ());
            pose.addProperty("yaw", client.player.getYaw());
            pose.addProperty("pitch", client.player.getPitch());
            pose.addProperty("eyeHeight", client.player.getEyeHeight(client.player.getPose()));
            pose.addProperty("fovDegrees", client.options.getFov().getValue());
            pose.add("renderCamera", alignedCaptureCamera);
            try {
                var output = Path.of(System.getProperty("gecko.reference.output")).resolveSibling("minecraft-world-camera.json");
                Files.writeString(output, pose.toString(), java.nio.file.StandardOpenOption.CREATE_NEW);
            } catch (java.io.IOException error) {
                throw new IllegalStateException("Could not retain reference camera pose", error);
            }
            alignedFrameSaved = true;
            System.out.println("GECKO_WORLD_REFERENCE_CAMERA_CAPTURED");
        }
        if (remoteAligned && alignedFrameSaved && !removalRequested &&
                Files.isRegularFile(Path.of(System.getProperty("gecko.reference.output")).resolveSibling("entity-phase-target.json"))) {
            requestWorldFrame("minecraft-world-entity-phase-matched.png");
        }
        if (tracked && !removalRequested && ticks == trackedTick + 20) requestWorldFrame("minecraft-world-wave-early.png");
        if (tracked && !removalRequested && ticks == trackedTick + 40) requestWorldFrame("minecraft-world-wave-late.png");
        int holdTicks = Integer.getInteger("gecko.reference.holdTicks", 60);
        if (holdTicks < 60 || holdTicks > 3000) throw new IllegalArgumentException("Invalid fixture hold duration");
        if (tracked && !removalRequested && ticks >= trackedTick + holdTicks) {
            requestWorldFrame("minecraft-world-entity.png");
            if (!completedWorldFrames.contains("minecraft-world-entity.png")) return;
            if (draws == 0) throw new IllegalStateException("World entity renderer did not draw");
            var server = client.getServer();
            if (server == null) throw new IllegalStateException("Integrated server disappeared");
            server.executeSync(() -> {
                var fixture = server.getOverworld().getEntity(fixtureUuid);
                if (!(fixture instanceof WorldFixture.FixtureEntity)) throw new IllegalStateException("Server fixture disappeared before removal");
                fixture.discard();
                System.out.println("GECKO_WORLD_SERVER_REMOVE id=" + entityId + " uuid=" + fixtureUuid);
            });
            removalRequested = true;
        }
        if (removalRequested && !clientRemoved && client.world.getEntityById(entityId) == null) {
            clientRemoved = true;
            removedTick = ticks;
            drawsAtRemoval = draws;
            System.out.println("GECKO_WORLD_CLIENT_REMOVED id=" + entityId + " uuid=" + fixtureUuid + " draws=" + drawsAtRemoval + " tick=" + ticks);
        }
        int postRemovalTicks = Integer.getInteger("gecko.reference.postRemovalTicks", 10);
        if (postRemovalTicks < 10 || postRemovalTicks > 400) throw new IllegalArgumentException("Invalid post-removal duration");
        if (clientRemoved && !finalCaptureSaved && ticks >= removedTick + postRemovalTicks) {
            requestWorldFrame("minecraft-world-removed.png");
            if (!completedWorldFrames.contains("minecraft-world-removed.png")) return;
            if (Boolean.getBoolean("gecko.reference.alignRemote")) {
                if (suppressedRemoteDraws < 1) throw new IllegalStateException("Remote avatar suppression was not exercised");
                System.out.println("GECKO_WORLD_REMOTE_HIDDEN draws=" + suppressedRemoteDraws);
            }
            finalCaptureSaved = true;
        }
        if (clientRemoved && finalCaptureSaved && !shutdownRequested) {
            if (Boolean.getBoolean("gecko.reference.placedBlock") && !blockRemoved) {
                observePlacedBlock(client);
                return;
            }
            if (Boolean.getBoolean("gecko.reference.placedBlock") && !System.getProperty("gecko.reference.blockBarrier", "").isEmpty() && !visualFacingFinished) {
                observeVisualFacings(client);
                return;
            }
            if (Boolean.getBoolean("gecko.reference.placedBlock") && !facingFinished) {
                // Allow the ladder's final air update to flush before a new
                // block in the same section is used for single-packet capture.
                if (visualFacingFinished && ticks < visualFacingFinishedTick + 10) return;
                observeFacingPackets(client);
                return;
            }
            if (Boolean.getBoolean("gecko.reference.itemRender") && !itemRenderRequested) {
                client.options.hudHidden = false;
                itemRenderRequested = true;
                return;
            }
            if (itemRenderRequested && !itemRenderSaved) { client.options.hudHidden = false; return; }
            System.out.println("GECKO_WORLD_CAPTURE draws=" + draws + " removedDraws=" + drawsAtRemoval + " ticks=" + ticks + " dimension=" + client.world.getRegistryKey().getValue());
            if (draws != drawsAtRemoval) throw new IllegalStateException("World entity rendered after removal");
            shutdownRequested = true;
            client.scheduleStop();
        }
    }

    private static void observeFacingPackets(MinecraftClient client) {
        var server = client.getServer();
        if (server == null) throw new IllegalStateException("Facing probe server is unavailable");
        if (facingStates == null && (ticks < blockRemovedTick + blockHoldTicks() || !blockBarrier("release-block-removed", blockRemovedTick))) return;
        if (facingStates == null) {
            facingBlockPos = net.minecraft.util.math.BlockPos.ofFloored(anchor.x + 2, anchor.y, anchor.z + 4);
            facingStates = new java.util.ArrayList<>();
            for (String name : new String[]{"gecko_habitat", "fertilizer"}) {
                var id = new Identifier("geckolib", name);
                var block = net.minecraft.registry.Registries.BLOCK.get(id);
                if (!id.equals(net.minecraft.registry.Registries.BLOCK.getId(block))) throw new IllegalStateException("Missing GeckoLib block " + id);
                facingStates.addAll(block.getStateManager().getStates());
            }
            if (facingStates.size() != 12 || !client.world.getBlockState(facingBlockPos).isAir()) throw new IllegalStateException("Invalid facing fixture");
            System.out.println("GECKO_FACING_BEGIN pos=" + facingBlockPos.toShortString().replace(" ", ""));
        }
        if (facingSent != facingReceived) return;
        if (facingSent == facingStates.size()) {
            server.executeSync(() -> server.getOverworld().setBlockState(facingBlockPos, net.minecraft.block.Blocks.AIR.getDefaultState(), 3));
            facingFinished = true;
            System.out.println("GECKO_FACING_FINISH count=" + facingReceived);
            return;
        }
        var state = facingStates.get(facingSent++);
        server.executeSync(() -> {
            if (!server.getOverworld().setBlockState(facingBlockPos, state, 3)) throw new IllegalStateException("Facing placement failed");
        });
    }

    private static void observePlacedBlock(MinecraftClient client) {
        var server = client.getServer();
        if (server == null) throw new IllegalStateException("Block probe server is unavailable");
        if (!blockPlaced) {
            placedBlockPos = net.minecraft.util.math.BlockPos.ofFloored(anchor.x, anchor.y, anchor.z + 4);
            server.executeSync(() -> {
                var world = server.getOverworld();
                world.getGameRules().get(net.minecraft.world.GameRules.DO_MOB_SPAWNING).set(false, server);
                var nearby = world.getEntitiesByClass(net.minecraft.entity.LivingEntity.class,
                        new net.minecraft.util.math.Box(placedBlockPos).expand(128), entity -> !(entity instanceof net.minecraft.entity.player.PlayerEntity));
                nearby.forEach(net.minecraft.entity.Entity::discard);
                System.out.println("GECKO_REFERENCE_CLEAR_MOBS count=" + nearby.size());
                if (alignedRemoteUuid != null) {
                    var remote = server.getPlayerManager().getPlayer(alignedRemoteUuid);
                    if (remote == null) throw new IllegalStateException("Aligned remote player is missing");
                    remote.teleport(world, anchor.x, anchor.y, anchor.z, 0.0f, 12.0f);
                    remote.setVelocity(0, 0, 0);
                    System.out.println("GECKO_REFERENCE_BLOCK_REMOTE_REALIGNED uuid=" + alignedRemoteUuid);
                }
                replacedBlockState = world.getBlockState(placedBlockPos);
                if (!replacedBlockState.isAir()) throw new IllegalStateException("Block probe target was not empty");
                if (!world.setBlockState(placedBlockPos, WorldFixture.BLOCK.getDefaultState(), 3)) throw new IllegalStateException("Block probe placement failed");
                System.out.println("GECKO_PLACED_BLOCK_SERVER_PLACE pos=" + placedBlockPos.toShortString().replace(" ", ""));
            });
            blockPlaced = true;
            return;
        }
        if (!blockTracked && client.world.getBlockEntity(placedBlockPos) instanceof WorldFixture.FixtureBlockEntity) {
            blockTracked = true;
            blockTrackedTick = ticks;
            System.out.println("GECKO_PLACED_BLOCK_CLIENT_TRACK tick=" + ticks);
        }
        if (blockTracked && !blockRemovalRequested && ticks >= blockTrackedTick + blockHoldTicks() && blockDraws >= 10 && blockBarrier("release-block-present", blockTrackedTick)) {
            requestWorldFrame("minecraft-world-block.png");
            var captured = completedBlockFrames.get("minecraft-world-block.png");
            if (captured == null) return;
            System.out.println("GECKO_REFERENCE_PLACED_POSE " + captured.pose());
            System.out.println("GECKO_REFERENCE_PLACED_NORMALS draw=" + captured.draw() + " values=" + captured.normals() + " packed=" + captured.packedNormals());
            System.out.println("GECKO_REFERENCE_PLACED_VERTICES draw=" + captured.draw() + " values=" + captured.vertices());
            server.executeSync(() -> {
                if (!server.getOverworld().setBlockState(placedBlockPos, replacedBlockState, 3)) throw new IllegalStateException("Block probe removal failed");
                System.out.println("GECKO_PLACED_BLOCK_SERVER_REMOVE");
            });
            blockRemovalRequested = true;
        }
        if (blockRemovalRequested && blockRemovedTick == 0 && !(client.world.getBlockEntity(placedBlockPos) instanceof WorldFixture.FixtureBlockEntity)) {
            blockRemovedTick = ticks;
            blockDrawsAtRemoval = blockDraws;
            blockLastSeenDraws = blockDraws;
            blockLastDrawTick = ticks;
            System.out.println("GECKO_PLACED_BLOCK_CLIENT_REMOVE tick=" + ticks + " draws=" + blockDraws);
        }
        if (blockRemovedTick != 0 && blockDraws != blockLastSeenDraws) {
            blockLastSeenDraws = blockDraws;
            blockLastDrawTick = ticks;
        }
        if (blockRemovedTick != 0 && ticks > blockRemovedTick + 100) throw new IllegalStateException("Block renderer did not retire after removal");
        if (blockRemovedTick != 0 && ticks >= blockLastDrawTick + 10) {
            requestWorldFrame("minecraft-world-block-removed.png");
            if (!completedWorldFrames.contains("minecraft-world-block-removed.png")) return;
            System.out.println("GECKO_PLACED_BLOCK_FINISH draws=" + blockDraws + " lateDraws=" + (blockDraws - blockDrawsAtRemoval) + " quietTicks=" + (ticks - blockLastDrawTick) + " tick=" + ticks);
            blockRemoved = true;
        }
    }

    private static void observeVisualFacings(MinecraftClient client) {
        var server = client.getServer();
        if (server == null || alignedRemoteUuid == null) throw new IllegalStateException("Facing visual probe needs the aligned loopback client");
        if (visualFacingPos == null) {
            if (!blockBarrier("release-block-removed", blockRemovedTick)) return;
            visualFacingPos = net.minecraft.util.math.BlockPos.ofFloored(anchor.x, anchor.y + 1, anchor.z + 4);
            var hostUuid = client.player.getUuid();
            server.executeSync(() -> {
                var world = server.getOverworld();
                if (!world.getBlockState(visualFacingPos).isAir()) throw new IllegalStateException("Facing visual target was not empty");
                var host = server.getPlayerManager().getPlayer(hostUuid);
                var remote = server.getPlayerManager().getPlayer(alignedRemoteUuid);
                if (host == null || remote == null) throw new IllegalStateException("Facing visual players unavailable");
                host.teleport(world, anchor.x, anchor.y, anchor.z, 0f, 12f);
                remote.teleport(world, anchor.x, anchor.y, anchor.z, 0f, 12f);
                host.setVelocity(0, 0, 0); remote.setVelocity(0, 0, 0);
                System.out.println("GECKO_REFERENCE_VISUAL_FACING_BEGIN pos=" + visualFacingPos.toShortString().replace(" ", ""));
            });
        }
        if (visualFacingIndex == VISUAL_FACINGS.length) {
            server.executeSync(() -> server.getOverworld().setBlockState(visualFacingPos, net.minecraft.block.Blocks.AIR.getDefaultState(), 3));
            System.out.println("GECKO_REFERENCE_VISUAL_FACING_FINISH count=" + visualFacingIndex);
            visualFacingFinishedTick = ticks;
            visualFacingFinished = true;
            return;
        }
        var direction = VISUAL_FACINGS[visualFacingIndex];
        var name = direction.asString();
        if (!visualFacingStarted) {
            lastRenderedBlockFacing = null;
            server.executeSync(() -> {
                var state = WorldFixture.BLOCK.getDefaultState().with(WorldFixture.FixtureBlock.FACING, direction);
                if (!server.getOverworld().setBlockState(visualFacingPos, state, 3)) throw new IllegalStateException("Facing visual update failed: " + name);
                System.out.println("GECKO_REFERENCE_VISUAL_FACING_SET facing=" + name);
            });
            visualFacingTick = ticks;
            visualFacingStarted = true;
            return;
        }
        var state = client.world.getBlockState(visualFacingPos);
        if (state.getBlock() != WorldFixture.BLOCK || state.get(WorldFixture.FixtureBlock.FACING) != direction || lastRenderedBlockFacing != direction) return;
        var marker = "release-facing-" + name;
        if (!blockBarrier(marker, visualFacingTick)) return;
        String imageName = "minecraft-facing-view-" + name + ".png";
        requestWorldFrame(imageName);
        var captured = completedBlockFrames.get(imageName);
        if (captured == null) return;
        System.out.println("GECKO_REFERENCE_VISUAL_FACING_CAPTURE facing=" + name + " camera=" + captured.camera() + " pose=" + captured.pose());
        visualFacingIndex++;
        visualFacingStarted = false;
    }

    private static int blockHoldTicks() {
        int value = Integer.getInteger("gecko.reference.blockHoldTicks", 20);
        if (value < 20 || value > 400) throw new IllegalArgumentException("Invalid block hold duration");
        return value;
    }

    private static boolean blockBarrier(String marker, int startedTick) {
        var directory = System.getProperty("gecko.reference.blockBarrier", "");
        if (directory.isEmpty()) return true;
        if (Files.isRegularFile(Path.of(directory).resolve(marker))) return true;
        if (ticks - startedTick > 1200) throw new IllegalStateException("Block capture barrier timed out: " + marker);
        return false;
    }

    private static String lastPlacedPose;
    private static com.google.gson.JsonArray lastPlacedVertices;
    private static com.google.gson.JsonArray lastPlacedNormals;
    private static com.google.gson.JsonArray lastPlacedPackedNormals;
    private static int lastPlacedNormalDraw;
    private static boolean placedPhaseReady(String marker) {
        var directory = System.getProperty("gecko.reference.blockBarrier", "");
        if (directory.isEmpty()) return true;
        if (lastPlacedPose == null) return false;
        try {
            var request = com.google.gson.JsonParser.parseString(Files.readString(Path.of(directory).resolve(marker))).getAsJsonObject();
            double target = request.get("targetPhaseSeconds").getAsDouble();
            if (!Double.isFinite(target) || target < 0 || target >= 2) throw new IllegalStateException("Invalid block phase target");
            var pose = com.google.gson.JsonParser.parseString(lastPlacedPose).getAsJsonObject();
            double raw = (pose.get("animationTick").getAsDouble() - pose.get("tickOffset").getAsDouble()) / 20;
            double phase = ((raw % 2) + 2) % 2;
            double distance = Math.abs(phase - target);
            return Math.min(distance, 2 - distance) <= 0.04;
        } catch (java.io.IOException error) { throw new IllegalStateException(error); }
    }
    private static final class PlacedBlockModel extends GeoModel<WorldFixture.FixtureBlockEntity> {
        private final boolean reflectedProbe;
        private software.bernie.geckolib.cache.object.GeoBone probeRoot, probeArm;
        private float[] originalScales;
        private com.google.gson.JsonObject probePose;
        PlacedBlockModel() { this(false); }
        PlacedBlockModel(boolean reflectedProbe) { this.reflectedProbe = reflectedProbe; }
        void restoreProbeScales() {
            if (originalScales == null) return;
            probeRoot.setScaleX(originalScales[0]); probeRoot.setScaleY(originalScales[1]); probeRoot.setScaleZ(originalScales[2]);
            probeArm.setScaleX(originalScales[3]); probeArm.setScaleY(originalScales[4]); probeArm.setScaleZ(originalScales[5]);
            originalScales = null;
        }
        @Override public Identifier getModelResource(WorldFixture.FixtureBlockEntity block) { return new Identifier("gecko_reference", "geo/fixture-placed-block.geo.json"); }
        @Override public Identifier getTextureResource(WorldFixture.FixtureBlockEntity block) { return new Identifier("gecko_reference", "textures/entity/fixture.png"); }
        @Override public Identifier getAnimationResource(WorldFixture.FixtureBlockEntity block) { return new Identifier("gecko_reference", "animations/fixture.animation.json"); }
        @Override public void setCustomAnimations(WorldFixture.FixtureBlockEntity block, long instanceId, AnimationState<WorldFixture.FixtureBlockEntity> state) {
            if (!block.getPos().equals(placedBlockPos) && !block.getPos().equals(visualFacingPos)) return;
            var controller = block.controller;
            if (controller == null) throw new IllegalStateException("Placed block controller unavailable");
            var root = getBone("root").orElseThrow();
            var arm = getBone("arm").orElseThrow();
            if (reflectedProbe) {
                probeRoot = root; probeArm = arm;
                probePose = new com.google.gson.JsonObject();
                probePose.addProperty("draw", blockDraws); probePose.addProperty("animationTick", state.getAnimationTick());
                probePose.addProperty("tickOffset", controller.observedTickOffset()); probePose.addProperty("state", controller.getAnimationState().name());
                probePose.addProperty("rootY", root.getRotY()); probePose.addProperty("armX", arm.getRotX()); probePose.addProperty("armY", arm.getPosY());
                originalScales = new float[] {root.getScaleX(), root.getScaleY(), root.getScaleZ(), arm.getScaleX(), arm.getScaleY(), arm.getScaleZ()};
                root.setScaleX(-1f); root.setScaleY(1.2f); root.setScaleZ(.8f);
                arm.setScaleX(-.75f); arm.setScaleY(1.5f); arm.setScaleZ(.5f);
                return;
            }
            var pose = new com.google.gson.JsonObject();
            pose.addProperty("draw", blockDraws);
            pose.addProperty("animationTick", state.getAnimationTick());
            pose.addProperty("tickOffset", controller.observedTickOffset());
            pose.addProperty("state", controller.getAnimationState().name());
            pose.addProperty("rootY", root.getRotY());
            pose.addProperty("armX", arm.getRotX());
            pose.addProperty("armY", arm.getPosY());
            pose.addProperty("armScaleX", arm.getScaleX());
            lastPlacedPose = pose.toString();
            lastRenderedBlockFacing = block.getCachedState().get(WorldFixture.FixtureBlock.FACING);
        }
    }
    private static final class PlacedBlockRenderer implements net.minecraft.client.render.block.entity.BlockEntityRenderer<WorldFixture.FixtureBlockEntity> {
        private final software.bernie.geckolib.renderer.GeoBlockRenderer<WorldFixture.FixtureBlockEntity> renderer = new software.bernie.geckolib.renderer.GeoBlockRenderer<>(new PlacedBlockModel());
        private boolean geometryRecorded;
        private boolean reflectedDrawRecorded;
        @Override public void render(WorldFixture.FixtureBlockEntity block, float tickDelta, MatrixStack matrices, VertexConsumerProvider consumers, int light, int overlay) {
            if (block.getPos().equals(placedBlockPos) || block.getPos().equals(visualFacingPos)) {
                if (!geometryRecorded) {
                    try (var input = MinecraftClient.getInstance().getResourceManager().getResourceOrThrow(new Identifier("gecko_reference", "geo/fixture-placed-block.geo.json")).getInputStream()) {
                        var bytes = input.readAllBytes();
                        var digest = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
                        System.out.println("GECKO_REFERENCE_PLACED_GEOMETRY bytes=" + bytes.length + " sha256=" + digest);
                        recordBlockFacingMatrices();
                        recordReflectedNormalPacking();
                        recordScaleNormalLadder();
                        recordCameraNormalLadder();
                        ReferenceDrawObservation.blockLightPending = true;
                        geometryRecorded = true;
                    } catch (java.io.IOException | java.security.NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
                }
                blockDraws++;
            }
            // Record the actual transformed normals supplied to the game
            // buffer while forwarding every vertex unchanged.
            var vertices = new com.google.gson.JsonArray();
            var normals = new com.google.gson.JsonArray();
            var packed = new com.google.gson.JsonArray();
            VertexConsumerProvider forwarded = layer -> new NormalCapture(consumers.getBuffer(layer), vertices, normals, packed);
            // The diagnostic uses explicit full brightness for a stable texture visibility check.
            renderer.render(block, tickDelta, matrices, forwarded, 0x00f000f0, overlay);
            if (block.getPos().equals(placedBlockPos) && !reflectedDrawRecorded) {
                var model = new PlacedBlockModel(true);
                var diagnostic = new software.bernie.geckolib.renderer.GeoBlockRenderer<WorldFixture.FixtureBlockEntity>(model);
                var captured = new ReflectedDrawCapture();
                try {
                    diagnostic.render(block, tickDelta, matrices, layer -> captured, 0x00f000f0, overlay);
                    if (model.originalScales == null || captured.values.size() != 48) throw new IllegalStateException("Reflected draw was not captured: " + captured.values.size());
                    System.out.println("GECKO_REFERENCE_REFLECTED_DRAW pose=" + model.probePose + " vertices=" + captured.vertices + " values=" + captured.values + " packed=" + captured.packed);
                    reflectedDrawRecorded = true;
                } finally { model.restoreProbeScales(); }
            }
            if (block.getPos().equals(placedBlockPos)) {
                if (normals.size() != 48) throw new IllegalStateException("Unexpected placed-block normal stream: " + normals.size());
                if (vertices.size() != 48) throw new IllegalStateException("Unexpected placed-block vertex stream: " + vertices.size());
                lastPlacedVertices = vertices;
                lastPlacedNormals = normals;
                lastPlacedPackedNormals = packed;
                lastPlacedNormalDraw = blockDraws;
            }
        }
    }

    /** A separate GeckoLib draw with reflected bones, consumed without rendering. */
    private static final class ReflectedDrawCapture implements net.minecraft.client.render.VertexConsumer {
        final com.google.gson.JsonArray values = new com.google.gson.JsonArray();
        final com.google.gson.JsonArray vertices = new com.google.gson.JsonArray();
        final com.google.gson.JsonArray packed = new com.google.gson.JsonArray();
        @Override public void vertex(float x, float y, float z, float r, float g, float b, float a,
                float u, float v, int overlay, int light, float nx, float ny, float nz) {
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z) || !Float.isFinite(u) || !Float.isFinite(v)) throw new IllegalStateException("Non-finite reflected geometry");
            var vertex = new com.google.gson.JsonArray(); vertex.add(x); vertex.add(y); vertex.add(z); vertex.add(u); vertex.add(v); vertices.add(vertex);
            var raw = new com.google.gson.JsonArray(); var bytes = new com.google.gson.JsonArray();
            for (float value : new float[] {nx, ny, nz}) {
                raw.add(Float.toString(value)); bytes.add(net.minecraft.client.render.BufferVertexConsumer.packByte(value));
            }
            values.add(raw); packed.add(bytes);
        }
        @Override public net.minecraft.client.render.VertexConsumer vertex(double x, double y, double z) { throw new UnsupportedOperationException(); }
        @Override public net.minecraft.client.render.VertexConsumer color(int r, int g, int b, int a) { throw new UnsupportedOperationException(); }
        @Override public net.minecraft.client.render.VertexConsumer texture(float u, float v) { throw new UnsupportedOperationException(); }
        @Override public net.minecraft.client.render.VertexConsumer overlay(int u, int v) { throw new UnsupportedOperationException(); }
        @Override public net.minecraft.client.render.VertexConsumer light(int u, int v) { throw new UnsupportedOperationException(); }
        @Override public net.minecraft.client.render.VertexConsumer normal(float x, float y, float z) { throw new UnsupportedOperationException(); }
        @Override public void next() { throw new UnsupportedOperationException(); }
        @Override public void fixedColor(int r, int g, int b, int a) { throw new UnsupportedOperationException(); }
        @Override public void unfixColor() { throw new UnsupportedOperationException(); }
    }

    private static final class NormalCapture implements net.minecraft.client.render.VertexConsumer {
        private final net.minecraft.client.render.VertexConsumer target;
        private final com.google.gson.JsonArray vertices;
        private final com.google.gson.JsonArray normals;
        private final com.google.gson.JsonArray packed;
        NormalCapture(net.minecraft.client.render.VertexConsumer target, com.google.gson.JsonArray vertices, com.google.gson.JsonArray normals, com.google.gson.JsonArray packed) { this.target = target; this.vertices = vertices; this.normals = normals; this.packed = packed; }
        @Override public void vertex(float x, float y, float z, float r, float g, float b, float a,
                float u, float v, int overlay, int light, float nx, float ny, float nz) {
            if (!Float.isFinite(nx) || !Float.isFinite(ny) || !Float.isFinite(nz)) throw new IllegalStateException("Non-finite fixture normal");
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z) || !Float.isFinite(u) || !Float.isFinite(v)) throw new IllegalStateException("Non-finite fixture vertex");
            var vertex = new com.google.gson.JsonArray(); vertex.add(x); vertex.add(y); vertex.add(z); vertex.add(u); vertex.add(v); vertices.add(vertex);
            var value = new com.google.gson.JsonArray(); value.add(nx); value.add(ny); value.add(nz); normals.add(value);
            var bytes = new com.google.gson.JsonArray();
            bytes.add(net.minecraft.client.render.BufferVertexConsumer.packByte(nx));
            bytes.add(net.minecraft.client.render.BufferVertexConsumer.packByte(ny));
            bytes.add(net.minecraft.client.render.BufferVertexConsumer.packByte(nz));
            packed.add(bytes);
            target.vertex(x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz);
        }
        @Override public net.minecraft.client.render.VertexConsumer vertex(double x, double y, double z) { target.vertex(x, y, z); return this; }
        @Override public net.minecraft.client.render.VertexConsumer color(int r, int g, int b, int a) { target.color(r, g, b, a); return this; }
        @Override public net.minecraft.client.render.VertexConsumer texture(float u, float v) { target.texture(u, v); return this; }
        @Override public net.minecraft.client.render.VertexConsumer overlay(int u, int v) { target.overlay(u, v); return this; }
        @Override public net.minecraft.client.render.VertexConsumer light(int u, int v) { target.light(u, v); return this; }
        @Override public net.minecraft.client.render.VertexConsumer normal(float x, float y, float z) { target.normal(x, y, z); return this; }
        @Override public void next() { target.next(); }
        @Override public void fixedColor(int r, int g, int b, int a) { target.fixedColor(r, g, b, a); }
        @Override public void unfixColor() { target.unfixColor(); }
    }

    private static final class FacingMatrixProbe extends software.bernie.geckolib.renderer.GeoBlockRenderer<WorldFixture.FixtureBlockEntity> {
        FacingMatrixProbe() { super(new PlacedBlockModel()); }
        void apply(net.minecraft.util.math.Direction direction, MatrixStack stack) { rotateBlock(direction, stack); }
    }

    /** Isolated Minecraft matrix-stack and buffer-packing diagnostic. */
    private static void recordReflectedNormalPacking() {
        var stack = new MatrixStack();
        var rows = new com.google.gson.JsonArray();
        for (int stage = 0; stage < 3; stage++) {
            if (stage == 1) stack.scale(-1f, 1.2f, .8f);
            if (stage == 2) stack.scale(-.75f, 1.5f, .5f);
            for (int axis = 0; axis < 3; axis++) {
                var vector = new org.joml.Vector3f(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0);
                stack.peek().getNormalMatrix().transform(vector);
                float[] values = {vector.x, vector.y, vector.z};
                var raw = new com.google.gson.JsonArray(); var packed = new com.google.gson.JsonArray();
                for (float value : values) {
                    raw.add(Float.toString(value));
                    packed.add(net.minecraft.client.render.BufferVertexConsumer.packByte(value));
                }
                var row = new com.google.gson.JsonObject();
                row.addProperty("stage", stage); row.addProperty("axis", axis);
                row.add("raw", raw); row.add("packed", packed); rows.add(row);
            }
        }
        System.out.println("GECKO_REFERENCE_REFLECTED_PACKING " + rows);
    }

    /** Isolated scale ladder against the game normal stack and byte packer. */
    private static void recordScaleNormalLadder() {
        String[] names = {"identity", "uniform_positive", "uniform_negative", "nonuniform_positive", "negative_x", "negative_y", "negative_z", "negative_xy", "negative_xyz", "tiny_positive", "zero_x", "zero_y", "zero_z", "zero_all"};
        float[][] scales = {{1,1,1}, {2,2,2}, {-2,-2,-2}, {1.5f,.75f,1.25f}, {-1,1.2f,.8f}, {1,-1.2f,.8f}, {1,1.2f,-.8f}, {-1,-1.2f,.8f}, {-1,-1.2f,-.8f}, {.0001f,.0001f,.001f}, {0,1,1}, {1,0,1}, {1,1,0}, {0,0,0}};
        var rows = new com.google.gson.JsonArray();
        for (int index = 0; index < names.length; index++) {
            var stack = new MatrixStack();
            stack.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Y.rotationDegrees(37f));
            var scale = scales[index]; stack.scale(scale[0], scale[1], scale[2]);
            var raw = new com.google.gson.JsonArray(); var packed = new com.google.gson.JsonArray();
            for (int axis = 0; axis < 3; axis++) {
                var vector = new org.joml.Vector3f(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0);
                stack.peek().getNormalMatrix().transform(vector);
                var values = new com.google.gson.JsonArray(); var bytes = new com.google.gson.JsonArray();
                for (float value : new float[] {vector.x, vector.y, vector.z}) {
                    values.add(Float.toString(value)); bytes.add(net.minecraft.client.render.BufferVertexConsumer.packByte(value));
                }
                raw.add(values); packed.add(bytes);
            }
            var row = new com.google.gson.JsonObject(); var scaleValues = new com.google.gson.JsonArray();
            for (float value : scale) scaleValues.add(value);
            row.addProperty("name", names[index]); row.add("scale", scaleValues); row.add("normals", raw); row.add("packed", packed); rows.add(row);
        }
        System.out.println("GECKO_REFERENCE_SCALE_NORMAL_LADDER " + rows);
    }

    /** Game normal-stack and packed-normal observations under combined view rotations. */
    private static void recordCameraNormalLadder() {
        int[][] angles = {{0,0,0}, {0,17,0}, {0,37,0}, {0,70,0}, {0,90,0}, {0,135,0},
                {25,17,0}, {-35,70,20}, {60,135,-45}, {-90,0,90}};
        var rows = new com.google.gson.JsonArray();
        for (int[] angle : angles) {
            var stack = new MatrixStack();
            stack.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Y.rotationDegrees(angle[1]));
            stack.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_X.rotationDegrees(angle[0]));
            stack.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(angle[2]));
            stack.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Y.rotationDegrees(37f));
            stack.scale(1.5f, .75f, 1.25f);
            var raw = new com.google.gson.JsonArray(); var packed = new com.google.gson.JsonArray();
            for (int axis = 0; axis < 3; axis++) {
                var vector = new org.joml.Vector3f(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0);
                stack.peek().getNormalMatrix().transform(vector);
                var values = new com.google.gson.JsonArray(); var bytes = new com.google.gson.JsonArray();
                for (float value : new float[] {vector.x, vector.y, vector.z}) {
                    values.add(Float.toString(value)); bytes.add(net.minecraft.client.render.BufferVertexConsumer.packByte(value));
                }
                raw.add(values); packed.add(bytes);
            }
            var row = new com.google.gson.JsonObject();
            row.addProperty("viewDegreesX", angle[0]); row.addProperty("viewDegreesY", angle[1]); row.addProperty("viewDegreesZ", angle[2]);
            row.add("normals", raw); row.add("packed", packed); rows.add(row);
        }
        System.out.println("GECKO_REFERENCE_CAMERA_NORMAL_LADDER " + rows);
    }

    private static void recordBlockFacingMatrices() {
        var probe = new FacingMatrixProbe();
        var result = new com.google.gson.JsonArray();
        for (var direction : net.minecraft.util.math.Direction.values()) {
            var stack = new MatrixStack();
            stack.translate(0.5, 0, 0.5);
            probe.apply(direction, stack);
            var matrix = stack.peek().getPositionMatrix();
            var values = new com.google.gson.JsonArray();
            for (int row = 0; row < 4; row++) for (int column = 0; column < 4; column++) values.add(matrix.get(column, row));
            var entry = new com.google.gson.JsonObject();
            entry.addProperty("direction", direction.asString());
            entry.add("matrixRowMajor", values);
            result.add(entry);
        }
        System.out.println("GECKO_REFERENCE_BLOCK_FACING_MATRICES " + result);
    }

    private static void requestWorldFrame(String name) {
        if (!completedWorldFrames.contains(name)) pendingWorldFrames.add(name);
    }

    /** Capture at the end of the game frame; present images require a fixture draw in that frame. */
    public static void captureCompletedFrame() {
        var iterator = pendingWorldFrames.iterator();
        while (iterator.hasNext()) {
            String name = iterator.next();
            boolean aligned = name.equals("minecraft-world-aligned.png");
            boolean matchedEntity = name.equals("minecraft-world-entity-phase-matched.png");
            boolean requiresFixture = aligned || matchedEntity || name.equals("minecraft-world-entity.png") || name.startsWith("minecraft-world-wave-");
            boolean placed = name.equals("minecraft-world-block.png");
            boolean facing = name.startsWith("minecraft-facing-view-");
            boolean blockRemovedFrame = name.equals("minecraft-world-block-removed.png");
            if (requiresFixture && draws == previousWorldFrameDraws) continue;
            if (aligned && (renderedCamera == null || renderedCamera.getAsJsonObject("fixturePose").get("draw").getAsInt() != draws)) continue;
            if (matchedEntity && (renderedCamera == null || renderedCamera.getAsJsonObject("fixturePose").get("draw").getAsInt() != draws || !entityPhaseReady())) continue;
            if (placed || facing) {
                if (blockDraws == previousBlockFrameDraws || lastPlacedPose == null) continue;
                if (facing && (renderedCamera == null || renderedCamera.get("blockDraw").getAsInt() != blockDraws)) continue;
                var pose = com.google.gson.JsonParser.parseString(lastPlacedPose).getAsJsonObject();
                if (pose.get("draw").getAsInt() != blockDraws) continue;
                String marker = placed ? "release-block-present" : "release-facing-" + name.substring("minecraft-facing-view-".length(), name.length() - 4);
                if (!placedPhaseReady(marker)) continue;
                if (facing && (lastRenderedBlockFacing == null || !marker.equals("release-facing-" + lastRenderedBlockFacing.asString()))) continue;
                if (placed && (lastPlacedNormalDraw != blockDraws || lastPlacedNormals == null || lastPlacedNormals.size() != 48
                        || lastPlacedPackedNormals == null || lastPlacedPackedNormals.size() != 48 || lastPlacedVertices == null || lastPlacedVertices.size() != 48)) continue;
                var camera = MinecraftClient.getInstance().gameRenderer.getCamera();
                var position = camera.getPos(); var cameraJson = new com.google.gson.JsonObject();
                cameraJson.addProperty("x", position.x); cameraJson.addProperty("y", position.y); cameraJson.addProperty("z", position.z);
                cameraJson.addProperty("yaw", camera.getYaw()); cameraJson.addProperty("pitch", camera.getPitch());
                if (facing) cameraJson.add("renderCamera", renderedCamera.deepCopy());
                completedBlockFrames.put(name, new CompletedBlockFrame(lastPlacedPose, placed ? lastPlacedVertices.deepCopy() : null,
                        placed ? lastPlacedNormals.deepCopy() : null, placed ? lastPlacedPackedNormals.deepCopy() : null, cameraJson, blockDraws));
            }
            if (blockRemovedFrame && blockDraws != previousBlockFrameDraws) continue;
            save(MinecraftClient.getInstance(), name);
            completedWorldFrames.add(name);
            iterator.remove();
            if (aligned) {
                alignedCaptureCamera = renderedCamera.deepCopy();
                System.out.println("GECKO_WORLD_ALIGNED_FRAME tick=" + ticks + " draws=" + draws + " frameDraws=" + (draws - previousWorldFrameDraws)
                        + " renderSequence=" + alignedCaptureCamera.get("renderSequence").getAsInt());
            } else if (matchedEntity) {
                var captured = renderedCamera.deepCopy();
                try {
                    Files.writeString(Path.of(System.getProperty("gecko.reference.output")).resolveSibling("minecraft-entity-phase-camera.json"),
                            captured.toString(), java.nio.file.StandardOpenOption.CREATE_NEW);
                } catch (java.io.IOException error) { throw new IllegalStateException("Could not retain matched entity camera", error); }
                System.out.println("GECKO_WORLD_PHASE_FRAME tick=" + ticks + " draws=" + draws + " frameDraws=" + (draws - previousWorldFrameDraws)
                        + " renderSequence=" + captured.get("renderSequence").getAsInt());
            } else if (placed || facing || blockRemovedFrame) {
                System.out.println("GECKO_BLOCK_FRAME name=" + name + " tick=" + ticks + " draws=" + blockDraws
                        + " frameDraws=" + (blockDraws - previousBlockFrameDraws));
            } else {
                System.out.println("GECKO_WORLD_FRAME name=" + name + " tick=" + ticks + " draws=" + draws + " frameDraws=" + (draws - previousWorldFrameDraws));
            }
        }
        previousWorldFrameDraws = draws;
        previousBlockFrameDraws = blockDraws;
    }

    private static boolean entityPhaseReady() {
        try {
            var path = Path.of(System.getProperty("gecko.reference.output")).resolveSibling("entity-phase-target.json");
            var marker = com.google.gson.JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            var target = marker.get("targetPhaseSeconds").getAsDouble();
            if (!Double.isFinite(target) || target < 0 || target >= 2) throw new IllegalStateException("Invalid entity phase target");
            var pose = renderedCamera.getAsJsonObject("fixturePose");
            double raw = (pose.get("animationTick").getAsDouble() - pose.get("tickOffset").getAsDouble()) / 20.0;
            double phase = ((raw % 2) + 2) % 2;
            double distance = Math.abs(phase - target);
            return Math.min(distance, 2 - distance) <= .012;
        } catch (java.io.IOException | RuntimeException error) { throw new IllegalStateException("Invalid entity phase marker", error); }
    }

    private static void save(MinecraftClient client, String name) {
        Path path = Path.of(System.getProperty("gecko.reference.output")).resolveSibling(name);
        try (var image = ScreenshotRecorder.takeScreenshot(client.getFramebuffer())) {
            if (Files.exists(path)) throw new IllegalStateException("Capture already exists: " + path);
            image.writeTo(path);
        } catch (Exception e) { throw new RuntimeException("World screenshot failed", e); }
    }

    private static final class WorldModel extends GeoModel<WorldFixture.FixtureEntity> {
        double animationTick = Double.NaN;
        @Override public void setCustomAnimations(WorldFixture.FixtureEntity entity, long instanceId, AnimationState<WorldFixture.FixtureEntity> state) {
            animationTick = state.getAnimationTick();
            getBone("root").orElseThrow().setTrackingMatrices(true);
            getBone("arm").orElseThrow().setTrackingMatrices(true);
        }
        @Override public Identifier getModelResource(WorldFixture.FixtureEntity entity) { return new Identifier("gecko_reference", "geo/fixture-explicit.geo.json"); }
        @Override public Identifier getTextureResource(WorldFixture.FixtureEntity entity) { return new Identifier("gecko_reference", "textures/entity/fixture.png"); }
        @Override public Identifier getAnimationResource(WorldFixture.FixtureEntity entity) { return new Identifier("gecko_reference", "animations/fixture.animation.json"); }
    }
    private static final class WorldRenderer extends GeoEntityRenderer<WorldFixture.FixtureEntity> {
        WorldRenderer(EntityRendererFactory.Context context) { super(context, new WorldModel()); }
        @Override public void render(WorldFixture.FixtureEntity entity, float yaw, float tickDelta, MatrixStack matrices, VertexConsumerProvider consumers, int light) {
            draws++;
            if (entity.getId() == entityId && !fogObserved) {
                var shape = com.mojang.blaze3d.systems.RenderSystem.getShaderFogShape();
                float start = com.mojang.blaze3d.systems.RenderSystem.getShaderFogStart();
                float end = com.mojang.blaze3d.systems.RenderSystem.getShaderFogEnd();
                if (shape == null || !Float.isFinite(start) || !Float.isFinite(end)) throw new IllegalStateException("Invalid world fog state");
                var client = MinecraftClient.getInstance();
                var camera = client.gameRenderer.getCamera();
                if (client.player == null || client.world == null) throw new IllegalStateException("World fog context is unavailable");
                System.out.println("GECKO_WORLD_FOG shape=" + shape.getId() + " start=" + start + " end=" + end + " draw=" + draws +
                        " submersion=" + camera.getSubmersionType().name() + " blindness=" + client.player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.BLINDNESS) +
                        " darkness=" + client.player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.DARKNESS) + " rain=" + client.world.isRaining());
                System.out.println("GECKO_WORLD_ENV time=" + Math.floorMod(client.world.getTimeOfDay(), 24000L)
                        + " rain=" + client.world.getRainGradient(tickDelta) + " thunder=" + client.world.getThunderGradient(tickDelta));
                var biome = client.world.getBiome(net.minecraft.util.math.BlockPos.ofFloored(camera.getPos()));
                var biomeId = biome.getKey().orElseThrow().getValue();
                System.out.println("GECKO_WORLD_BIOME id=" + biomeId + " fog=" + biome.value().getFogColor() + " sky=" + biome.value().getSkyColor());
                var samplePosition = camera.getPos().subtract(2.0, 2.0, 2.0).multiply(0.25);
                var access = client.world.getBiomeAccess();
                float brightness = net.minecraft.util.math.MathHelper.clamp(
                        net.minecraft.util.math.MathHelper.cos(client.world.getSkyAngle(tickDelta) * (float) (2 * Math.PI)) * 2f + 0.5f, 0f, 1f);
                var rawFog = net.minecraft.util.CubicSampler.sampleColor(samplePosition, (x, y, z) ->
                        net.minecraft.util.math.Vec3d.unpackRgb(access.getBiomeForNoiseGen(x, y, z).value().getFogColor()));
                var adjustedFog = net.minecraft.util.CubicSampler.sampleColor(samplePosition, (x, y, z) ->
                        client.world.getDimensionEffects().adjustFogColor(
                                net.minecraft.util.math.Vec3d.unpackRgb(access.getBiomeForNoiseGen(x, y, z).value().getFogColor()), brightness));
                var sky = client.world.getSkyColor(camera.getPos(), tickDelta);
                System.out.println("GECKO_WORLD_FOG_INPUT brightness=" + brightness +
                        " raw=" + rawFog.x + "," + rawFog.y + "," + rawFog.z +
                        " adjusted=" + adjustedFog.x + "," + adjustedFog.y + "," + adjustedFog.z +
                        " sky=" + sky.x + "," + sky.y + "," + sky.z);
                fogObserved = true;
            }
            if (entity.getId() == entityId && !ReferenceDrawObservation.entityLightObserved) ReferenceDrawObservation.entityLightPending = true;
            super.render(entity, yaw, tickDelta, matrices, consumers, light);
            if (entity.getId() == entityId) {
                var root = getGeoModel().getBone("root").orElseThrow();
                var arm = getGeoModel().getBone("arm").orElseThrow();
                var controller = entity.controller;
                if (controller == null) throw new IllegalStateException("World animation controller is unavailable");
                double animationTick = ((WorldModel) getGeoModel()).animationTick;
                var pose = new com.google.gson.JsonObject();
                pose.addProperty("entityId", entityId);
                pose.addProperty("draw", draws);
                pose.addProperty("age", entity.age);
                pose.addProperty("entityYaw", yaw);
                pose.addProperty("animationTick", animationTick);
                pose.addProperty("tickOffset", controller.observedTickOffset());
                pose.addProperty("state", controller.getAnimationState().name());
                pose.addProperty("rootY", root.getRotY());
                pose.addProperty("armX", arm.getRotX());
                pose.addProperty("armY", arm.getPosY());
                pose.addProperty("armScaleX", arm.getScaleX());
                renderedFixturePose = pose;
                System.out.println("GECKO_WORLD_POSE id=" + entityId + " draw=" + draws + " age=" + entity.age + " tickDelta=" + tickDelta +
                        " animationTick=" + animationTick + " tickOffset=" + controller.observedTickOffset() +
                        " state=" + controller.getAnimationState() + " rootY=" + root.getRotY() +
                        " armX=" + arm.getRotX() + " armY=" + arm.getPosY() + " armScaleX=" + arm.getScaleX() + " entityYaw=" + yaw);
                System.out.println("GECKO_WORLD_MATRIX id=" + entityId + " draw=" + draws + " age=" + entity.age + " root=" + matrix(root.getModelSpaceMatrix()) + " arm=" + matrix(arm.getModelSpaceMatrix()));
                if (itemClock == null) itemClock = new ItemClockProbe();
                itemClock.sample(draws, tickDelta);
                if (blockClock == null) blockClock = new BlockClockProbe();
                blockClock.sample(draws, tickDelta);
            }
        }
        private static String matrix(org.joml.Matrix4f value) {
            var components = value.get(new float[16]);
            var result = new StringBuilder();
            for (int i = 0; i < components.length; i++) {
                if (i != 0) result.append(',');
                result.append(components[i]);
            }
            return result.toString();
        }
    }

    /** Samples the default GeoBlockEntity clock through the real model/controller pipeline. */
    private static final class BlockClockProbe {
        private static final class Fixture extends net.minecraft.block.entity.ChestBlockEntity implements software.bernie.geckolib.animatable.GeoBlockEntity {
            private final software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache cache = software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);
            Controller controller;
            Fixture() { super(net.minecraft.util.math.BlockPos.ORIGIN, net.minecraft.block.Blocks.CHEST.getDefaultState()); }
            @Override public void registerControllers(software.bernie.geckolib.core.animation.AnimatableManager.ControllerRegistrar registrar) {
                controller = new Controller(this); registrar.add(controller);
            }
            @Override public software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
        }
        private static final class Controller extends software.bernie.geckolib.core.animation.AnimationController<Fixture> {
            Controller(Fixture entity) {
                super(entity, "block-clock", 0, state -> state.setAndContinue(software.bernie.geckolib.core.animation.RawAnimation.begin().thenLoop("animation.fixture.wave")));
            }
            double offset() { return tickOffset; }
        }
        private static final class Model extends GeoModel<Fixture> {
            @Override public Identifier getModelResource(Fixture entity) { return new Identifier("gecko_reference", "geo/fixture-block-clock.geo.json"); }
            @Override public Identifier getTextureResource(Fixture entity) { return new Identifier("gecko_reference", "textures/entity/fixture.png"); }
            @Override public Identifier getAnimationResource(Fixture entity) { return new Identifier("gecko_reference", "animations/fixture.animation.json"); }
        }
        private final Fixture fixture = new Fixture();
        private final Model model = new Model();
        private software.bernie.geckolib.renderer.GeoBlockRenderer<Fixture> renderer;
        void sample(int draw, float tickDelta) {
            model.getBakedModel(model.getModelResource(fixture));
            var state = new AnimationState<>(fixture, 0, 0, tickDelta, false);
            double tick = fixture.getTick(fixture);
            state.setData(software.bernie.geckolib.constant.DataTickets.TICK, tick);
            model.handleAnimations(fixture, 1L, state);
            var controller = fixture.controller;
            if (controller == null) throw new IllegalStateException("Block clock controller unavailable");
            var root = model.getBone("root").orElseThrow(); var arm = model.getBone("arm").orElseThrow();
            var manager = fixture.getAnimatableInstanceCache().getManagerForId(1L);
            System.out.println("GECKO_BLOCK_CLOCK draw=" + draw + " tick=" + tick + " tickDelta=" + MinecraftClient.getInstance().getTickDelta() +
                    " firstTick=" + manager.getFirstTickTime() + " animationTick=" + state.getAnimationTick() + " tickOffset=" + controller.offset() +
                    " state=" + controller.getAnimationState() + " rootY=" + root.getRotY() + " armX=" + arm.getRotX() +
                    " armY=" + arm.getPosY() + " armScaleX=" + arm.getScaleX());
        }

        void render(net.minecraft.client.gui.DrawContext context, float tickDelta) {
            var client = MinecraftClient.getInstance();
            int width = client.getWindow().getScaledWidth(), height = client.getWindow().getScaledHeight();
            org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
            org.lwjgl.opengl.GL11.glColorMask(true, true, true, true);
            org.lwjgl.opengl.GL11.glDepthMask(true);
            org.lwjgl.opengl.GL11.glClearColor(0.2f, 0.2f, 0.2f, 1f);
            org.lwjgl.opengl.GL11.glClear(org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT | org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT);
            save(client, "minecraft-block-background.png");
            if (renderer == null) renderer = new software.bernie.geckolib.renderer.GeoBlockRenderer<>(model);
            var matrices = context.getMatrices();
            matrices.push();
            matrices.translate(width / 2.0, height / 2.0, 200);
            matrices.scale(80, -80, 80);
            renderer.render(fixture, tickDelta, matrices, context.getVertexConsumers(), 0x00f000f0,
                    net.minecraft.client.render.OverlayTexture.DEFAULT_UV);
            context.draw();
            matrices.pop();
            save(client, "minecraft-block-render.png");
            System.out.println("GECKO_BLOCK_RENDER instance=" + renderer.getInstanceId(fixture) + " controller=" + fixture.controller.getAnimationState());
        }
    }

    /** Observes GeoItem's real monotonic clock through the pinned GeoModel pipeline. */
    static final class ItemClockProbe {
        static final class Fixture extends net.minecraft.item.Item implements software.bernie.geckolib.animatable.GeoItem {
            private final software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache cache = software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);
            Controller controller;
            Fixture() { super(new net.minecraft.item.Item.Settings()); }
            @Override public void registerControllers(software.bernie.geckolib.core.animation.AnimatableManager.ControllerRegistrar registrar) {
                controller = new Controller(this);
                registrar.add(controller);
            }
            @Override public software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
            @Override public void createRenderer(java.util.function.Consumer<Object> consumer) { }
            @Override public java.util.function.Supplier<Object> getRenderProvider() { return () -> null; }
        }
        private static final class Controller extends software.bernie.geckolib.core.animation.AnimationController<Fixture> {
            Controller(Fixture item) {
                super(item, "item-clock", 0, state -> state.setAndContinue(software.bernie.geckolib.core.animation.RawAnimation.begin().thenLoop("animation.fixture.wave")));
            }
            double offset() { return tickOffset; }
        }
        private static final class Model extends GeoModel<Fixture> {
            @Override public Identifier getModelResource(Fixture item) { return new Identifier("gecko_reference", "geo/fixture.geo.json"); }
            @Override public Identifier getTextureResource(Fixture item) { return new Identifier("gecko_reference", "textures/entity/fixture.png"); }
            @Override public Identifier getAnimationResource(Fixture item) { return new Identifier("gecko_reference", "animations/fixture.animation.json"); }
        }
        private final Fixture fixture = WorldFixture.ITEM;
        private final Model model = new Model();
        private final net.minecraft.item.ItemStack stack = new net.minecraft.item.ItemStack(fixture);
        private software.bernie.geckolib.renderer.GeoItemRenderer<Fixture> renderer;

        void sample(int draw, float tickDelta) {
            model.getBakedModel(model.getModelResource(fixture));
            var state = new AnimationState<>(fixture, 0, 0, tickDelta, false);
            double tick = fixture.getTick(stack);
            state.setData(software.bernie.geckolib.constant.DataTickets.TICK, tick);
            model.handleAnimations(fixture, 1L, state);
            var controller = fixture.controller;
            if (controller == null) throw new IllegalStateException("Item clock controller unavailable");
            var root = model.getBone("root").orElseThrow();
            var arm = model.getBone("arm").orElseThrow();
            var manager = fixture.getAnimatableInstanceCache().getManagerForId(1L);
            System.out.println("GECKO_ITEM_CLOCK draw=" + draw + " tick=" + tick + " tickDelta=" + MinecraftClient.getInstance().getTickDelta() +
                    " firstTick=" + manager.getFirstTickTime() + " animationTick=" + state.getAnimationTick() + " tickOffset=" + controller.offset() +
                    " state=" + controller.getAnimationState() + " rootY=" + root.getRotY() + " armX=" + arm.getRotX() +
                    " armY=" + arm.getPosY() + " armScaleX=" + arm.getScaleX());
        }

        void render(net.minecraft.client.gui.DrawContext context) {
            var client = MinecraftClient.getInstance();
            int width = client.getWindow().getScaledWidth(), height = client.getWindow().getScaledHeight();
            context.fill(0, 0, width, height, 0xff333333);
            context.draw();
            save(client, "minecraft-item-background.png");
            stack.getOrCreateNbt().putLong(software.bernie.geckolib.animatable.GeoItem.ID_NBT_KEY, 1L);
            if (renderer == null) renderer = new software.bernie.geckolib.renderer.GeoItemRenderer<>(model);
            var matrices = context.getMatrices();
            matrices.push();
            matrices.translate(width / 2.0, height / 2.0, 200);
            matrices.scale(80, -80, 80);
            renderer.render(stack, net.minecraft.client.render.model.json.ModelTransformationMode.GUI, matrices,
                    context.getVertexConsumers(), 0x00f000f0, net.minecraft.client.render.OverlayTexture.DEFAULT_UV);
            context.draw();
            matrices.pop();
            save(client, "minecraft-item-render.png");
            System.out.println("GECKO_ITEM_RENDER instance=" + renderer.getInstanceId(fixture) + " controller=" + fixture.controller.getAnimationState());
        }
    }
}
