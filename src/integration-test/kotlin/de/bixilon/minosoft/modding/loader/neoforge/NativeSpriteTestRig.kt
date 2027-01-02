/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.AssetsManager
import de.bixilon.minosoft.assets.IntegratedAssets
import de.bixilon.minosoft.assets.TestAssetsManager.box
import de.bixilon.minosoft.assets.audit.ContentAssetAudit
import de.bixilon.minosoft.assets.multi.PriorityAssetsManager
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.loader.ItemLoader
import de.bixilon.minosoft.gui.rendering.system.base.texture.array.StaticTextureArray
import de.bixilon.minosoft.gui.rendering.system.base.texture.array.TextureArrayStates
import de.bixilon.minosoft.gui.rendering.system.base.texture.texture.Texture
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTextureRenderData
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession

internal class NativeSpriteTestRig(assets: AssetsManager, worldSize: Int=0) {
    val session=createSession(version="1.20.4",worldSize=worldSize)
    val gui=GuiRenderTestUtil.create()
    val loader=createLoader()
    val items: ItemLoader
    init {
        // As in a real session, the assets of the client itself are always there.
        session::assets.forceSet(PriorityAssetsManager(assets,IntegratedAssets.DEFAULT).box())
        gui.context::session.forceSet(session);gui.context::contentAssetAudit.forceSet(ContentAssetAudit())
        loader::context.forceSet(gui.context);gui.context::models.forceSet(loader)
        loader.block.javaClass.getDeclaredField("loader").apply { isAccessible=true }.set(loader.block,loader)
        loader.block::assets.forceSet(session.assets);loader.block::version.forceSet(session.version)
        items=ItemLoader(loader)
    }
    fun textures(): List<Texture> {
        val named=StaticTextureArray::class.java.getDeclaredField("named").apply { isAccessible=true }.get(gui.context.textures.static) as Map<*,*>
        return named.values.filterIsInstance<Texture>()
    }
    fun upload() {
        for(texture in textures()) { texture.load(gui.context);texture.renderData=DummyTextureRenderData; if(texture.animation==null) texture.data=de.bixilon.minosoft.gui.rendering.system.base.texture.data.TextureData.NULL }
        gui.context.textures.static::state.forceSet(TextureArrayStates.UPLOADED)
    }
}
