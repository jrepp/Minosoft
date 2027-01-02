/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachineLayout
import de.bixilon.minosoft.data.container.machine.MachineSlot
import de.bixilon.minosoft.data.container.machine.MachineEquipmentSlot
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.ChatComponent
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.protocol.buffers.BoundedNetworkNbt
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import java.math.BigDecimal
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicReference

/** Targeted source edge: framework envelope and tracker IDs end here. */
class NeoForgeMachineAdapter(private val catalog: RemoteRegistryCatalog, private val generatorLimits: GeneratorLimits, private val protection: (PlaySession) -> Boolean? = { null }) {
    class GeneratorLimits(
        val solar: (PlaySession) -> Long = { error("Synchronized Solar Generator config is unavailable.") },
        val heat: (PlaySession) -> MekanismHeatConfigurations.Limits = { error("Synchronized Heat Generator config is unavailable.") },
        val advancedSolar: (PlaySession) -> java.math.BigInteger = { error("Synchronized Advanced Solar Generator config is unavailable.") },
        val bio: (PlaySession) -> MekanismBioGeneratorConfigurations.Limits = { error("Synchronized Bio Generator config is unavailable.") },
        val gas: (PlaySession) -> MekanismGasGeneratorConfigurations.Limits = { error("Synchronized Gas Generator config is unavailable.") },
        val wind: (PlaySession) -> MekanismWindConfigurations.Limits = { error("Synchronized Wind Generator config is unavailable.") },
    )
    constructor(catalog: RemoteRegistryCatalog, solarCapacity: (PlaySession) -> Long = { error("Synchronized generator config is unavailable.") }) :
        this(catalog, GeneratorLimits(solar = solarCapacity))
    private val generators = catalog.mods.containsKey("mekanismgenerators")
    private fun supports(menu: ResourceLocation) = menu in QIO_FREQUENCY_MENUS || menu == CENTRIFUGE || menu == SOLAR_ACTIVATOR || menu == PLENISHER || menu == PUMP || menu in HEATERS || menu == COMBINER || menu == LIQUIFIER || menu in PIGMENT_PROCESSORS || menu in CONVERSION_MACHINES || menu in ORE_PROCESSORS || menu in CHEMICAL_PROCESSORS || menu in ELECTRIC_MACHINES || menu in GAS_MACHINES || menu == SECURITY_DESK || menu == SEPARATOR || menu == SAWMILL || menu == INFUSER || menu == ENERGY_CUBE || menu == FLUID_TANK || menu == CHEMICAL_TANK || menu == MekanismFactoryDefinition.MENU || generators && (menu in SOLAR_MACHINES || menu == HEAT || menu == WIND || menu == GAS_GENERATOR || menu == BIO_GENERATOR)
    /** In 10.7 all of them are in one registry. */
    private val families = if ("mekanism:chemical" in catalog.registries) listOf("mekanism:chemical") else listOf("mekanism:gas", "mekanism:infuse_type", "mekanism:pigment", "mekanism:slurry")
    private fun chemicals(family: String, ids: Map<String, Map<Int, ResourceLocation>>? = null): Map<Int, ResourceLocation> {
        val name = if (family in catalog.registries) family else "mekanism:chemical"
        return ids?.get(name) ?: catalog.registries.getValue(name).entries.associate { it.value to ResourceLocation.of(it.key) }
    }
    private val fluids = catalog.registries["minecraft:fluid"].orEmpty().entries.associate { it.value to ResourceLocation.of(it.key) }
    private val menus = catalog.registries.getValue("minecraft:menu").entries.associate { it.value to ResourceLocation.of(it.key) }
    private val states = WeakHashMap<MachineContainer, MekanismMachineProperties>()
    private data class Observation(val container: WeakReference<MachineContainer>?, val details: Map<String, Any?>)
    private val latest = AtomicReference(Observation(null, emptyMap()))

    fun snapshot(): Map<String, Any?> {
        val observation = latest.get()
        val container = observation.container?.get() ?: return observation.details
        val state = container.machineState.snapshot
        val ports = container.portControl?.snapshot(container)
        return observation.details + mapOf("revision" to state.revision, "conversionDirection" to state.conversionDirection?.name, "accessPolicy" to state.access?.takeIf { container.accessPolicyControl != null }?.let { mapOf("owner" to it.owner?.toString(),"ownerName" to it.ownerName,"mode" to it.mode.name,"overridden" to it.overridden,"trustedPlayers" to it.trustedPlayers,"canConfigure" to it.canConfigure(container.session.player.uuid)) }, "security" to state.security?.let { mapOf("mode" to it.mode.name,"owner" to it.owner?.toString(),"ownerName" to it.ownerName,"canConfigure" to it.canConfigure(container.session.player.uuid),"effectiveMode" to it.effectiveMode?.name,"policyOverridden" to it.policyOverridden,"protectionEnabled" to it.protectionEnabled,"policyMode" to state.access?.mode?.name,"policyRequestedOverride" to state.access?.overridden) }, "itemRouting" to state.itemRouting?.let {routing ->mapOf("allowUnfiltered" to routing.allowUnfiltered,"roundRobin" to routing.roundRobin,"filters" to routing.filters.map {filter ->mapOf("enabled" to filter.enabled,"kind" to when(val rule=filter.rule){is de.bixilon.minosoft.data.container.machine.MachineItemRule.Item ->"ITEM";is de.bixilon.minosoft.data.container.machine.MachineItemRule.Pattern ->rule.kind.name},"target" to when(val rule=filter.rule){is de.bixilon.minosoft.data.container.machine.MachineItemRule.Item ->rule.item.toString();is de.bixilon.minosoft.data.container.machine.MachineItemRule.Pattern ->rule.value},"fuzzy" to (filter.rule as? de.bixilon.minosoft.data.container.machine.MachineItemRule.Item)?.fuzzy)})}, "frequency" to state.frequency?.let {frequencies ->mapOf("selected" to frequencies.selected?.let {frequency ->mapOf("name" to frequency.identity.name,"owner" to frequency.identity.owner?.toString(),"mode" to frequency.identity.mode.name,"color" to frequency.color,"items" to frequency.items.value.toString(),"itemCapacity" to frequency.items.capacity.toString(),"types" to frequency.types.value.toString(),"typeCapacity" to frequency.types.capacity.toString())},"lists" to de.bixilon.minosoft.data.container.machine.MachineAccessMode.entries.associate {mode ->mode.name to frequencies.options(mode).map {it.identity.name}})}, "scanComplete" to state.scanComplete, "operating" to state.operating, "resourceTarget" to state.resourceTarget?.let { mapOf("domain" to it.domain.toString(), "resource" to it.resource?.toString()) }, "productionJoulesPerTick" to state.energyProductionPerTick?.let { BigDecimal(it, 4).toPlainString() }, "open" to (container.session.player.items.opened === container), "slots" to slots(container),
            "ports" to ports?.let { config -> mapOf("domain" to config.domain.toString(), "sides" to de.bixilon.minosoft.data.container.machine.MachinePortSide.entries.associate { side -> side.name.lowercase() to config.modes[side.ordinal].name.lowercase() }) },
            "portDomains" to container.portControl?.configurations(container)?.map { config -> mapOf("domain" to config.domain.toString(), "kind" to config.kind.name, "ejecting" to container.portControl.ejection(container,config.domain),
                "sides" to de.bixilon.minosoft.data.container.machine.MachinePortSide.entries.mapIndexed { index,side -> mapOf("side" to side.name,"mode" to config.modes[index].name,"role" to config.roles[index].name, "configurable" to (side in config.configurableSides)) }) })
    }

    private fun slots(container: MachineContainer): Map<String, Any?> = container.lock.locked {
        (0 until container.layout.machineSlots).associate { index -> index.toString() to container.items[index]?.let { mapOf("item" to it.item.identifier.toString(), "count" to it.count) } }
    }

    fun register(owner: String, cubeTier: (PlaySession, String) -> MekanismEnergyCubeConfigurations.Tier = { _, _ -> error("Synchronized energy cube tiers are unavailable.") }): AutoCloseable =
        register(owner, cubeTier) { _, _ -> error("Synchronized fluid tank tiers are unavailable.") }

    fun register(owner: String, cubeTier: (PlaySession, String) -> MekanismEnergyCubeConfigurations.Tier,
        fluidCapacity: (PlaySession, String) -> Int): AutoCloseable = register(owner,cubeTier,fluidCapacity) { _,_ -> error("Synchronized chemical tank tiers are unavailable.") }

    fun register(owner: String, cubeTier: (PlaySession, String) -> MekanismEnergyCubeConfigurations.Tier,
        fluidCapacity: (PlaySession, String) -> Int, chemicalCapacity: (PlaySession, String) -> Long): AutoCloseable {
        val scope = ModRegistrationScope()
        val commands = MekanismMachineCommands({ container -> synchronized(states) { states.containsKey(container) } },
            { container, definition -> synchronized(states) { states[container]?.trackUpgrades(definition) ?: false } },
            { container, definition -> synchronized(states) { states[container]?.trackEjection(definition) ?: false } })
        try {
            scope.own(AutoCloseable {
                commands.close()
                val containers = synchronized(states) { states.keys.toList().also { states.clear() } }
                for (container in containers) {
                    if (container.session.player.items.opened === container) container.session.player.items.opened = null
                    container.close(force = true)
                }
                latest.set(Observation(null, emptyMap()))
            })
            scope.own(ClientPayloadChannels.register(owner, ResourceLocation.of("neoforge:advanced_open_screen")) { context ->
                open(context.session, PlayInByteBuffer(context.copyPayload(), context.session), cubeTier, fluidCapacity, chemicalCapacity, commands)
            })
            scope.own(ClientPayloadChannels.register(owner, ResourceLocation.of("mekanism:update_container")) { context ->
                update(context.session, PlayInByteBuffer(context.copyPayload(), context.session))
            })
            scope.own(MekanismMachineActivity.register { event ->
                val container = event.session.player.items.opened as? MachineContainer ?: return@register
                if (container.type.identifier !in ACTIVITY_MENUS || container.position?.chunkPosition != event.update.chunk.position) return@register
                synchronized(states) {
                    states[container]?.refresh()?.let { container.machineState.update(MekanismSecurityPolicy.normalize(it,protection(event.session))) }
                }
            })
            return scope
        } catch (failure: Throwable) {
            try { scope.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }

    private fun open(session: PlaySession, buffer: PlayInByteBuffer, cubeTier: (PlaySession, String) -> MekanismEnergyCubeConfigurations.Tier,
                     fluidCapacity: (PlaySession, String) -> Int, chemicalCapacity: (PlaySession, String) -> Long, commands: MekanismMachineCommands) {
        NeoForgeRelease.requireSupported(session.version.name)
        val window = buffer.readVarInt()
        require(window in 1..255) { "Invalid machine window ID." }
        val ids=session.registries.remoteRegistryIds
        require(ids==null || ids.sourceFingerprint==catalog.fingerprint) { "Machine registry generation does not match the adapter." }
        val registryIds=ids?.resources
        val menu = requireNotNull((registryIds?.get("minecraft:menu") ?: menus)[buffer.readVarInt()]) { "Unknown remote menu ID." }
        require(supports(menu)) { "Unsupported NeoForge machine menu: $menu" }
        val title = ChatComponent.of(BoundedNetworkNbt.read(buffer), session.language, null, restricted = true)
        require(buffer.readVarInt() == 8) { "Unexpected machine context length." }
        val position = buffer.readBlockPosition()
        require(buffer.offset == buffer.size) { "Trailing open-screen bytes." }
        val block = session.world[position]?.block?.identifier
        val factory = if (menu == MekanismFactoryDefinition.MENU) MekanismFactoryDefinition.DEFINITIONS[block] else null
        require(if (menu == ENERGY_CUBE) block in CUBE_BLOCKS else if (menu == FLUID_TANK) block in FLUID_TANK_BLOCKS else if (menu == CHEMICAL_TANK) block in CHEMICAL_TANK_BLOCKS else if (menu == MekanismFactoryDefinition.MENU) factory != null else block == menu) { "Machine context does not identify the requested loaded machine." }
        val layout = factory?.layout ?: when (menu) { in QIO_TRANSFER_MENUS -> QIO_TRANSFER_LAYOUT; QIO_DRIVE_ARRAY -> QIO_DRIVE_LAYOUT; CENTRIFUGE -> CENTRIFUGE_LAYOUT; SOLAR_ACTIVATOR -> SOLAR_ACTIVATOR_LAYOUT; PUMP, PLENISHER -> FLUID_DEVICE_LAYOUT; FUELWOOD_HEATER -> FUELWOOD_LAYOUT; RESISTIVE_HEATER -> RESISTIVE_LAYOUT; COMBINER -> GAS_LAYOUT; LIQUIFIER -> if (Mekanism21.active(session)) LIQUIFIER_21_LAYOUT else LIQUIFIER_LAYOUT; PIGMENT_EXTRACTOR -> OXIDIZER_LAYOUT; PIGMENT_MIXER -> CHEMICAL_INFUSER_LAYOUT; PAINTING -> PAINTING_LAYOUT; ROTARY -> ROTARY_LAYOUT; REACTION -> REACTION_LAYOUT; DISSOLUTION -> DISSOLUTION_LAYOUT; WASHER -> WASHER_LAYOUT; CRYSTALLIZER -> CRYSTALLIZER_LAYOUT; OXIDIZER -> OXIDIZER_LAYOUT; CHEMICAL_INFUSER -> CHEMICAL_INFUSER_LAYOUT; SECURITY_DESK -> SECURITY_DESK_LAYOUT; SEPARATOR -> SEPARATOR_LAYOUT; SAWMILL -> SAWMILL_LAYOUT; ENERGY_CUBE -> CUBE_LAYOUT; FLUID_TANK -> TANK_LAYOUT; CHEMICAL_TANK -> CHEMICAL_TANK_LAYOUT; in SOLAR_MACHINES, WIND -> SOLAR_LAYOUT; HEAT, GAS_GENERATOR, BIO_GENERATOR -> HEAT_LAYOUT; INFUSER -> CHEMICAL_LAYOUT; in GAS_MACHINES -> GAS_LAYOUT; else -> LAYOUT }
        val properties = if (factory != null) MekanismFactoryProperties(factory,
            if (factory.gas) chemicals("mekanism:gas", registryIds) else chemicals("mekanism:infuse_type", registryIds)) else when (menu) {
            in QIO_TRANSFER_MENUS -> MekanismQIOTransferProperties(menu==QIO_EXPORTER)
            QIO_DRIVE_ARRAY -> MekanismQIODriveProperties()
            CENTRIFUGE -> MekanismCentrifugeProperties(chemicals("mekanism:gas", registryIds))
            SOLAR_ACTIVATOR -> MekanismSolarActivationProperties(chemicals("mekanism:gas", registryIds)) {
                session.world[position]?.properties?.entries?.any { it.key.name == "active" && it.value.toString() == "true" } == true
            }
            PLENISHER -> MekanismPlenisherProperties(registryIds?.get("minecraft:fluid") ?: fluids)
            PUMP -> MekanismPumpProperties(registryIds?.get("minecraft:fluid") ?: fluids)
            in HEATERS -> MekanismHeaterProperties(menu == RESISTIVE_HEATER)
            COMBINER -> MekanismElectricMachineProperties(secondaryInput=true)
            LIQUIFIER -> MekanismLiquifierProperties(registryIds?.get("minecraft:fluid") ?: fluids, Mekanism21.active(session))
            in PIGMENT_PROCESSORS -> MekanismPigmentProcessingProperties(chemicals("mekanism:pigment", registryIds),when(menu){PIGMENT_EXTRACTOR -> MekanismPigmentProcessingProperties.Process.EXTRACTING; PIGMENT_MIXER -> MekanismPigmentProcessingProperties.Process.MIXING; else -> MekanismPigmentProcessingProperties.Process.PAINTING})
            in CONVERSION_MACHINES -> MekanismConversionReactionProperties(chemicals("mekanism:gas", registryIds),registryIds?.get("minecraft:fluid") ?: fluids,menu==ROTARY)
            in ORE_PROCESSORS -> MekanismOreRefiningProperties(when(menu) {DISSOLUTION -> MekanismOreRefiningProperties.Process.DISSOLUTION; WASHER -> MekanismOreRefiningProperties.Process.WASHING; else -> MekanismOreRefiningProperties.Process.CRYSTALLIZING},
                (families+"minecraft:fluid").associateWith {name ->registryIds?.get(name) ?: catalog.registries.getValue(name).entries.associate {it.value to ResourceLocation.of(it.key)}})
            in CHEMICAL_PROCESSORS -> MekanismChemicalProcessingProperties(chemicals("mekanism:gas", registryIds),menu == CHEMICAL_INFUSER)
            SECURITY_DESK -> MekanismSecurityDeskProperties()
            CHEMICAL_TANK -> MekanismChemicalTankProperties(chemicalCapacity(session,requireNotNull(block).path.removeSuffix("_chemical_tank")),
                families.associateWith { name ->
                    registryIds?.get(name) ?: catalog.registries.getValue(name).entries.associate { it.value to ResourceLocation.of(it.key) }
                },block.path == "creative_chemical_tank")
            FLUID_TANK -> MekanismFluidTankProperties(fluidCapacity(session, requireNotNull(block).path.removeSuffix("_fluid_tank")), registryIds?.get("minecraft:fluid") ?: fluids)
            ENERGY_CUBE -> MekanismEnergyCubeProperties(cubeTier(session, requireNotNull(block).path.removeSuffix("_energy_cube")))
            SOLAR -> MekanismSolarProperties(generatorLimits.solar(session))
            ADVANCED_SOLAR -> MekanismSolarProperties(generatorLimits.advancedSolar(session))
            WIND -> MekanismWindProperties(generatorLimits.wind(session))
            HEAT -> MekanismHeatProperties(generatorLimits.heat(session), registryIds?.get("minecraft:fluid") ?: fluids)
            BIO_GENERATOR -> MekanismBioGeneratorProperties(generatorLimits.bio(session), registryIds?.get("minecraft:fluid") ?: fluids) {
                session.world[position]?.properties?.entries?.any { it.key.name == "active" && it.value.toString() == "true" } == true
            }
            GAS_GENERATOR -> MekanismGasGeneratorProperties(generatorLimits.gas(session), chemicals("mekanism:gas", registryIds))
            INFUSER -> MekanismChemicalMachineProperties(chemicals("mekanism:infuse_type", registryIds))
            in GAS_MACHINES -> MekanismChemicalMachineProperties(chemicals("mekanism:gas", registryIds),gas=true)
            SEPARATOR -> MekanismSeparatorProperties(chemicals("mekanism:gas", registryIds), registryIds?.get("minecraft:fluid") ?: fluids)
            SAWMILL -> MekanismElectricMachineProperties(secondaryOutput = true)
            else -> MekanismElectricMachineProperties()
        }
        val type = MachineContainer.type(menu, layout)
        val container = MachineContainer(session, type, title, window, layout, position, if (menu == QIO_DRIVE_ARRAY || menu == FLUID_TANK || menu == SECURITY_DESK || menu == FUELWOOD_HEATER) null else commands::cycleRedstone, commands.ports.takeIf { menu == ENERGY_CUBE || block in MekanismProcessorBlockEntity.BLOCKS }, commands::toggleSorting.takeIf { factory != null }, blockIdentifier = block,
            upgradeControl = commands.upgrades.takeIf { MekanismUpgradeDefinition.forBlock(requireNotNull(block)) != null },
            containerTransferRequest = if (menu == FLUID_TANK) commands::cycleContainerTransfer else null,
            accessPolicyControl = if(menu == SECURITY_DESK) commands.policy else null,
            frequencyControl = if(menu in QIO_FREQUENCY_MENUS) commands.frequencies else null,
            itemRoutingControl = if(menu in QIO_TRANSFER_MENUS) commands.itemRouting else null,
            energyDemandRequest = if(menu == RESISTIVE_HEATER) commands::setEnergyDemand else null,
            conversionRequest = if(menu==ROTARY) commands::cycleConversion else null,
            securityRequest = if(menu == SECURITY_DESK) null else commands::cycleSecurity,
            resourceDisposalRequest = if(menu == CHEMICAL_TANK && block?.path != "creative_chemical_tank") commands::cycleResourceDisposal else null)
        synchronized(states) { states[container] = properties }
        session.player.items.containers[window] = container
        session.player.items.opened = container
        latest.set(Observation(WeakReference(container), mapOf("menu" to menu.toString(), "window" to window, "synchronized" to false)))
        Log.log(LogMessageType.MOD_LOADING, LogLevels.INFO) { "NEOFORGE_MACHINE_OPENED menu=$menu window=$window position=$position" }
    }

    private fun update(session: PlaySession, buffer: PlayInByteBuffer) {
        NeoForgeRelease.requireSupported(session.version.name)
        val window = if (Mekanism21.active(session)) buffer.readShort().toInt() else buffer.readUnsignedByte()
        val container = session.player.items.opened as? MachineContainer ?: return
        if (container.id != window || !supports(container.type.identifier)) return
        val state = synchronized(states) {
            val wire = states[container] ?: return
            MekanismSecurityPolicy.normalize(wire.update(buffer) ?: return, protection(session)).let { if (Mekanism21.active(session)) merged(it) else it }.also { container.machineState.update(it) }
        }
        latest.set(Observation(WeakReference(container), mapOf("menu" to container.type.identifier.toString(), "window" to window, "synchronized" to true,
            "revision" to state.revision, "energyJoules" to state.energy?.let { BigDecimal(it.value, 4).toPlainString() },
            "energyDomain" to state.energyQuantityUnit?.domain?.toString(),
            "energyReferenceUnit" to state.energyQuantityUnit?.referenceUnit?.toString(),
            "energyQuantumNumerator" to state.energyQuantityUnit?.numerator?.toString(),
            "energyQuantumDenominator" to state.energyQuantityUnit?.denominator?.toString(),
            "capacityJoules" to state.energy?.let { BigDecimal(it.capacity, 4).toPlainString() },
            "consumptionJoulesPerTick" to state.energyConsumptionPerTick?.let { BigDecimal(it, 4).toPlainString() },
            "inputJoulesPerTick" to state.energyInputPerTick?.let { BigDecimal(it, 4).toPlainString() },
            "potentialJoulesPerTick" to state.energyPotentialPerTick?.let { BigDecimal(it, 4).toPlainString() },
            "productionJoulesPerTick" to state.energyProductionPerTick?.let { BigDecimal(it, 4).toPlainString() },
            "maximumOutputJoulesPerTick" to state.maxEnergyOutputPerTick?.let { BigDecimal(it, 4).toPlainString() },
            "containerTransferMode" to state.containerTransferMode?.name,
            "resourceDisposalMode" to state.resourceDisposalMode?.name,
            "tanks" to state.tanks.map { mapOf("id" to it.id, "fluid" to it.fluid?.toString(), "amount" to it.amount, "capacity" to it.capacity) },
            "fuel" to state.fuel?.let { mapOf("remainingTicks" to it.value, "maximumTicks" to it.capacity) },
            "energyDemandJoulesPerTick" to state.energyDemand?.let { BigDecimal(it.value, 4).toPlainString() },
            "thermal" to state.thermal?.let { mapOf("temperatureKelvin" to it.temperatureKelvin, "transferKelvinPerTick" to it.transferKelvinPerTick, "environmentKelvinPerTick" to it.environmentKelvinPerTick) },
            "chemicals" to state.chemicals.map { mapOf("id" to it.id,"domain" to it.domain.toString(),"chemical" to it.chemical?.toString(),"amount" to it.amount,"capacity" to it.capacity) },
            "processes" to state.processes.map { mapOf("id" to it.id, "progress" to it.progress.value, "requiredTicks" to it.progress.capacity, "issues" to it.issues) },
            "upgrades" to state.upgrades?.let { upgrades -> mapOf("progress" to upgrades.progress.value, "requiredTicks" to upgrades.progress.capacity,
                "entries" to upgrades.entries.map { mapOf("id" to it.id.toString(), "installed" to it.installed, "maximum" to it.maximum) }) },
            "sortingEnabled" to state.sortingEnabled,
            "redstoneMode" to state.redstoneMode?.name, "progress" to state.progress?.value, "requiredTicks" to state.progress?.capacity, "properties" to state.properties)))
    }

    private fun merged(state: MachineScreenSnapshot) = state.copy(chemicals = state.chemicals.map { it.copy(domain = Mekanism21.CHEMICAL) })

    companion object {
        val QIO_DRIVE_ARRAY = ResourceLocation.of("mekanism:qio_drive_array")
        val QIO_IMPORTER=ResourceLocation.of("mekanism:qio_importer")
        val QIO_EXPORTER=ResourceLocation.of("mekanism:qio_exporter")
        val QIO_TRANSFER_MENUS=setOf(QIO_IMPORTER,QIO_EXPORTER)
        val QIO_FREQUENCY_MENUS=QIO_TRANSFER_MENUS+QIO_DRIVE_ARRAY
        private val QIO_TRANSFER_LAYOUT=MachineLayout(2,emptyList(),panelHeight=248,inventoryY=174)
        private val QIO_DRIVE_LAYOUT = MachineLayout(12,List(12){index ->MachineSlot(index,34+index%6*18,70+index/6*18)},panelHeight=214,inventoryY=130)
        // These exact three subclasses share inventory and tracker construction upstream.
        internal val ELECTRIC_MACHINES = setOf("energized_smelter", "crusher", "enrichment_chamber")
            .mapTo(hashSetOf()) { ResourceLocation.of("mekanism:$it") }
        internal val GAS_MACHINES = setOf("osmium_compressor", "purification_chamber", "chemical_injection_chamber")
            .mapTo(hashSetOf()) { ResourceLocation.of("mekanism:$it") }
        internal val SEPARATOR = ResourceLocation.of("mekanism:electrolytic_separator")
        internal val SAWMILL = ResourceLocation.of("mekanism:precision_sawmill")
        internal val INFUSER = ResourceLocation.of("mekanism:metallurgic_infuser")
        internal val HEAT = ResourceLocation.of("mekanismgenerators:heat_generator")
        internal val SOLAR = ResourceLocation.of("mekanismgenerators:solar_generator")
        internal val ADVANCED_SOLAR = ResourceLocation.of("mekanismgenerators:advanced_solar_generator")
        private val SOLAR_MACHINES = setOf(SOLAR, ADVANCED_SOLAR)
        internal val BIO_GENERATOR = ResourceLocation.of("mekanismgenerators:bio_generator")
        internal val GAS_GENERATOR = ResourceLocation.of("mekanismgenerators:gas_burning_generator")
        internal val WIND = ResourceLocation.of("mekanismgenerators:wind_generator")
        internal val ROTARY = ResourceLocation.of("mekanism:rotary_condensentrator")
        internal val REACTION = ResourceLocation.of("mekanism:pressurized_reaction_chamber")
        internal val CONVERSION_MACHINES = setOf(ROTARY,REACTION)
        internal val CENTRIFUGE = ResourceLocation.of("mekanism:isotopic_centrifuge")
        private val CENTRIFUGE_LAYOUT = MachineLayout(5,listOf(MachineSlot(2,5,56),MachineSlot(3,155,56),MachineSlot(4,155,18)),panelHeight=184,inventoryY=100)
        internal val SOLAR_ACTIVATOR = ResourceLocation.of("mekanism:solar_neutron_activator")
        private val ACTIVITY_MENUS = setOf(BIO_GENERATOR,SOLAR_ACTIVATOR)
        private val SOLAR_ACTIVATOR_LAYOUT = MachineLayout(2,listOf(MachineSlot(0,8,56),MachineSlot(1,152,56)),panelHeight=184,inventoryY=100)
        internal val PLENISHER = ResourceLocation.of("mekanism:fluidic_plenisher")
        internal val PUMP = ResourceLocation.of("mekanism:electric_pump")
        private val FLUID_DEVICE_LAYOUT = MachineLayout(5, listOf(MachineSlot(2, 8, 18), MachineSlot(3, 8, 40, insertable = false), MachineSlot(4, 152, 18)), panelHeight = 184, inventoryY = 100)
        internal val FUELWOOD_HEATER = ResourceLocation.of("mekanism:fuelwood_heater")
        internal val RESISTIVE_HEATER = ResourceLocation.of("mekanism:resistive_heater")
        internal val HEATERS = setOf(FUELWOOD_HEATER, RESISTIVE_HEATER)
        private val FUELWOOD_LAYOUT = MachineLayout(1, listOf(MachineSlot(0, 15, 29)))
        private val RESISTIVE_LAYOUT = MachineLayout(3, listOf(MachineSlot(2, 15, 35)))
        internal val COMBINER = ResourceLocation.of("mekanism:combiner")
        internal val LIQUIFIER = ResourceLocation.of("mekanism:nutritional_liquifier")
        private val LIQUIFIER_LAYOUT = MachineLayout(6,listOf(MachineSlot(2,26,36),MachineSlot(3,146,39),MachineSlot(4,146,65,false),MachineSlot(5,146,18)),panelHeight=194,inventoryY=110)
        /** 10.7 returns what is left of the food, such as a bowl. */
        private val LIQUIFIER_21_LAYOUT = MachineLayout(7,listOf(MachineSlot(2,26,36),MachineSlot(3,110,36,false),MachineSlot(4,146,39),MachineSlot(5,146,65,false),MachineSlot(6,146,18)),panelHeight=194,inventoryY=110)
        internal val PIGMENT_EXTRACTOR = ResourceLocation.of("mekanism:pigment_extractor")
        internal val PIGMENT_MIXER = ResourceLocation.of("mekanism:pigment_mixer")
        internal val PAINTING = ResourceLocation.of("mekanism:painting_machine")
        internal val PIGMENT_PROCESSORS = setOf(PIGMENT_EXTRACTOR,PIGMENT_MIXER,PAINTING)
        private val PAINTING_LAYOUT = MachineLayout(6,listOf(MachineSlot(2,6,56),MachineSlot(3,45,35),MachineSlot(4,116,35,false),MachineSlot(5,144,18)),panelHeight=184,inventoryY=100)
        private val ROTARY_LAYOUT = MachineLayout(7,listOf(MachineSlot(2,8,25),MachineSlot(3,8,56),MachineSlot(4,146,39),MachineSlot(5,146,65,false),MachineSlot(6,146,18)),panelHeight=194,inventoryY=110)
        private val REACTION_LAYOUT = MachineLayout(5,listOf(MachineSlot(2,54,35),MachineSlot(3,116,35,false),MachineSlot(4,141,18)))
        internal val DISSOLUTION = ResourceLocation.of("mekanism:chemical_dissolution_chamber")
        internal val WASHER = ResourceLocation.of("mekanism:chemical_washer")
        internal val CRYSTALLIZER = ResourceLocation.of("mekanism:chemical_crystallizer")
        internal val ORE_PROCESSORS = setOf(DISSOLUTION,WASHER,CRYSTALLIZER)
        private val DISSOLUTION_LAYOUT = MachineLayout(6,listOf(MachineSlot(2,8,65),MachineSlot(3,28,36),MachineSlot(4,152,55),MachineSlot(5,152,18)),panelHeight=194,inventoryY=110)
        private val WASHER_LAYOUT = MachineLayout(6,listOf(MachineSlot(2,146,82),MachineSlot(3,146,102,false),MachineSlot(4,152,56),MachineSlot(5,152,18)),panelHeight=228,inventoryY=144)
        private val CRYSTALLIZER_LAYOUT = MachineLayout(5,listOf(MachineSlot(2,8,65),MachineSlot(3,129,31,false),MachineSlot(4,152,18)),panelHeight=194,inventoryY=110)
        internal val OXIDIZER = ResourceLocation.of("mekanism:chemical_oxidizer")
        internal val CHEMICAL_INFUSER = ResourceLocation.of("mekanism:chemical_infuser")
        internal val CHEMICAL_PROCESSORS = setOf(OXIDIZER,CHEMICAL_INFUSER)
        private val OXIDIZER_LAYOUT = MachineLayout(5,listOf(MachineSlot(2,26,36),MachineSlot(3,152,55),MachineSlot(4,152,18)),panelHeight=184,inventoryY=100)
        private val CHEMICAL_INFUSER_LAYOUT = MachineLayout(6,listOf(MachineSlot(2,6,56),MachineSlot(3,154,56),MachineSlot(4,80,65),MachineSlot(5,154,18)),panelHeight=194,inventoryY=110)
        internal val SECURITY_DESK = ResourceLocation.of("mekanism:security_desk")
        private val SECURITY_DESK_LAYOUT = MachineLayout(2,listOf(MachineSlot(0,146,18),MachineSlot(1,146,97)),panelHeight=238,inventoryY=154)
        internal val CHEMICAL_TANK = ResourceLocation.of("mekanism:chemical_tank")
        internal val CHEMICAL_TANK_BLOCKS = listOf("basic","advanced","elite","ultimate","creative").map { ResourceLocation.of("mekanism:${it}_chemical_tank") }.toSet()
        private val CHEMICAL_TANK_LAYOUT = MachineLayout(2,listOf(MachineSlot(0,16,18),MachineSlot(1,16,50)),
            List(5) { index -> MachineEquipmentSlot(38 + index,if(index == 4) 45 else 5 + index,180,41 + index * 18) })
        internal val FLUID_TANK = ResourceLocation.of("mekanism:fluid_tank")
        internal val FLUID_TANK_BLOCKS = listOf("basic", "advanced", "elite", "ultimate", "creative").map { ResourceLocation.of("mekanism:${it}_fluid_tank") }.toSet()
        internal val ENERGY_CUBE = ResourceLocation.of("mekanism:energy_cube")
        internal val CUBE_BLOCKS = listOf("basic", "advanced", "elite", "ultimate", "creative").map { ResourceLocation.of("mekanism:${it}_energy_cube") }.toSet()
        internal val INTERACTIVE_MACHINES = QIO_TRANSFER_MENUS + setOf(QIO_DRIVE_ARRAY, PUMP, PLENISHER, SOLAR_ACTIVATOR, CENTRIFUGE) + HEATERS + setOf(SECURITY_DESK,COMBINER,LIQUIFIER) + PIGMENT_PROCESSORS + CONVERSION_MACHINES + ORE_PROCESSORS + CHEMICAL_PROCESSORS + ELECTRIC_MACHINES + GAS_MACHINES + SEPARATOR + SAWMILL + SOLAR_MACHINES + HEAT + WIND + GAS_GENERATOR + BIO_GENERATOR + INFUSER + CUBE_BLOCKS + FLUID_TANK_BLOCKS + CHEMICAL_TANK_BLOCKS + MekanismFactoryDefinition.DEFINITIONS.keys
        private val TANK_LAYOUT = MachineLayout(2, listOf(MachineSlot(0, 146, 19), MachineSlot(1, 146, 51, insertable = false)),
            List(5) { index -> MachineEquipmentSlot(38 + index, if (index == 4) 45 else 5 + index, 180, 41 + index * 18) })
        private val CUBE_LAYOUT = MachineLayout(2, listOf(MachineSlot(0, 10, 18), MachineSlot(1, 148, 18)),
            List(5) { index -> MachineEquipmentSlot(38 + index, if (index == 4) 45 else 5 + index, 180, 41 + index * 18) })
        // MUFFLING_ONLY is still upgrade support: two hidden upgrade slots precede energy.
        private val HEAT_LAYOUT = MachineLayout(4, listOf(MachineSlot(2, 17, 35), MachineSlot(3, 143, 35)))
        private val SOLAR_LAYOUT = MachineLayout(3, listOf(MachineSlot(2, 10, 51)))
        private val SEPARATOR_LAYOUT = MachineLayout(6,listOf(MachineSlot(2,10,31),MachineSlot(3,50,31),MachineSlot(4,116,31),MachineSlot(5,10,51)))
        private val GAS_LAYOUT = MachineLayout(6,listOf(MachineSlot(2,50,31),MachineSlot(3,10,31),MachineSlot(4,116,31,insertable=false),MachineSlot(5,10,51)))
        private val CHEMICAL_LAYOUT = MachineLayout(6,listOf(MachineSlot(2,10,31),MachineSlot(3,50,31),MachineSlot(4,116,31,insertable=false),MachineSlot(5,10,51)))
        private val SAWMILL_LAYOUT = MachineLayout(6, listOf(MachineSlot(2, 50, 31),
            MachineSlot(3, 116, 31, insertable = false), MachineSlot(4, 140, 31, insertable = false), MachineSlot(5, 10, 51)))
        private val LAYOUT = MachineLayout(5, listOf(MachineSlot(2, 50, 31), MachineSlot(3, 116, 31, insertable = false), MachineSlot(4, 10, 51)))
    }
}
