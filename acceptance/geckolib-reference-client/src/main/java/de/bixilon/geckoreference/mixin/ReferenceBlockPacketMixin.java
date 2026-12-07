/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package de.bixilon.geckoreference.mixin;

import de.bixilon.geckoreference.WorldProbe;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Retains the reserialized payload of the fixture updates received by the game client. */
@Mixin(ClientPlayNetworkHandler.class)
abstract class ReferenceBlockPacketMixin {
    @Inject(method = "onBlockUpdate", at = @At("HEAD"))
    private void recordFixtureBlock(BlockUpdateS2CPacket packet, CallbackInfo callback) {
        WorldProbe.recordBlockUpdate(packet);
    }
}
