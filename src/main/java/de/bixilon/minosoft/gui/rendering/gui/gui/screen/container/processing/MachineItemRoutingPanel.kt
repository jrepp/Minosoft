/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.machine.*
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement
import de.bixilon.minosoft.gui.rendering.gui.gui.elements.input.TextInputElement
import de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

/** Ghost predicates use the held cursor as a reference; no inventory action consumes it. */
class MachineItemRoutingPanel(gui: GUIRenderer,private val container: MachineContainer) : Element(gui) {
    private val control=requireNotNull(container.itemRoutingControl)
    private val positions=mutableListOf<Pair<Element,Vec2f>>()
    private var rows: List<Element> = emptyList()
    private var kind=0
    private var fuzzy=false
    private var page=0
    private var revision=-1L
    private var previewStack:de.bixilon.minosoft.data.container.stack.ItemStack?=null
    private var previewRule:MachineItemRule.Item?=null
    private var editing: Pair<Int,MachineItemFilter>?=null
    private fun <T:Element> place(element:T,x:Float,y:Float):T {element.parent=this;positions+=element to Vec2f(x,y);return element}
    private fun button(text:String,x:Float,y:Float,width:Float,height:Float=18f,action:()->Unit)=place(object:ButtonElement(guiRenderer,text,onSubmit={action()}) {
        override fun onDragMouseAction(position:Vec2f,button:de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseButtons,
            action:de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseActions,count:Int,
            draggable:de.bixilon.minosoft.gui.rendering.gui.gui.dragged.Dragged):Element {
            if(draggable is de.bixilon.minosoft.gui.rendering.gui.gui.dragged.elements.item.FloatingItem && draggable.container===container)onMouseAction(position,button,action,count)
            return this
        }
    }.also {it.size=Vec2f(width,height)},x,y)
    private val type=button("Item",0f,0f,52f) {kind=(kind+1)%3;editing=null;refresh()}
    private val background=place(ColorElement(gui,Vec2f(104f,16f),RGBAColor(18,22,30,255)),56f,1f)
    private val input=place(TextInputElement(gui,maxLength=128,properties=TextRenderProperties.DEFAULT.copy(scale=.7f,allowNewLine=false),parent=this).also {it.prefSize=Vec2f(104f,14f);it.prefMaxSize=Vec2f(104f,14f);it.forceApply()},56f,2f)
    private val matching=button("Exact",0f,20f,52f) {fuzzy=!fuzzy;refresh()}
    private val save=button("Add",56f,20f,48f) {
        val rule=draft() ?: return@button
        val selected=editing
        val filter=MachineItemFilter(selected?.second?.enabled ?: true,rule)
        val sent=if(selected==null)control.add(container,filter) else control.edit(container,selected.first,selected.second,filter)
        if(sent){editing=null;refresh()}
    }
    private val reset=button("New",108f,20f,52f) {editing=null;input.value="";refresh()}
    private val previous=button("<",0f,90f,40f,14f) {page--;revision=-1;update()}
    private val next=button(">",120f,90f,40f,14f) {page++;revision=-1;update()}
    private val pageText=place(TextElement(gui,"1/1",background=null,properties=TextRenderProperties.DEFAULT.copy(scale=.7f)),58f,93f)
    init {size=Vec2f(160f,104f);input.onChangeCallback={refresh()};refresh()}
    private fun draft(preview:Boolean=false): MachineItemRule? {
        if(kind==0) {
            val existing=editing?.second?.rule as? MachineItemRule.Item
            existing?.let {return it.copy(fuzzy=fuzzy)}
            val stack=container.floating ?: return null
            if(!preview)return control.fromStack(container,stack,fuzzy)
            if(stack!==previewStack){previewStack=stack;previewRule=control.fromStack(container,stack,false)}
            return previewRule?.copy(fuzzy=fuzzy)
        }
        val type=if(kind==1)MachineItemRule.Pattern.Kind.TAG else MachineItemRule.Pattern.Kind.NAMESPACE
        return if(control.acceptsPattern(type,input.value))MachineItemRule.Pattern(type,input.value) else null
    }
    private fun refresh() {
        val state=container.machineState.snapshot.itemRouting
        type.text=listOf("Item","Tag","Mod")[kind];matching.text=if(fuzzy)"Fuzzy" else "Exact";matching.disabled=kind!=0
        input.editable=state!=null && kind!=0
        if(kind==0) {
            val item=(editing?.second?.rule as? MachineItemRule.Item)?.item ?: container.floating?.item?.identifier
            val text=item?.toString() ?: "Hold cursor item"
            if(input.value!=text)input.value=text
        }
        val rule=draft(preview=true);val filter=rule?.let {MachineItemFilter(editing?.second?.enabled ?: true,it)}
        save.text=if(editing==null)"Add" else "Save"
        save.disabled=state==null || filter==null || editing?.second==filter || state.filters.any {it==filter} || editing==null && state.filters.size>=256
        type.disabled=state==null;reset.disabled=state==null
    }
    private fun describe(filter:MachineItemFilter)=when(val rule=filter.rule) {
        is MachineItemRule.Item ->"${rule.item} (${if(rule.fuzzy)"fuzzy" else "exact item + NBT"})"
        is MachineItemRule.Pattern ->"${rule.kind.name.lowercase()}: ${rule.value}"
    }
    fun update():Boolean {
        refresh()
        val snapshot=container.machineState.snapshot
        if(snapshot.revision==revision)return false
        revision=snapshot.revision
        val filters=snapshot.itemRouting?.filters.orEmpty()
        editing?.let {if(filters.getOrNull(it.first)!=it.second)editing=null}
        page=page.coerceIn(0,((filters.size+1)/2-1).coerceAtLeast(0))
        for(row in rows)row.onClose();positions.removeAll {it.first in rows}
        val oldSize=positions.size
        filters.drop(page*2).take(2).forEachIndexed {row,filter ->
            val index=page*2+row;val y=38f+row*26f;val details=describe(filter)
            val label=object:TextElement(guiRenderer,if(details.length>33)details.take(32)+"…" else details,background=null,properties=TextRenderProperties.DEFAULT.copy(scale=.6f,allowNewLine=false)) {
                private var popper:de.bixilon.minosoft.gui.rendering.gui.gui.popper.text.TextPopper?=null
                override fun onMouseEnter(position:Vec2f,absolute:Vec2f):Boolean {popper=de.bixilon.minosoft.gui.rendering.gui.gui.popper.text.TextPopper(guiRenderer,absolute,details).apply {show()};return super.onMouseEnter(position,absolute)}
                override fun onMouseLeave():Boolean {popper?.hide();popper=null;return super.onMouseLeave()}
                override fun onClose(){popper?.hide();popper=null;super.onClose()}
            }
            place(label,0f,y)
            button(if(filter.enabled)"On" else "Off",0f,y+9f,26f,14f) {control.edit(container,index,filter,filter.copy(enabled=!filter.enabled))}
            button("Edit",28f,y+9f,36f,14f) {
                editing=index to filter
                when(val rule=filter.rule){is MachineItemRule.Item ->{kind=0;fuzzy=rule.fuzzy};is MachineItemRule.Pattern ->{kind=if(rule.kind==MachineItemRule.Pattern.Kind.TAG)1 else 2;input.value=rule.value}}
                refresh()
            }
            button("Del",66f,y+9f,30f,14f) {control.edit(container,index,filter,null)}
            button("Up",98f,y+9f,29f,14f) {control.move(container,index,filter,MachineItemRoutingControl.Move.UP)}.disabled=index==0
            button("Down",129f,y+9f,31f,14f) {control.move(container,index,filter,MachineItemRoutingControl.Move.DOWN)}.disabled=index==filters.lastIndex
        }
        rows=positions.drop(oldSize).map {it.first}
        previous.disabled=page==0;next.disabled=(page+1)*2>=filters.size;pageText.text="${page+1}/${((filters.size+1)/2).coerceAtLeast(1)}"
        refresh();return true
    }
    override fun tick(){input.tick()}
    override fun forceSilentApply(){cacheUpToDate=false}
    override fun forceRender(offset:Vec2f,consumer:GuiVertexConsumer,options:GUIVertexOptions?){for((element,position)in positions)element.render(offset+position,consumer,options)}
    fun getAt(position:Vec2f):Pair<Element,Vec2f>? {
        for((element,offset)in positions){if(element===background || element===pageText)continue;val local=position-offset;if(local.x>=0f && local.y>=0f && local.x<element.size.x && local.y<element.size.y)return element to local};return null
    }
    override fun onClose(){for((element,_)in positions)element.onClose();super.onClose()}
}
