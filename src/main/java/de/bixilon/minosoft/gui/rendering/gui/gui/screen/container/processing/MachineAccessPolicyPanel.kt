/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.machine.MachineAccessMode
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.gui.elements.input.TextInputElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

/** Owner-wide policy editor; pagination retains every acknowledged row and uses typed requests only. */
class MachineAccessPolicyPanel(gui: GUIRenderer, private val container: MachineContainer) : Element(gui) {
    private val control = requireNotNull(container.accessPolicyControl)
    private val owner = TextElement(gui,"Owner: waiting",background=null).also {it.parent=this}
    private val mode = ButtonElement(gui,"Policy: waiting",disabled=true) {
        container.machineState.snapshot.access?.let { control.selectMode(container,MachineAccessMode.entries[(it.mode.ordinal+1)%MachineAccessMode.entries.size]) }
    }.also {it.parent=this;it.size=Vec2f(120f,18f)}
    private val overrideButton = ButtonElement(gui,"Override: waiting",disabled=true) {control.toggleOverride(container)}.also {it.parent=this;it.size=Vec2f(120f,18f)}
    private val name = TextInputElement(gui,maxLength=control.maximumNameLength.also {require(it in 1..128)},properties=de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties.DEFAULT.copy(scale=.7f,allowNewLine=false),parent=this).also {it.prefSize=Vec2f(72f,14f);it.prefMaxSize=Vec2f(72f,14f);it.forceApply()}
    private val add = ButtonElement(gui,"Add",disabled=true) {if(control.addTrusted(container,name.value))name.value=""}.also {it.parent=this;it.size=Vec2f(44f,14f)}
    private data class Row(val label: TextElement,val remove: ButtonElement)
    private var rows: List<Row> = emptyList()
    private var page = 0
    private var revision = -1L
    private val previous = ButtonElement(gui,"<") {page--;revision=-1;update()}.also {it.parent=this;it.size=Vec2f(36f,18f)}
    private val next = ButtonElement(gui,">") {page++;revision=-1;update()}.also {it.parent=this;it.size=Vec2f(36f,18f)}
    private val pageLabel = TextElement(gui,"1/1",background=null).also {it.parent=this}
    init {size=Vec2f(312f,122f);name.onChangeCallback={buttons();forceApply()}}
    private fun buttons() {
        val state=container.machineState.snapshot.access
        val allowed=state?.canConfigure(container.session.player.uuid)==true
        mode.disabled=!allowed;overrideButton.disabled=!allowed;name.editable=allowed
        add.disabled=!allowed || !control.acceptsName(name.value) || state.trustedPlayers.size >= de.bixilon.minosoft.data.container.machine.MachineAccessState.MAX_TRUSTED_PLAYERS
        for(row in rows)row.remove.disabled=!allowed
    }
    fun update(): Boolean {
        val state=container.machineState.snapshot
        if(revision==state.revision)return false
        revision=state.revision
        val policy=state.access
        mode.text=policy?.let {"Policy: "+it.mode.name.lowercase()} ?: "Policy: waiting"
        overrideButton.text=policy?.let {"Override: "+if(it.overridden)"on" else "off"} ?: "Override: waiting"
        val ownerName=policy?.ownerName?.takeIf {it.isNotEmpty()} ?: if(policy?.owner==null)"unowned" else "unknown"
        owner.text="Owner: "+if(ownerName.length<=16)ownerName else ownerName.take(15)+"…"
        val trusted=policy?.trustedPlayers.orEmpty()
        page=page.coerceIn(0,((trusted.size+1)/2-1).coerceAtLeast(0))
        for(row in rows){row.label.onClose();row.remove.onClose()}
        rows=trusted.drop(page*2).take(2).mapIndexed {local,value ->
            val index=page*2+local
            Row(TextElement(guiRenderer,if(value.length<=16)value else value.take(15)+"…",background=null,properties=de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties.DEFAULT.copy(scale=.7f,allowNewLine=false)).also {it.parent=this},
                ButtonElement(guiRenderer,"Remove") {control.removeTrusted(container,index,value)}.also {it.parent=this;it.size=Vec2f(44f,18f)})
        }
        previous.disabled=page==0;next.disabled=(page+1)*2>=trusted.size
        pageLabel.text="${page+1}/${((trusted.size+1)/2).coerceAtLeast(1)}"
        buttons();forceApply();return true
    }
    override fun tick() {name.tick()}
    override fun forceSilentApply(){cacheUpToDate=false}
    override fun forceRender(offset: Vec2f,consumer: GuiVertexConsumer,options: GUIVertexOptions?) {
        owner.render(offset+Vec2f(172f,-12f),consumer,options)
        mode.render(offset,consumer,options);overrideButton.render(offset+Vec2f(0f,22f),consumer,options)
        name.render(offset+Vec2f(0f,44f),consumer,options);add.render(offset+Vec2f(76f,44f),consumer,options)
        rows.forEachIndexed {i,row ->row.label.render(offset+Vec2f(0f,64f+i*20f),consumer,options);row.remove.render(offset+Vec2f(76f,62f+i*20f),consumer,options)}
        previous.render(offset+Vec2f(0f,104f),consumer,options);pageLabel.render(offset+Vec2f(42f,108f),consumer,options);next.render(offset+Vec2f(84f,104f),consumer,options)
    }
    fun getAt(position: Vec2f): Pair<Element,Vec2f>? {
        fun hit(element: Element,x: Float,y: Float): Pair<Element,Vec2f>? {
            val local=position-Vec2f(x,y)
            return if(local.x>=0f && local.y>=0f && local.x<element.size.x && local.y<element.size.y)element to local else null
        }
        hit(mode,0f,0f)?.let {return it};hit(overrideButton,0f,22f)?.let {return it}
        hit(name,0f,44f)?.let {return it};hit(add,76f,44f)?.let {return it}
        rows.forEachIndexed {i,row ->hit(row.remove,76f,62f+i*20f)?.let {return it}}
        return hit(previous,0f,104f) ?: hit(next,84f,104f)
    }
    override fun onClose(){for(row in rows){row.label.onClose();row.remove.onClose()};name.onClose();super.onClose()}
}
