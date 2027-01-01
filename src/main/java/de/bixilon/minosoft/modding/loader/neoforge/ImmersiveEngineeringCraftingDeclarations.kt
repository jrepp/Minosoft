/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.core.StreamReadConstraints
import com.fasterxml.jackson.core.StreamReadFeature
import com.fasterxml.jackson.databind.json.JsonMapper
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.recipes.ContainedResourceCondition
import de.bixilon.minosoft.recipes.Ingredient
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.crafting.CraftingRuleRecipe
import de.bixilon.minosoft.recipes.crafting.ShapedRecipe
import de.bixilon.minosoft.recipes.crafting.ShapelessRecipe
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile

/** Pinned source declarations supplement lossy recipe packets; never a claim about datapack overrides. */
class ImmersiveEngineeringCraftingDeclarations internal constructor(private val entries: Map<ResourceLocation, Entry>) : ImmersiveEngineeringRecipeDeclarations {
    internal class Entry(val serializer: ResourceLocation,val width: Int,val height: Int,val size: Int,
        val result: String,val count: Int,val conditions: Map<Int,ContainedResourceCondition>)

    override fun contains(id: ResourceLocation?,type: ResourceLocation): Boolean = entries[id]?.serializer==type

    override fun restore(id: ResourceLocation,type: ResourceLocation,recipe: Recipe): Recipe {
        val entry=entries.getValue(id)
        require(entry.serializer==type) { "Source recipe serializer mismatch: $id" }
        fun ingredients(values: Array<Ingredient>): Array<Ingredient> {
            require(values.size==entry.size) { "Source recipe ingredient layout mismatch: $id" }
            return Array(values.size) { index ->
                val old=values[index]
                entry.conditions[index]?.let { Ingredient(old.stacks.copyOf(),old.nbtCondition,it) } ?: old
            }
        }
        fun base(value: Recipe): Recipe = when(value) {
            is ShapedRecipe -> {
                require(value.width==entry.width && value.height==entry.height)
                require(value.result?.item?.identifier.toString()==entry.result && value.result?.count==entry.count)
                ShapedRecipe(value.width,value.height,value.group,value.category,ingredients(value.ingredients),value.result,value.showNotification)
            }
            is ShapelessRecipe -> {
                require(entry.width==0 && entry.height==0)
                require(value.result?.item?.identifier.toString()==entry.result && value.result?.count==entry.count)
                ShapelessRecipe(value.group,value.category,ingredients(value.ingredients),value.result)
            }
            else -> throw IllegalArgumentException("Unsupported source crafting base: $id")
        }
        return if(recipe is CraftingRuleRecipe) {
            CraftingRuleRecipe(recipe.serializer,base(requireNotNull(recipe.base)),recipe.suppressRemainders,recipe.copySlots,
                recipe.nbtKeyPattern,recipe.quarterTurn,recipe.eighthTurn,recipe.damagedTool,recipe.dyedTarget,recipe.colorNbtKey,false)
        } else base(recipe)
    }

    companion object {
        private const val SHA256="7eda369d291b36b38e06879216ebf886d4313b2d2c0c06514716714660045795"
        private val json=JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build().apply {
            factory.setStreamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(16).maxStringLength(512).maxNumberLength(32).build())
        }
        fun read(artifact: Path): ImmersiveEngineeringCraftingDeclarations {
            require(Files.size(artifact)==13_774_359L) { "Unexpected IE artifact size." }
            val digest=MessageDigest.getInstance("SHA-256")
            Files.newInputStream(artifact).use { input -> val buffer=ByteArray(8192);while(true) {
                val count=input.read(buffer);if(count<0) break;digest.update(buffer,0,count)
            } }
            require(digest.digest().joinToString("") { "%02x".format(it) }==SHA256) { "Unexpected IE artifact hash." }
            val result=mutableMapOf<ResourceLocation,Entry>()
            ZipFile(artifact.toFile()).use { zip ->
                val files=zip.entries();var count=0;var total=0
                while(files.hasMoreElements()) {
                    val file=files.nextElement();require(++count<=65_536)
                    val prefix="data/immersiveengineering/recipes/"
                    if(!file.name.startsWith(prefix) || !file.name.endsWith(".json")) continue
                    val bytes=zip.getInputStream(file).use { it.readNBytes(65_537) };require(bytes.size<=65_536)
                    total=Math.addExact(total,bytes.size);require(total<=8*1024*1024)
                    val raw=json.readValue(bytes,Map::class.java)
                    val type=ResourceLocation.of(raw["type"] as String)
                    val data=(raw["value"] as? Map<*,*>) ?: raw
                    val keys=data["key"] as? Map<*,*>
                    val inputs=data["ingredients"] as? List<*>
                    fun condition(value: Any?): ContainedResourceCondition? {
                        val ingredient=value as? Map<*,*> ?: return null
                        if(ingredient["type"]!=ImmersiveEngineeringIngredients.TYPE.toString()) return null
                        require(ingredient.keys==setOf("type","value"))
                        return ImmersiveEngineeringIngredients.condition(ingredient["value"] as Map<*,*>)
                    }
                    val conditions=mutableMapOf<Int,ContainedResourceCondition>()
                    var width=0;var height=0;var size=0
                    if(keys!=null) {
                        val rows=(data["pattern"] as List<*>).map { it as String }
                        require(rows.size in 1..3 && rows.all { it.length in 1..3 && it.length==rows[0].length })
                        val trimmed=rows.dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }
                        if(trimmed.isEmpty()) continue
                        val left=trimmed.minOf { it.indexOfFirst { c -> c!=' ' } .let { x -> if(x<0) it.length else x } }
                        val right=trimmed.maxOf { it.indexOfLast { c -> c!=' ' } }
                        width=right-left+1;height=trimmed.size;size=width*height
                        trimmed.forEachIndexed { y,row -> for(x in 0 until width) {
                            condition(keys[row[left+x].toString()])?.let { conditions[y*width+x]=it }
                        } }
                    } else if(inputs!=null) {
                        require(inputs.size in 1..9);size=inputs.size
                        inputs.forEachIndexed { index,value -> condition(value)?.let { conditions[index]=it } }
                    }
                    if(conditions.isEmpty()) continue
                    require(type.toString() in setOf("minecraft:crafting_shaped","minecraft:crafting_shapeless",
                        "immersiveengineering:shaped_fluid","immersiveengineering:shapeless_fluid","immersiveengineering:turn_and_copy"))
                    val output=data["result"] as Map<*,*>
                    val id=ResourceLocation.of("immersiveengineering:"+file.name.removePrefix(prefix).removeSuffix(".json"))
                    require(result.putIfAbsent(id,Entry(type,width,height,size,output["item"] as String,
                        (output["count"] as? Int) ?: 1,conditions.toMap()))==null)
                }
            }
            require(result.size==15) { "Pinned IE fluid declaration inventory changed." }
            return ImmersiveEngineeringCraftingDeclarations(result.toMap())
        }
    }
}
