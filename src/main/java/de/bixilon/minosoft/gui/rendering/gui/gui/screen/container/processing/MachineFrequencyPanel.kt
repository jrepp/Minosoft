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
import de.bixilon.minosoft.gui.rendering.gui.gui.elements.input.TextInputElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties

/** Native named-resource membership editor. Every mutation waits for an authoritative snapshot. */
class MachineFrequencyPanel(gui: GUIRenderer,private val container: MachineContainer) : Element(gui) {
    private val control=requireNotNull(container.frequencyControl)
    private var mode=MachineAccessMode.PUBLIC
    private var page=0
    private var revision=-1L
    private var confirmation: MachineFrequencyIdentity?=null
    private val positions=mutableListOf<Pair<Element,Vec2f>>()
    private fun <T:Element> place(element: T,x: Float,y: Float): T {element.parent=this;positions+=element to Vec2f(x,y);return element}
    private fun button(text: String,x: Float,y: Float,width: Float,action: ()->Unit)=place(ButtonElement(guiRenderer,text){action()}.also {it.size=Vec2f(width,18f)},x,y)
    private val scope=button("List: public",0f,0f,144f) {mode=MachineAccessMode.entries[(mode.ordinal+1)%3];page=0;confirmation=null;revision=-1;update()}
    private val inputBackground=place(de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement(gui,Vec2f(96f,16f),de.bixilon.minosoft.data.text.formatting.color.RGBAColor(18,22,30,255)),0f,22f)
    private val name=place(TextInputElement(gui,maxLength=control.maximumNameLength.also {require(it in 1..128)},properties=TextRenderProperties.DEFAULT.copy(scale=.7f,allowNewLine=false),parent=this).also {it.prefSize=Vec2f(96f,14f);it.prefMaxSize=Vec2f(96f,14f);it.forceApply()},0f,23f)
    private val set=button("Set",100f,21f,44f) {if(control.setName(container,name.value,mode))name.value=""}
    private var rows: List<ButtonElement> = emptyList()
    private val previous=button("<",0f,85f,40f) {page--;revision=-1;update()}
    private val next=button(">",104f,85f,40f) {page++;revision=-1;update()}
    private val pageText=place(TextElement(gui,"1/1",background=null),48f,89f)
    private val delete=button("Delete selected",0f,107f,144f) {
        container.machineState.snapshot.frequency?.selected?.identity?.let {identity ->
            if(confirmation==identity){control.remove(container,identity);confirmation=null}else confirmation=identity
            buttons();forceApply()
        }
    }
    private val colorPrevious=button("Color <",0f,129f,70f) {control.cycleColor(container,reverse=true)}
    private val colorNext=button("Color >",74f,129f,70f) {control.cycleColor(container)}
    private val owner=place(TextElement(gui,"",background=null,properties=TextRenderProperties.DEFAULT.copy(scale=.7f,allowNewLine=false)),0f,151f)
    private val swatch=place(de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement(gui,Vec2f(14f),de.bixilon.minosoft.data.text.formatting.color.RGBAColor(0,0,0,0)),128f,151f)
    private val colorText=place(TextElement(gui,"",background=null,properties=TextRenderProperties.DEFAULT.copy(scale=.7f,allowNewLine=false)),0f,164f)
    private val selected=TextElement(gui,"Frequency: waiting",background=null,properties=TextRenderProperties.DEFAULT.copy(scale=.7f,allowNewLine=false)).also {it.parent=this}
    private val items=TextElement(gui,"",background=null,properties=TextRenderProperties.DEFAULT.copy(scale=.7f,allowNewLine=false)).also {it.parent=this}
    private val types=TextElement(gui,"",background=null,properties=TextRenderProperties.DEFAULT.copy(scale=.7f,allowNewLine=false)).also {it.parent=this}
    init {size=Vec2f(144f,184f);name.onChangeCallback={buttons();forceApply()};buttons()}
    private fun buttons() {
        val state=container.machineState.snapshot.frequency
        val owned=state?.selected?.identity?.owner==container.session.player.uuid
        set.disabled=state==null || !control.acceptsName(name.value);name.editable=state!=null;scope.disabled=state==null
        delete.disabled=!owned;delete.text=if(confirmation!=null)"Confirm delete" else "Delete selected"
        colorPrevious.disabled=!owned || state.selected.color==null;colorNext.disabled=colorPrevious.disabled
    }
    fun update(): Boolean {
        val snapshot=container.machineState.snapshot;if(snapshot.revision==revision)return false
        revision=snapshot.revision;confirmation=null
        val state=snapshot.frequency;val values=state?.options(mode).orEmpty();page=page.coerceIn(0,((values.size+1)/2-1).coerceAtLeast(0))
        for(row in rows)row.onClose();positions.removeAll {it.first in rows}
        rows=values.drop(page*2).take(2).mapIndexed {index,value ->
            val row=object:ButtonElement(guiRenderer,value.identity.name,onSubmit={control.select(container,value.identity)}) {
                private var popper: de.bixilon.minosoft.gui.rendering.gui.gui.popper.text.TextPopper?=null
                override fun onMouseEnter(position: Vec2f,absolute: Vec2f): Boolean {
                    val details="${value.identity.name}\n${value.identity.mode.name.lowercase()}\nOwner: ${value.ownerName}\n${value.identity.owner ?: "unowned"}"
                    popper=de.bixilon.minosoft.gui.rendering.gui.gui.popper.text.TextPopper(guiRenderer,absolute,details).apply {show()}
                    return super.onMouseEnter(position,absolute)
                }
                override fun onMouseLeave(): Boolean {popper?.hide();popper=null;return super.onMouseLeave()}
                override fun onClose(){popper?.hide();popper=null;super.onClose()}
            }.also {it.size=Vec2f(144f,18f);it.disabled=state?.selected?.identity==value.identity}
            place(row,0f,41f+index*21f)
        }
        scope.text="List: "+mode.name.lowercase();previous.disabled=page==0;next.disabled=(page+1)*2>=values.size
        pageText.text="${page+1}/${((values.size+1)/2).coerceAtLeast(1)}"
        val current=state?.selected
        selected.text=if(state==null)"Frequency: waiting" else "Frequency: "+(current?.identity?.name ?: "none")
        items.text=current?.let {"Items: ${MachineQuantityLabels.format(it.items.value)} / ${MachineQuantityLabels.format(it.items.capacity)}"}.orEmpty()
        types.text=current?.let {"Types: ${MachineQuantityLabels.format(it.types.value)} / ${MachineQuantityLabels.format(it.types.capacity)}"}.orEmpty()
        swatch.color=current?.color?.let {de.bixilon.minosoft.data.text.formatting.color.RGBColor(it).rgba()} ?: de.bixilon.minosoft.data.text.formatting.color.RGBAColor(0,0,0,0)
        colorText.text=current?.color?.let {"Color: #%06x".format(java.util.Locale.ROOT,it)}.orEmpty()
        val ownerName=current?.ownerName?.takeIf {it.isNotEmpty()} ?: "unknown"
        owner.text=(current?.identity?.mode?.name?.lowercase() ?: "none")+": "+if(ownerName.length<=16)ownerName else ownerName.take(15)+"…"
        buttons();forceApply();return true
    }
    fun renderSummary(offset: Vec2f,consumer: GuiVertexConsumer,options: GUIVertexOptions?) {
        selected.render(offset,consumer,options);items.render(offset+Vec2f(0f,12f),consumer,options);types.render(offset+Vec2f(0f,24f),consumer,options)
    }
    override fun tick(){name.tick()}
    override fun forceSilentApply(){cacheUpToDate=false}
    override fun forceRender(offset: Vec2f,consumer: GuiVertexConsumer,options: GUIVertexOptions?){for((element,position)in positions)element.render(offset+position,consumer,options)}
    fun getAt(position: Vec2f): Pair<Element,Vec2f>? {
        for((element,offset)in positions){if(element !is ButtonElement && element!==name)continue;val local=position-offset;if(local.x>=0f && local.y>=0f && local.x<element.size.x && local.y<element.size.y)return element to local}
        return null
    }
    override fun onClose(){for((element,_)in positions)element.onClose();selected.onClose();items.onClose();types.onClose();super.onClose()}
}
