/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.geckoreference.mixin;

import de.bixilon.geckoreference.WorldProbe;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures the completed game framebuffer before Minecraft swaps the window buffers. */
@Mixin(GameRenderer.class)
abstract class ReferenceGameRendererMixin {
    @Inject(method = "render", at = @At("TAIL"))
    private void captureReferenceFrame(CallbackInfo callback) {
        WorldProbe.captureCompletedFrame();
    }
}
