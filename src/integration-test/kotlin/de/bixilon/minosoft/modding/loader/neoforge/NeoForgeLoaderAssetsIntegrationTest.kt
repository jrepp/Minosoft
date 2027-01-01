/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.assets.ExternalAssetProviders
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.assets.multi.PriorityAssetsManager
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.loader.ModelData
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.readTexture
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.modding.loader.external.ExternalPackLoader
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

class NeoForgeLoaderAssetsIntegrationTest {
    private fun original(): Path = System.getenv("MINOSOFT_NEOFORGE_LOADER_ASSET_ARTIFACT")?.let(Path::of)
        ?: throw SkipException("Set exact NeoForge framework asset artifact")
    @Test fun `hash checked original framework exposes bucket dependencies and locales without source code or Minecraft overrides`() {
        val source=original();val root=Files.createTempDirectory("neoforge-loader-assets-")
        try {
            assertNull(NeoForgeLoaderAssets.resolve(root,null))
            Files.createDirectories(root.resolve("loader"));val staged=root.resolve("loader").resolve(NeoForgeLoaderAssets.FILENAME)
            Files.copy(source,staged)
            assertEquals(NeoForgeLoaderAssets.resolve(root,NeoForgeLoaderAssets.SHA256),staged)
            expectThrows(IllegalArgumentException::class.java) { NeoForgeLoaderAssets.resolve(root,null) }
            expectThrows(IllegalArgumentException::class.java) { NeoForgeLoaderAssets.resolve(root,"0".repeat(64)) }
            val manager=NeoForgeLoaderAssets.manager(staged);manager.load(null)
            try {
                val names=manager.list("");assertTrue(names.isNotEmpty())
                assertTrue(names.all { it.namespace=="neoforge" || (it.namespace=="minecraft" && it.path.startsWith("lang/")) })
                val bucket=ResourceLocation.of("neoforge:models/item/bucket.json")
                val data=ModelData.read(manager[bucket]);assertEquals(data["parent"],"neoforge:item/default")
                assertNotNull(ModelData.read(manager[ResourceLocation.of("neoforge:models/item/default.json")])["display"])
                val mask=manager[ResourceLocation.of("neoforge:textures/item/mask/bucket_fluid.png")].readTexture()
                assertEquals(mask.size.x,16);assertEquals(mask.size.y,16)
                var opaque=0;for(y in 0 until 16) for(x in 0 until 16) if(mask.getRGBA(x,y).alpha>0) opaque++
                assertTrue(opaque in 1..255)
                val high=MemoryAssetsManager();high.push(bucket,"{\"parent\":\"test:custom\"}")
                assertEquals(ModelData.read(PriorityAssetsManager(high,manager)[bucket])["parent"],"test:custom")
                println("NEOFORGE_FRAMEWORK_ASSETS resources=${names.size} bucket_mask=16x16 opaque=$opaque namespace_filter=true")
            } finally { manager.unload() }
            Files.writeString(root.resolve("loader/extra.jar"),"unexpected")
            expectThrows(IllegalArgumentException::class.java) { NeoForgeLoaderAssets.resolve(root,NeoForgeLoaderAssets.SHA256) }
            Files.delete(root.resolve("loader/extra.jar"))
            assertTrue(staged.toFile().setWritable(true,true),"Only the private copied fixture becomes writable for the corruption check")
            Files.writeString(staged,"changed")
            expectThrows(IllegalArgumentException::class.java) { NeoForgeLoaderAssets.resolve(root,NeoForgeLoaderAssets.SHA256) }
        } finally { Files.walk(root).use { it.sorted(Comparator.reverseOrder()).forEach(Files::delete) } }
    }
    @Test fun `normal NeoForge activation publishes framework assets with original mod providers and retires them together`() {
        val pack=System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")?.let(Path::of) ?: throw SkipException("Set exact two-module pack")
        val root=Files.createTempDirectory("neoforge-loader-pack-")
        try {
            Files.walk(pack).use { files -> files.forEach { path ->
                val target=root.resolve(pack.relativize(path).toString())
                if(Files.isDirectory(path)) Files.createDirectories(target) else Files.copy(path,target)
            } }
            Files.createDirectories(root.resolve("loader"))
            val staged=root.resolve("loader").resolve(NeoForgeLoaderAssets.FILENAME)
            if(!Files.exists(staged)) Files.copy(original(),staged)
            val descriptor=root.resolve("metadata/external-modpack.json")
            val data=ModelData.read(Files.newInputStream(descriptor))
            val mapper=com.fasterxml.jackson.databind.json.JsonMapper.builder().build()
            Files.writeString(descriptor,mapper.writeValueAsString(data+mapOf("loaderAssetsSha256" to NeoForgeLoaderAssets.SHA256)))
            assertEquals(NeoForgePackPreflight.inspect(root).loaderAssets,staged)
            val publication=ContributionPublication.shared;val before=ExternalAssetProviders.snapshot()
            lateinit var owned: AutoCloseable
            publication.prepare {
                owned=ExternalPackLoader.activate(root)
                assertEquals(ExternalAssetProviders.snapshot(),before)
            }
            try {
                val active=ExternalAssetProviders.snapshot();assertEquals(active.size,before.size+3)
                val provider=active.single { it.owner.endsWith(":loader-assets") }
                val manager=provider.create();manager.load(null)
                try { assertNotNull(manager.getOrNull(ResourceLocation.of("neoforge:models/item/bucket.json"))?.use { it.read() }) }
                finally { manager.unload() }
            } finally { owned.close() }
            assertEquals(ExternalAssetProviders.snapshot(),before)
            println("NEOFORGE_FRAMEWORK_PUBLICATION providers=3 staged_invisible=true retired=true")
        } finally { Files.walk(root).use { it.sorted(Comparator.reverseOrder()).forEach(Files::delete) } }
    }
}
