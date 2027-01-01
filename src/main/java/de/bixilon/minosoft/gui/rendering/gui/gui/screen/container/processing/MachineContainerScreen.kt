/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachineRedstoneMode
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasArea
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.Pollable
import de.bixilon.minosoft.gui.rendering.gui.elements.gauge.GaugeElement
import de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.ContainerGUIFactory
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.ContainerScreen
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import java.math.BigDecimal
import java.math.BigInteger

/** Native machine presentation shares the normal container slot/action pipeline. */
class MachineContainerScreen(gui: GUIRenderer, container: MachineContainer) : ContainerScreen<MachineContainer>(gui, container, slots(container)), Pollable {
    override val customRenderer = true
    private val panelSize = Vec2f(container.layout.panelWidth.toFloat(), container.layout.panelHeight.toFloat())
    private val panel = ColorElement(gui, panelSize, RGBAColor(28, 31, 39, 255))
    private val slotBackground = ColorElement(gui, Vec2f(18.0f, 18.0f), RGBAColor(58, 64, 77, 255))
    private val slotInterior = ColorElement(gui, Vec2f(16.0f, 16.0f), RGBAColor(18, 22, 30, 255))
    private val equipmentOrigin = container.layout.equipmentSlots.takeIf { it.isNotEmpty() }?.let { slots ->
        Vec2f(slots.minOf { it.x }.toFloat() - 4f, slots.minOf { it.y }.toFloat() - 4f)
    }
    private val equipmentPanel = equipmentOrigin?.let { origin -> ColorElement(gui,
        Vec2f(container.layout.equipmentSlots.maxOf { it.x } + 20f, container.layout.equipmentSlots.maxOf { it.y } + 20f) - origin,
        RGBAColor(28, 31, 39, 255)) }
    private val heading = TextElement(gui, container.title ?: container.type.identifier.toString(), background = null)
    private val inventoryHeading = TextElement(gui, "Inventory", background = null)
    private val energy = GaugeElement(gui, Vec2f(144.0f, 5.0f), tooltip = { value, capacity ->
        val state = container.machineState.snapshot
        "${BigDecimal(value, state.energyDecimalPlaces).toPlainString()} / ${BigDecimal(capacity, state.energyDecimalPlaces).toPlainString()} ${state.energyUnit?.path.orEmpty()}" +
            (state.energyConsumptionPerTick?.let { "\nUsing ${BigDecimal(it, state.energyDecimalPlaces).toPlainString()} ${state.energyUnit?.path.orEmpty()}/tick" } ?: "")
    })
    private val progress = GaugeElement(gui, Vec2f(36.0f, 8.0f))
    private val energyText = TextElement(gui, "Energy —", background = null)
    private val outputText = TextElement(gui, "", background = null)
    private val maximumOutputText = TextElement(gui, "", background = null)
    private val environment = MachineEnvironmentPanel(gui).also { it.parent = this }
    private val ports = MachinePortPanel(gui, container).also { it.parent = this }
    private val upgrades = container.upgradeControl?.let { MachineUpgradePanel(gui, container).also { it.parent = this } }
    private val frequencies = container.frequencyControl?.let {MachineFrequencyPanel(gui,container).also {it.parent=this}}
    private val itemRouting = container.itemRoutingControl?.let {MachineItemRoutingPanel(gui,container).also {it.parent=this}}
    private var showRouting=false
    private val routingTab=ButtonElement(gui,"Transfer") {showRouting=!showRouting;routingTabLabel();forceApply()}.also {it.parent=this;it.size=Vec2f(144f,18f)}
    private fun routingTabLabel(){routingTab.text=if(showRouting)"Frequency" else "Transfer"}
    private val unfiltered=ButtonElement(gui,"Unfiltered: waiting",disabled=true) {container.itemRoutingControl?.toggleUnfiltered(container)}.also {it.parent=this;it.size=Vec2f(144f,18f)}
    private val roundRobin=ButtonElement(gui,"Round robin: waiting",disabled=true) {container.itemRoutingControl?.toggleRoundRobin(container)}.also {it.parent=this;it.size=Vec2f(144f,18f)}
    private fun frequencyOffset()=Vec2f(-148f,if(itemRouting!=null)22f else 0f)
    private val accessPolicy = container.accessPolicyControl?.let {MachineAccessPolicyPanel(gui,container).also {it.parent=this}}
    private val security = if(container.canControlSecurity) MachineSecurityPanel(gui,container).also { it.parent = this } else null
    private var showSecurity = false
    private val securityTab = ButtonElement(gui,"Access") {
        showSecurity = !showSecurity
        securityTabLabel()
        forceApply()
    }.also { it.parent = this;it.size = Vec2f(144f,18f) }
    private fun securityTabLabel() { securityTab.text = if(showSecurity && upgrades != null) "Upgrades" else "Access" }
    private fun securityVisible() = security != null && (showSecurity || upgrades == null)
    private val transfer = if (container.canControlContainerTransfer) MachineContainerTransferPanel(gui, container).also { it.parent = this } else null
    private val demand = if(container.canControlEnergyDemand) MachineEnergyDemandPanel(gui,container).also {it.parent=this} else null
    private val conversion = if(container.canControlConversion) MachineConversionPanel(gui,container).also {it.parent=this} else null
    private val chemicals = MachineChemicalPanel(gui).also { it.parent=this }
    private var showPorts = false
    private val sidebarTab = ButtonElement(gui, "Ports") {
        showPorts = !showPorts
        sidebarTabLabel()
        forceApply()
    }.also { it.parent = this; it.size = Vec2f(144f,18f) }
    private fun sidebarTabLabel() { sidebarTab.text = if (showPorts) "Resources" else "Ports" }
    private fun tabsVisible() = container.portControl != null && (chemicals.size.y > 0f || environment.size.y > 0f)
    private fun portsVisible() = container.portControl != null && (!tabsVisible() || showPorts)
    private fun resourcesVisible() = !tabsVisible() || !showPorts
    private fun sidebarBodyOffset() = Vec2f(-148f, if (tabsVisible()) 22f else 0f)

    private val redstone = ButtonElement(gui, "Redstone: waiting", disabled = true) { container.cycleRedstone() }.also { it.parent = this }
    private val previousRedstone = ButtonElement(gui, "Previous", disabled = true) { container.cycleRedstone(reverse = true) }.also { it.parent = this }
    private val disposal = ButtonElement(gui,"Discard: waiting",disabled = true) { container.cycleResourceDisposal() }.also { it.parent = this;it.size = Vec2f(144f,18f) }
    private val sorting = ButtonElement(gui, "Sorting: waiting", disabled = true) { container.toggleSorting() }.also { it.parent = this }
    private val processGauges = container.layout.processes.associate { placement ->
        placement.id to GaugeElement(gui, Vec2f(16f, 6f), tooltip = { value, capacity ->
            val issues = container.machineState.snapshot.processes.firstOrNull { it.id == placement.id }?.issues.orEmpty()
            "$value / $capacity ticks" + if (issues.isEmpty()) "" else "\n" + issues.joinToString("\n") { it.replace('_', ' ') }
        }).also { it.parent = this }
    }
    private var revision = -1L

    init {
        equipmentPanel?.parent = this
        for (element in listOf(panel, slotBackground, slotInterior, heading, inventoryHeading, energy, progress, energyText, outputText, maximumOutputText)) element.parent = this
    }

    override fun forceSilentApply() {
        super.forceSilentApply()
        cacheUpToDate = false
    }

    private fun environmentOffset() = sidebarBodyOffset() + Vec2f(0f, if (chemicals.size.y > 0f) chemicals.size.y + 4f else 0f)
    private fun redstoneOffset() = Vec2f(-148f, if(itemRouting!=null)22f else maxOf(116f, if (portsVisible()) sidebarBodyOffset().y + ports.panelHeight + 6f else environmentOffset().y + environment.size.y + 6f))

    private fun upgradesOffset() = Vec2f(container.layout.panelWidth + 4f, if(security!=null && upgrades!=null && center().y<22f)22f else 0f)
    private fun securityOffset() = upgradesOffset() + Vec2f(0f, if(upgrades == null) container.layout.equipmentSlots.maxOfOrNull { it.y + 24f } ?: 0f else 0f)
    private fun transferOffset() = redstoneOffset() + Vec2f(0f, when { container.canControlSorting -> 72f; container.canControlRedstone -> 48f; else -> 0f })
    private fun disposalOffset() = transferOffset() + Vec2f(0f,if(container.canControlContainerTransfer) 48f else 0f)
    private fun conversionOffset() = disposalOffset() + Vec2f(0f,if(container.canControlResourceDisposal)24f else 0f)
    private fun demandOffset() = conversionOffset() + Vec2f(0f, if(container.canControlConversion) 24f else 0f)
    private fun sortingOffset() = redstoneOffset() + Vec2f(0f, 48f)
    private fun energyOffset() = Vec2f(16f, container.layout.inventoryY - 22f)

    private fun center(): Vec2f {
        val origin = (size - Vec2f(panelSize.x, maxOf(panelSize.y, upgrades?.size?.y ?: 0f))) / 2f
        val sidebar = frequencies != null || container.canControlEnergyDemand || container.canControlConversion || container.canControlContainerTransfer || container.canControlRedstone || container.canControlSorting || chemicals.size.x > 0f || environment.size.x > 0f || container.portControl != null
        return if (sidebar && size.x >= panelSize.x + 156f) Vec2f(maxOf(origin.x, 152f), origin.y) else origin
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val origin = offset + center()
        super.forceRender(origin, consumer, options)
        panel.render(origin, consumer, options)
        if(itemRouting!=null)routingTab.render(origin+Vec2f(-148f,0f),consumer,options)
        if(!showRouting)frequencies?.render(origin+frequencyOffset(),consumer,options)
        itemRouting?.render(origin+Vec2f(8f,56f),consumer,options)
        if(itemRouting!=null && showRouting) {
            unfiltered.render(origin+Vec2f(-148f,74f),consumer,options)
            if(container.machineState.snapshot.itemRouting?.roundRobin!=null)roundRobin.render(origin+Vec2f(-148f,96f),consumer,options)
        }
        frequencies?.renderSummary(origin+Vec2f(8f,20f),consumer,options)
        accessPolicy?.render(origin+Vec2f(8f,18f),consumer,options)
        if(security != null && upgrades != null) securityTab.render(origin + upgradesOffset() + Vec2f(0f,-22f),consumer,options)
        if(securityVisible()) security?.render(origin + securityOffset(),consumer,options)
        else upgrades?.render(origin + upgradesOffset(), consumer, options)
        if (tabsVisible()) sidebarTab.render(origin + Vec2f(-148f,0f), consumer, options)
        if (resourcesVisible()) {
            chemicals.render(origin + sidebarBodyOffset(),consumer,options)
            environment.render(origin + environmentOffset(),consumer,options)
        }
        if (portsVisible()) ports.render(origin + sidebarBodyOffset(),consumer,options)
        equipmentPanel?.let { it.render(origin + requireNotNull(equipmentOrigin), consumer, options) }
        if (container.canControlRedstone && (itemRouting==null || showRouting)) {
            redstone.render(origin + redstoneOffset(), consumer, options)
            previousRedstone.render(origin + redstoneOffset() + Vec2f(0f, 24f), consumer, options)
        }
        transfer?.render(origin + transferOffset(), consumer, options)
        demand?.render(origin + demandOffset(), consumer, options)
        conversion?.render(origin + conversionOffset(),consumer,options)
        if(container.canControlResourceDisposal) disposal.render(origin + disposalOffset(),consumer,options)
        if (container.canControlSorting) sorting.render(origin + sortingOffset(), consumer, options)
        for (placement in container.layout.processes) processGauges.getValue(placement.id).render(origin + Vec2f(placement.x.toFloat(), placement.y.toFloat()), consumer, options)
        heading.render(origin + Vec2f(8.0f, 6.0f), consumer, options)
        if(container.layout.playerSlots>0)inventoryHeading.render(origin + Vec2f(container.layout.inventoryX.toFloat(), container.layout.inventoryY - 12f), consumer, options)
        for (area in containerElement.slots.values) {
            slotBackground.render(origin + area.start - Vec2f(1.0f, 1.0f), consumer, options)
            slotInterior.render(origin + area.start, consumer, options)
        }
        containerElement.render(origin, consumer, options)
        if (container.machineState.snapshot.progress != null) progress.render(origin + Vec2f(76.0f, 37.0f), consumer, options)
        if (processGauges.isEmpty()) outputText.render(origin + Vec2f(32.0f, 29.0f), consumer, options)
        maximumOutputText.render(origin + Vec2f(32.0f, 42.0f), consumer, options)
        if (container.machineState.snapshot.energy != null) {
            energy.render(origin + energyOffset(), consumer, options)
            energyText.render(origin + if (processGauges.isEmpty()) Vec2f(32f, 55f) else Vec2f(8f, -14f), consumer, options)
        }
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        val local=position-center()
        itemRouting?.getAt(local-Vec2f(8f,56f))?.let {return it}
        if(!showRouting)frequencies?.getAt(local-frequencyOffset())?.let {return it}
        if(itemRouting!=null) {
            for((element,offset) in listOf(routingTab to Vec2f(-148f,0f),unfiltered to Vec2f(-148f,74f),roundRobin to Vec2f(-148f,96f))) {
                if(element!==routingTab && !showRouting || element===roundRobin && container.machineState.snapshot.itemRouting?.roundRobin==null)continue
                val point=local-offset
                if(point.x>=0f && point.y>=0f && point.x<element.size.x && point.y<element.size.y)return element to point
            }
        }
        accessPolicy?.getAt(local-Vec2f(8f,18f))?.let {return it}
        if(security != null && upgrades != null) {
            val tab = local - upgradesOffset() - Vec2f(0f,-22f)
            if(tab.x >= 0f && tab.y >= 0f && tab.x < securityTab.size.x && tab.y < securityTab.size.y) return securityTab to tab
        }
        if(securityVisible()) security?.getAt(local - securityOffset())?.let { return it }
        else upgrades?.getAt(local - upgradesOffset())?.let { return it }
        transfer?.getAt(local - transferOffset())?.let { return it }
        demand?.getAt(local - demandOffset())?.let { return it }
        conversion?.getAt(local-conversionOffset())?.let {return it}
        if (container.canControlRedstone && (itemRouting==null || showRouting)) {
            val next = local - redstoneOffset()
            if (next.x >= 0f && next.y >= 0f && next.x < redstone.size.x && next.y < redstone.size.y) return redstone to next
            val previous = next - Vec2f(0f, 24f)
            if (previous.x >= 0f && previous.y >= 0f && previous.x < previousRedstone.size.x && previous.y < previousRedstone.size.y) return previousRedstone to previous
        }
        fun hit(element: Element, origin: Vec2f): Pair<Element, Vec2f>? {
            val point = local - origin
            return if (point.x >= 0f && point.y >= 0f && point.x < element.size.x && point.y < element.size.y) element to point else null
        }
        if(container.canControlResourceDisposal) hit(disposal,disposalOffset())?.let { return it }
        if (container.canControlSorting) hit(sorting, sortingOffset())?.let { return it }
        for (placement in container.layout.processes) hit(processGauges.getValue(placement.id), Vec2f(placement.x.toFloat(), placement.y.toFloat()))?.let { return it }
        if (container.machineState.snapshot.energy != null) hit(energy, energyOffset())?.let { return it }
        if (tabsVisible()) {
            val tab = local - Vec2f(-148f,0f)
            if (tab.x >= 0f && tab.y >= 0f && tab.x < sidebarTab.size.x && tab.y < sidebarTab.size.y) return sidebarTab to tab
        }
        if (portsVisible()) ports.getAt(local - sidebarBodyOffset())?.let { return it }
        if (resourcesVisible()) {
            environment.getAt(local - environmentOffset())?.let { return it }
            chemicals.getAt(local - sidebarBodyOffset())?.let { return it }
        }
        return super.getAt(local)
    }

    override fun onClose() { itemRouting?.onClose(); frequencies?.onClose(); demand?.onClose(); accessPolicy?.onClose(); upgrades?.onClose(); for (gauge in processGauges.values) gauge.onClose(); energy.onClose(); try { environment.onClose() } finally { try { chemicals.onClose() } finally { super.onClose() } } }

    override fun poll(): Boolean {
        itemRouting?.tick()
        val routingChanged=itemRouting?.update() ?: false
        frequencies?.tick()
        val frequenciesChanged=frequencies?.update() ?: false
        demand?.tick()
        accessPolicy?.tick()
        val policyChanged=accessPolicy?.update() ?: false
        val portsChanged = ports.poll()
        val upgradesChanged = upgrades?.update() ?: false
        val state = container.machineState.snapshot
        if (state.revision == revision) return routingChanged || frequenciesChanged || policyChanged || portsChanged || upgradesChanged
        revision = state.revision
        val routing=state.itemRouting
        unfiltered.disabled=routing==null;unfiltered.text="Unfiltered: "+when(routing?.allowUnfiltered){true ->"on";false ->"off";null ->"waiting"}
        roundRobin.disabled=routing?.roundRobin==null;roundRobin.text="Round robin: "+when(routing?.roundRobin){true ->"on";false ->"off";null ->"waiting"}
        demand?.update()
        security?.update()
        transfer?.update(state.containerTransferMode)
        conversion?.update(state.conversionDirection)
        disposal.disabled = state.resourceDisposalMode == null
        disposal.text = "Discard: " + when(state.resourceDisposalMode) {
            de.bixilon.minosoft.data.container.machine.MachineResourceDisposalMode.RETAIN -> "none"
            de.bixilon.minosoft.data.container.machine.MachineResourceDisposalMode.EXCESS -> "excess"
            de.bixilon.minosoft.data.container.machine.MachineResourceDisposalMode.ALL -> "all"
            null -> "waiting"
        }
        chemicals.update(state.chemicals)
        environment.update(state.tanks,state.thermal,state.fuel,state.resourceTarget,state.operating,state.scanComplete)
        sorting.disabled = state.sortingEnabled == null
        sorting.text = "Sorting: " + when (state.sortingEnabled) { true -> "on"; false -> "off"; null -> "waiting" }
        for ((id, gauge) in processGauges) {
            val operation = state.processes.firstOrNull { it.id == id }
            gauge.maximum = operation?.progress?.capacity ?: BigInteger.ONE
            gauge.value = operation?.progress?.value ?: BigInteger.ZERO
        }
        val mode = state.redstoneMode
        redstone.disabled = mode == null
        previousRedstone.disabled = mode == null
        redstone.text = "Redstone: " + when (mode) {
            MachineRedstoneMode.IGNORED -> "ignored"
            MachineRedstoneMode.HIGH -> "high"
            MachineRedstoneMode.LOW -> "low"
            MachineRedstoneMode.PULSE -> "pulse"
            null -> "waiting"
        }
        energy.maximum = state.energy?.capacity ?: BigInteger.ONE
        energy.value = state.energy?.value ?: BigInteger.ZERO
        progress.maximum = state.progress?.capacity ?: BigInteger.ONE
        progress.value = state.progress?.value ?: BigInteger.ZERO
        fun rateText(value: BigInteger): String {
            val amount = MachineQuantityLabels.format(value, state.energyDecimalPlaces)
            val symbol = if (state.energyUnit?.toString() == "minosoft:joule") "J" else state.energyUnit?.path.orEmpty()
            return "$amount $symbol/t"
        }
        outputText.text = state.energyProductionPerTick?.let { "Producing ${rateText(it)}" }
            ?: state.energyPotentialPerTick?.let { "Potential ${rateText(it)}" }
            ?: state.energyInputPerTick?.let { "Input ${rateText(it)}" } ?: ""
        maximumOutputText.text = state.maxEnergyOutputPerTick?.let { "Max output ${rateText(it)}" }
            ?: state.energyConsumptionPerTick?.let { "Using ${rateText(it)}" } ?: ""
        energyText.text = state.energy?.let {
            val value = MachineQuantityLabels.format(it.value, state.energyDecimalPlaces)
            val capacity = MachineQuantityLabels.format(it.capacity, state.energyDecimalPlaces)
            val symbol = if (state.energyUnit?.toString() == "minosoft:joule") "J" else state.energyUnit?.path.orEmpty()
            "$value / $capacity $symbol"
        } ?: "Energy —"
        return true
    }

    companion object : ContainerGUIFactory<MachineContainerScreen, MachineContainer> {
        override val clazz = MachineContainer::class
        override fun register(gui: GUIRenderer) = Unit
        override fun build(gui: GUIRenderer, container: MachineContainer) = MachineContainerScreen(gui, container)

        private fun slots(container: MachineContainer) = Int2ObjectOpenHashMap<AtlasArea>().apply {
            for (slot in container.layout.visibleSlots) {
                val start = Vec2f(slot.x.toFloat(), slot.y.toFloat())
                put(slot.id, AtlasArea(start, start + Vec2f(16.0f, 16.0f)))
            }
            for (slot in container.layout.equipmentSlots) {
                val start = Vec2f(slot.x.toFloat(), slot.y.toFloat())
                put(slot.id, AtlasArea(start, start + Vec2f(16f)))
            }
            repeat(container.layout.playerSlots) { index ->
                val start = Vec2f(container.layout.inventoryX + index % 9 * 18.0f, container.layout.inventoryY + if (index < 27) index / 9 * 18.0f else 58.0f)
                put(container.layout.machineSlots + index, AtlasArea(start, start + Vec2f(16.0f, 16.0f)))
            }
        }
    }
}
