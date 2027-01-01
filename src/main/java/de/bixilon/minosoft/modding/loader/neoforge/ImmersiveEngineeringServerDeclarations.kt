/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.protocol.protocol.buffers.BoundedNetworkNbt
import de.bixilon.minosoft.protocol.protocol.buffers.InByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.recipes.ContainedResourceCondition
import de.bixilon.minosoft.recipes.Recipe
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/** Trusted server receipt, not a network synchronization or provenance authentication mechanism. */
class ImmersiveEngineeringServerDeclarations private constructor(private val delegate: ImmersiveEngineeringCraftingDeclarations,
    private val wireHashes: Map<ResourceLocation,ByteArray>) : ImmersiveEngineeringRecipeDeclarations {
    override val requiresWireValidation=true
    override fun contains(id: ResourceLocation?,type: ResourceLocation)=wireHashes.containsKey(id)
    override fun restore(id: ResourceLocation,type: ResourceLocation,recipe: Recipe)=delegate.restore(id,type,recipe)
    override fun validateWire(id: ResourceLocation,type: ResourceLocation,body: ByteArray) {
        require(body.size<=16*1024*1024)
        val header=OutByteBuffer().apply { writeVarInt(1);writeString(type.toString());writeString(id.toString()) }.toArray()
        val digest=MessageDigest.getInstance("SHA-256");digest.update(header);digest.update(body)
        require(MessageDigest.isEqual(digest.digest(),wireHashes.getValue(id))) { "Server declaration wire record differs for $id" }
    }
    companion object {
        fun read(path: Path,catalog: RemoteRegistryCatalog): ImmersiveEngineeringServerDeclarations {
            val bytes=Files.newInputStream(path).use { it.readNBytes(10*1024*1024+1) }
            return decode(bytes,catalog)
        }
        fun decode(bytes: ByteArray,catalog: RemoteRegistryCatalog): ImmersiveEngineeringServerDeclarations {
            require(bytes.size<=10*1024*1024)
            val entries=mutableMapOf<ResourceLocation,ImmersiveEngineeringCraftingDeclarations.Entry>()
            val hashes=mutableMapOf<ResourceLocation,ByteArray>()
            DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                fun count(max: Int): Int=input.readInt().also { require(it in 0..max) }
                fun id(): ResourceLocation {
                    // Exported identifiers use only ASCII, also identical in modified UTF.
                    val length=input.readUnsignedShort();require(length in 3..256 && length<=input.available())
                    val text=String(input.readNBytes(length),Charsets.US_ASCII)
                    require(text.matches(Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")))
                    return ResourceLocation.of(text)
                }
                require(input.readInt()==1) { "Unsupported server recipe declaration schema." }
                val catalogHash=input.readNBytes(32);require(catalogHash.size==32)
                require(catalogHash.joinToString("") { "%02x".format(it) }==catalog.fingerprint) { "Server declaration catalog differs." }
                repeat(count(4096)) {
                    val recipe=id();val type=id()
                    require(recipe.namespace=="immersiveengineering")
                    require(type.toString() in setOf("minecraft:crafting_shaped","minecraft:crafting_shapeless",
                        "immersiveengineering:shaped_fluid","immersiveengineering:shapeless_fluid","immersiveengineering:turn_and_copy"))
                    val width=count(3);val height=count(3);val size=count(9)
                    require(size>0 && ((width==0 && height==0) || (width>0 && height>0 && width*height==size)))
                    val result=id().toString();val output=count(127);require(output>0)
                    require(result in catalog.registries.getValue("minecraft:item"))
                    val hash=input.readNBytes(32);require(hash.size==32)
                    val conditions=mutableMapOf<Int,ContainedResourceCondition>()
                    repeat(count(size)) {
                        val slot=count(size-1);val length=count(1_048_576);require(length>0 && length<=input.available())
                        val payload=InByteBuffer(input.readNBytes(length));require(payload.readVarInt()==-1)
                        val raw=BoundedNetworkNbt.read(payload) as? Map<*,*> ?: throw IllegalArgumentException("Expected ingredient declaration compound.")
                        require(payload.offset==payload.size && raw.keys==setOf("type","value") && raw["type"]==ImmersiveEngineeringIngredients.TYPE.toString())
                        val condition=ImmersiveEngineeringIngredients.condition(raw["value"] as Map<*,*>)
                        require(conditions.putIfAbsent(slot,condition)==null) { "Duplicate declared ingredient slot." }
                    }
                    require(conditions.isNotEmpty())
                    require(entries.putIfAbsent(recipe,ImmersiveEngineeringCraftingDeclarations.Entry(type,width,height,size,result,output,conditions.toMap()))==null)
                    hashes[recipe]=hash
                }
                require(input.read()==-1) { "Trailing server recipe declarations." }
            }
            return ImmersiveEngineeringServerDeclarations(ImmersiveEngineeringCraftingDeclarations(entries.toMap()),hashes.toMap())
        }
    }
}
