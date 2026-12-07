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

import net.fabricmc.api.ModInitializer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Fixture type registered on both sides before the disposable world is opened. */
public final class WorldFixture implements ModInitializer {
    static EntityType<FixtureEntity> TYPE;
    static WorldProbe.ItemClockProbe.Fixture ITEM;
    static net.minecraft.block.Block BLOCK;
    static net.minecraft.block.entity.BlockEntityType<FixtureBlockEntity> BLOCK_ENTITY;

    @Override public void onInitialize() {
        if (!Boolean.getBoolean("gecko.reference.world")) return;
        ITEM = Registry.register(Registries.ITEM, new Identifier("gecko_reference", "clock_fixture"), new WorldProbe.ItemClockProbe.Fixture());
        BLOCK = Registry.register(Registries.BLOCK, new Identifier("gecko_reference", "clock_block"), new FixtureBlock());
        BLOCK_ENTITY = Registry.register(Registries.BLOCK_ENTITY_TYPE, new Identifier("gecko_reference", "clock_block"),
                net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder.create(FixtureBlockEntity::new, BLOCK).build());
        TYPE = Registry.register(Registries.ENTITY_TYPE, new Identifier("gecko_reference", "fixture"),
                EntityType.Builder.<FixtureEntity>create(FixtureEntity::new, SpawnGroup.MISC)
                        .setDimensions(1.0f, 2.0f).build("gecko_reference:fixture"));
    }

    static final class FixtureBlock extends net.minecraft.block.Block implements net.minecraft.block.BlockEntityProvider {
        static final net.minecraft.state.property.DirectionProperty FACING = net.minecraft.state.property.Properties.FACING;
        FixtureBlock() {
            super(net.minecraft.block.AbstractBlock.Settings.create().strength(1).nonOpaque().luminance(state -> 15));
            setDefaultState(getStateManager().getDefaultState().with(FACING, net.minecraft.util.math.Direction.NORTH));
        }
        @Override protected void appendProperties(net.minecraft.state.StateManager.Builder<net.minecraft.block.Block, net.minecraft.block.BlockState> builder) { builder.add(FACING); }
        @Override public net.minecraft.block.entity.BlockEntity createBlockEntity(net.minecraft.util.math.BlockPos pos, net.minecraft.block.BlockState state) {
            return new FixtureBlockEntity(pos, state);
        }
        @Override public net.minecraft.block.BlockRenderType getRenderType(net.minecraft.block.BlockState state) { return net.minecraft.block.BlockRenderType.INVISIBLE; }
    }

    static final class FixtureBlockEntity extends net.minecraft.block.entity.BlockEntity implements software.bernie.geckolib.animatable.GeoBlockEntity {
        private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
        BlockController controller;
        FixtureBlockEntity(net.minecraft.util.math.BlockPos pos, net.minecraft.block.BlockState state) { super(BLOCK_ENTITY, pos, state); }
        @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
            controller = new BlockController(this);
            controllers.add(controller);
        }
        @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    }

    static final class BlockController extends AnimationController<FixtureBlockEntity> {
        BlockController(FixtureBlockEntity entity) { super(entity, "placed-block", 0, state -> state.setAndContinue(RawAnimation.begin().thenLoop("animation.fixture.wave"))); }
        double observedTickOffset() { return tickOffset; }
    }

    public static final class FixtureEntity extends Entity implements GeoEntity {
        private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
        WorldController controller;
        private boolean spawnPacketRecorded;
        public FixtureEntity(EntityType<? extends FixtureEntity> type, World world) { super(type, world); }
        @Override protected void initDataTracker() { }
        @Override protected void readCustomDataFromNbt(NbtCompound nbt) { }
        @Override protected void writeCustomDataToNbt(NbtCompound nbt) { }
        @Override public synchronized Packet<ClientPlayPacketListener> createSpawnPacket() {
            var packet = super.createSpawnPacket();
            if (!getWorld().isClient && !spawnPacketRecorded) {
                var buffer = new PacketByteBuf(Unpooled.buffer());
                try {
                    packet.write(buffer);
                    var bytes = new byte[buffer.readableBytes()];
                    buffer.readBytes(bytes);
                    var output = Path.of(System.getProperty("gecko.reference.output")).resolveSibling("minecraft-world-spawn.packet");
                    Files.write(output, bytes, StandardOpenOption.CREATE_NEW);
                    spawnPacketRecorded = true;
                    var digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
                    System.out.println("GECKO_WORLD_SPAWN_PACKET id=" + getId() + " uuid=" + getUuid() +
                            " rawType=" + Registries.ENTITY_TYPE.getRawId(getType()) + " bytes=" + bytes.length + " sha256=" + digest);
                } catch (Exception exception) {
                    throw new IllegalStateException("Could not retain server spawn payload", exception);
                } finally {
                    buffer.release();
                }
            }
            return packet;
        }
        @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
            controller = new WorldController(this);
            controllers.add(controller);
        }
        @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    }

    static final class WorldController extends AnimationController<FixtureEntity> {
        private static final RawAnimation WAVE = RawAnimation.begin().thenLoop("animation.fixture.wave");
        WorldController(FixtureEntity entity) { super(entity, "world-wave", 0, state -> state.setAndContinue(WAVE)); }
        double observedTickOffset() { return tickOffset; }
    }
}
