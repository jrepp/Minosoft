/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.directory.DirectoryAssetsManager
import de.bixilon.minosoft.assets.multi.PriorityAssetsManager
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelPrototype
import de.bixilon.minosoft.gui.rendering.models.item.SpriteMaskGeometry
import de.bixilon.minosoft.gui.rendering.models.loader.ModelData
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.modding.loader.external.ExternalModAssetsManager
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path
import java.util.zip.ZipFile
import java.net.URLClassLoader

class NeoForgeFluidContainerModelsIntegrationTest {
    @Test fun `all twenty two pinned bucket declarations bake original masks real fluid textures tint and emission after upload`() {
        val root=System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")?.let(Path::of) ?: throw SkipException("Set prepared pack with framework assets")
        val consumer=System.getenv("MINOSOFT_BUCKET_CONSUMER_ASSETS")?.let(Path::of) ?: throw SkipException("Set consumer bucket and vanilla fluid asset source")
        val target=NeoForgePackPreflight.inspect(root);val framework=NeoForgeLoaderAssets.manager(requireNotNull(target.loaderAssets));framework.load(null)
        val vanilla=DirectoryAssetsManager(consumer);vanilla.load(null)
        val mods=target.sources.map { ExternalModAssetsManager(it.path).also { it.load(null) } }
        val assets=PriorityAssetsManager(vanilla,framework,*mods.toTypedArray())
        try {
            val names=mutableListOf<ResourceLocation>()
            for(source in target.sources) ZipFile(source.path.toFile()).use { zip ->
                for(entry in zip.entries()) {
                    if(!entry.name.startsWith("assets/") || "/models/" !in entry.name || !entry.name.endsWith(".json")) continue
                    val data=zip.getInputStream(entry).use(ModelData::read)
                    if(data["loader"]!=NeoForgeFluidContainerModels.FORMAT.toString()) continue
                    val raw=entry.name.removePrefix("assets/");names+=ResourceLocation.of(raw.substringBefore('/')+":"+raw.substringAfter('/').removePrefix("models/").removeSuffix(".json"))
                }
            }
            assertEquals(names.size,22);assertEquals(MekanismFluidMaterials.all.size,22)
            IT.VERSION
            val rig=NativeSpriteTestRig(assets)
            NeoForgeFluidContainerModels.register("test:fluid-corpus") { MekanismFluidMaterials.all[it] }.use {
                val prepared=names.associateWith { name ->
                    val model=requireNotNull(rig.items.loadItem(name));assertNotNull(model.spriteLayers)
                    assertEquals(model.spriteLayers?.layers?.size,3)
                    assertEquals(model.spriteLayers?.layers?.get(1)?.mask,"#fluid")
                    model to requireNotNull(model.load(rig.gui.context.textures))
                }
                rig.upload()
                val stack=ItemStack(requireNotNull(rig.session.registries.item[ResourceLocation.of("minecraft:stone")]))
                var fluidFaces=0;var totalFaces=0;var emissive=0
                for((name,pair) in prepared) {
                    val fluid=name.toString().removePrefix(name.namespace+":item/").removeSuffix("_bucket")
                    val material=MekanismFluidMaterials.all.getValue("${name.namespace}:$fluid")
                    val layer=pair.first.spriteLayers!!.layers[1]
                    assertEquals(layer.color,material.color);assertEquals(layer.unlit,material.light>0)
                    val render=pair.second.bake();assertTrue(!render.isFlat(stack));assertTrue(render.isSprite(stack));val capture=Capture();render.render(Vec3f.EMPTY,capture,stack,null)
                    val texture=rig.gui.context.textures.static[ResourceLocation.of(material.texture).let { ResourceLocation.of(it.namespace+":textures/"+it.path+".png") }]
                    val selected=capture.faces.filter { it.texture===texture }
                    assertTrue(selected.isNotEmpty(),"No fluid layer: $name")
                    assertTrue(selected.all { it.color==material.color },"Lost pinned tint: $name")
                    if(material.light>0) { assertTrue(selected.all { it.light==255 });emissive++ }
                    assertTrue(selected.all { it.positions.filterIndexed { index,_ -> index%3==2 }.all { z -> kotlin.math.abs(kotlin.math.abs(z-.5f)-1.002f/32f)<.00001f } })
                    assertTrue(capture.faces.any { it.texture!==texture },"Missing bucket shell: $name")
                    fluidFaces+=selected.size;totalFaces+=capture.faces.size
                }
                assertEquals(emissive,1)
                val maskTexture=rig.textures().single { it.loader.toString()=="neoforge:textures/item/mask/bucket_fluid.png" }
                assertTrue(maskTexture.data===de.bixilon.minosoft.gui.rendering.system.base.texture.data.TextureData.NULL)
                val alpha=requireNotNull(maskTexture.alphaMask)
                assertEquals(alpha.width,16);assertEquals(alpha.height,16)
                assertEquals(alpha.pixels().count { it },24)
                val expected=SpriteMaskGeometry.elements(alpha.width,alpha.height,alpha.pixels()).sumOf { it.faces.size }
                assertEquals(fluidFaces,expected*22)
                println("NEOFORGE_FLUID_NATIVE buckets=22 fluid_faces=$fluidFaces total_faces=$totalFaces emissive=$emissive masks_original=true png_decoded=true after_upload=true")
            }
        } finally { mods.forEach { it.unload() };framework.unload();vanilla.unload() }
    }
    @Test fun `all ten IE buckets use original fluid masks and authored still textures after upload`() {
        val root=System.getenv("MINOSOFT_NEOFORGE_IMMERSIVE_PACK")?.let(Path::of) ?: throw SkipException("Set pinned three-module pack")
        val consumer=System.getenv("MINOSOFT_BUCKET_CONSUMER_ASSETS")?.let(Path::of) ?: throw SkipException("Set consumer assets")
        val target=NeoForgePackPreflight.inspect(root)
        val framework=NeoForgeLoaderAssets.manager(requireNotNull(target.loaderAssets));framework.load(null)
        val vanilla=DirectoryAssetsManager(consumer);vanilla.load(null)
        val source=target.sources.single { it.artifact.mods.single().id=="immersiveengineering" }
        val original=ExternalModAssetsManager(source.path);original.load(null)
        try {
            IT.VERSION
            val rig=NativeSpriteTestRig(PriorityAssetsManager(vanilla,framework,original))
            val names=ZipFile(source.path.toFile()).use { zip -> zip.entries().asSequence().filter { it.name.startsWith("assets/immersiveengineering/models/item/") && it.name.endsWith(".json") }
                .filter { entry -> zip.getInputStream(entry).use(ModelData::read)["loader"]==NeoForgeFluidContainerModels.FORMAT.toString() }
                .map { ResourceLocation.of("immersiveengineering:"+it.name.substringAfter("models/").removeSuffix(".json")) }.toList() }
            assertEquals(names.size,10)
            NeoForgeFluidContainerModels.register("test:ie-buckets") { ImmersiveEngineeringFluidMaterials.all[it] }.use {
                val models=names.map { name -> name to requireNotNull(rig.items.loadItem(name)).also { assertNotNull(it.spriteLayers) }.load(rig.gui.context.textures) }
                rig.upload()
                val stack=ItemStack(requireNotNull(rig.session.registries.item[ResourceLocation.of("minecraft:stone")]))
                var faces=0
                for((name,model) in models) {
                    val render=requireNotNull(model).bake();assertTrue(render.isSprite(stack));assertFalse(render.isFlat(stack))
                    val capture=Capture();render.render(Vec3f.EMPTY,capture,stack,null)
                    val material=ImmersiveEngineeringFluidMaterials.all.getValue("immersiveengineering:"+name.path.removePrefix("item/").removeSuffix("_bucket"))
                    val texture=rig.gui.context.textures.static[ResourceLocation.of(material.texture.replace(":",":textures/")+".png")]
                    val fluid=capture.faces.filter { it.texture===texture };assertTrue(fluid.isNotEmpty(),name.toString())
                    assertTrue(fluid.all { it.color==RGBAColor(255,255,255,255) });faces+=fluid.size
                }
                assertTrue(faces>0);println("IE_BUCKET_NATIVE buckets=10 fluid_faces=$faces actual_png=true after_upload=true")
            }
        } finally { original.unload();framework.unload();vanilla.unload() }
    }

    @Test fun `pinned original chemical enums independently verify fifteen fluid colors and light values`() {
        val root=System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")?.let(Path::of) ?: throw SkipException("Set pinned pack")
        val target=NeoForgePackPreflight.inspect(root)
        URLClassLoader(target.sources.map { it.path.toUri().toURL() }.toTypedArray(),javaClass.classLoader).use { original ->
            var checked=0
            for((namespace,name) in listOf("mekanism" to "mekanism.common.ChemicalConstants","mekanismgenerators" to "mekanism.generators.common.GeneratorsChemicalConstants")) {
                val type=original.loadClass(name)
                for(constant in type.enumConstants) {
                    val id=namespace+":"+type.getMethod("getName").invoke(constant)
                    val argb=type.getMethod("getColor").invoke(constant) as Int
                    val material=MekanismFluidMaterials.all.getValue(id)
                    assertEquals(material.color,RGBAColor(argb shr 16 and 255,argb shr 8 and 255,argb and 255,argb ushr 24))
                    assertEquals(material.light,type.getMethod("getLightLevel").invoke(constant) as Int)
                    assertEquals(material.lighterThanAir,(type.getMethod("getDensity").invoke(constant) as Float)<0f)
                    checked++
                }
            }
            assertEquals(checked,15);println("MEKANISM_ORIGINAL_FLUID_CONSTANTS checked=$checked")
        }
    }
    private data class Face(val texture: ShaderTexture,val color: RGBAColor,val light: Int,val positions: FloatArray)
    private class Capture : BlockVertexConsumer {
        val faces=mutableListOf<Face>()
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBColor,ao: IntArray) =
            addQuad(offset,positions,uv,texture,light,tint.rgba(),ao)
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBAColor,ao: IntArray) { faces+=Face(texture,tint,light,positions.copyOf()) }
    }
}
