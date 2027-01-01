/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.debug

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.recipes.RecipeRegistry
import de.bixilon.minosoft.recipes.processing.*
import java.util.concurrent.CompletableFuture

/** Bounded inspection of shared recipes, with no importer or source protocol dispatch. */
object RecipeCatalogDebugCapture {
    val DESCRIPTOR: DebugOperationDescriptor = DebugOperationDescriptor.builder("Read a bounded page of named native recipe descriptions.")
        .role(DebugOperationDescriptor.Role.CLIENT).ownerThread(DebugOperationDescriptor.OwnerThread.CLIENT_RENDER).effect(DebugOperationDescriptor.Effect.READ_ONLY)
        .requestSchema(DebugJson.MAPPER.readTree("""{"type":"object","properties":{"prefix":{"type":"string","maxLength":256},"offset":{"type":"integer","minimum":0,"maximum":65536},"limit":{"type":"integer","minimum":1,"maximum":64}},"additionalProperties":false}""") as ObjectNode)
        .responseSchema(DebugJson.MAPPER.readTree("""{"type":"object","additionalProperties":true}""") as ObjectNode)
        .restoration(DebugOperationDescriptor.Restoration.none()).attachment(DebugOperationDescriptor.Attachment.none()).build()
    fun register(registry: DebugOperationRegistry,onRender: ((RenderContext)->DebugOperationResult)->CompletableFuture<DebugOperationResult>): AutoCloseable =
        registry.register("client","recipes.inspect",DESCRIPTOR){_,body ->onRender {DebugOperationResult.json(capture(it.session.registries.recipes,body))}}
    fun capture(registry: RecipeRegistry,body: JsonNode): ObjectNode {
        if(!body.isObject || body.fieldNames().asSequence().any {it !in setOf("prefix","offset","limit")})throw DebugOperationException("invalid_request","Expected prefix, offset and limit only")
        fun integer(name: String,default: Int,range: IntRange): Int {val value=body[name] ?: return default;if(!value.isIntegralNumber || !value.canConvertToInt() || value.intValue() !in range)throw DebugOperationException("invalid_request","Invalid $name");return value.intValue()}
        val raw=body["prefix"];if(raw!=null && (!raw.isTextual || raw.textValue().length>256))throw DebugOperationException("invalid_request","Invalid prefix")
        val prefix=raw?.textValue().orEmpty();val offset=integer("offset",0,0..65536);val limit=integer("limit",16,1..64)
        val values=registry.namedSnapshot();require(values.size<=65536)
        val named=values.entries.map {it.key.toString() to it.value}.filter {it.first.startsWith(prefix)}.sortedBy {it.first}
        val page=named.drop(offset).take(limit)
        return DebugJson.MAPPER.createObjectNode().apply {
            put("schema",1);put("totalRecipes",values.size);put("total",named.size);put("offset",offset);put("returned",page.size);put("hasMore",offset+page.size<named.size)
            putArray("recipes").apply {for((id,recipe) in page)addObject().apply {
                put("id",id);put("kind",recipe.javaClass.simpleName)
                if(recipe is ProcessingRecipe){put("serializer",recipe.serializer.toString());recipe.durationTicks?.let {put("durationTicks",it)}
                    recipe.energyRequired?.let {energy ->putObject("energyRequired").apply {put("unit",energy.unit.toString());put("amount",energy.amount.toPlainString())}}
                    putArray("conversions").apply {for(conversion in recipe.conversions)addObject().apply {
                        putArray("inputs").apply {for(input in conversion.inputs)addObject().apply {when(input){
                            is ProcessInput.Items ->{put("kind","items");put("count",input.count);put("strictNbt",input.nbtCondition?.strict==true);put("alternatives",input.alternatives.size);putArray("items").apply {for(stack in input.alternatives.take(16))add(stack.item.identifier.toString())}}
                            is ProcessInput.Resource ->{put("kind","resource");put("registry",input.registry.toString());put("id",input.id.toString());put("amount",input.amount.toString())}
                            is ProcessInput.Resources ->{put("kind","resources");put("registry",input.registry.toString());put("choices",input.choices.size);put("amount",input.amount.toString())}
                            is ProcessInput.AnyOf ->{put("kind","alternatives");put("alternatives",input.alternatives.size)}
                        }}}
                        putArray("outputs").apply {for(output in conversion.outputs)addObject().apply {put("chance",output.chance);when(val product=output.product){
                            is ProcessProduct.Item ->{put("kind","item");put("item",product.stack.item.identifier.toString());put("count",product.stack.count)}
                            is ProcessProduct.Resource ->{put("kind","resource");put("registry",product.registry.toString());put("id",product.id.toString());put("amount",product.amount.toString())}
                        }}}
                    }}
                }
            }}
        }
    }
}
