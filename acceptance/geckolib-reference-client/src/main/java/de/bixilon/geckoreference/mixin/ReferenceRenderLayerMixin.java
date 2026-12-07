/* Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later */
package de.bixilon.geckoreference.mixin;

import com.mojang.blaze3d.systems.VertexSorter;
import de.bixilon.geckoreference.ReferenceDrawObservation;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.RenderLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderLayer.class)
abstract class ReferenceRenderLayerMixin {
    @Inject(method = "draw", at = @At("HEAD"))
    private void geckoBegin(BufferBuilder buffer, VertexSorter sorter, CallbackInfo callback) {
        ReferenceDrawObservation.fixtureLayer = toString().contains("gecko_reference:textures/entity/fixture.png");
    }

    @Inject(method = "draw", at = @At("RETURN"))
    private void geckoEnd(BufferBuilder buffer, VertexSorter sorter, CallbackInfo callback) {
        ReferenceDrawObservation.fixtureLayer = false;
    }
}
