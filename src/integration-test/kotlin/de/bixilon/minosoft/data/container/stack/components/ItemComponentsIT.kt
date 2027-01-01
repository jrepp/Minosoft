/*
 * Minosoft
 * Copyright (C) 2020-2026 Moritz Zwerger
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.data.container.stack.components

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.item.items.DurableItem
import de.bixilon.minosoft.data.text.TextComponent
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.test.ITUtil
import org.testng.Assert.*
import org.testng.annotations.BeforeClass
import org.testng.annotations.Test

@Test(groups = ["item_stack"], dependsOnGroups = ["version"])
class ItemComponentsIT {
    private lateinit var session: PlaySession

    @BeforeClass
    fun setup() {
        ITUtil.skipWithoutData("1.21.1")
        session = SessionTestUtil.createSession(version = "1.21.1")
    }

    private fun write(write: PlayOutByteBuffer.() -> Unit) = PlayOutByteBuffer(session).apply(write).toArray()

    private fun read(data: ByteArray): ItemStack {
        val buffer = PlayInByteBuffer(data, session)
        return buffer.readItemStack()!!.also { assertEquals(buffer.offset, buffer.size) }
    }

    private fun stack(item: String, count: Int = 1, added: Int = 0, removed: Int = 0, components: PlayOutByteBuffer.() -> Unit = {}) = write {
        writeVarInt(count)
        writeVarInt(session.registries.item.getId(session.registries.item[minecraft(item)]!!))
        writeVarInt(added); writeVarInt(removed)
        components()
    }

    private fun PlayOutByteBuffer.type(type: ItemComponentTypes) = writeVarInt(type.ordinal)

    private fun sword() = stack("diamond_sword", added = 6, removed = 1) {
        type(ItemComponentTypes.DAMAGE); writeVarInt(5)
        type(ItemComponentTypes.CUSTOM_NAME); writeNBT("Excalibur")
        type(ItemComponentTypes.ENCHANTMENTS); writeVarInt(1); writeVarInt(session.registries.enchantment.getId(session.registries.enchantment[minecraft("sharpness")]!!)); writeVarInt(3); writeBoolean(false)
        type(ItemComponentTypes.CUSTOM_MODEL_DATA); writeVarInt(7)
        type(ItemComponentTypes.CUSTOM_DATA); writeNBT(mapOf("mod" to 1))
        type(ItemComponentTypes.RARITY); writeVarInt(2)
        type(ItemComponentTypes.ATTRIBUTE_MODIFIERS)
    }

    fun empty() {
        assertNull(PlayInByteBuffer(byteArrayOf(0), session).readItemStack())
        assertEquals(write { writeItemStack(null) }, byteArrayOf(0))
    }

    fun plain() {
        val data = stack("dirt", 99)
        val stack = read(data)
        assertEquals(stack, ItemStack(session.registries.item[minecraft("dirt")]!!, 99))
        assertEquals(write { writeItemStack(stack) }, data)
    }

    fun `contents of a potion`() {
        val registries = session.registries
        val nbt = read(stack("potion", added = 1) {
            type(ItemComponentTypes.POTION_CONTENTS)
            writeBoolean(true); writeVarInt(registries.potion.getId(registries.potion[minecraft("healing")]!!))
            writeBoolean(true); writeInt(0x123456)
            writeVarInt(1)
            writeVarInt(registries.statusEffect.getId(registries.statusEffect[minecraft("speed")]!!))
            for (hidden in listOf(true, false)) {
                writeVarInt(if (hidden) 3 else 1); writeVarInt(200)
                writeBoolean(false); writeBoolean(true); writeBoolean(true); writeBoolean(hidden)
            }
        }).nbt.nbt
        assertEquals(nbt["Potion"], "minecraft:healing")
        assertEquals(nbt["CustomPotionColor"], 0x123456)
        val effect = (nbt["custom_potion_effects"] as List<*>).single() as Map<*, *>
        assertEquals(effect["id"], "minecraft:speed")
        assertEquals(effect["amplifier"], 3)
    }

    fun `properties of a stack`() {
        val stack = read(sword())
        val item = stack.item as DurableItem
        assertEquals(stack.durability!!.durability, item.maxDurability - 5)
        assertEquals(stack.display.displayName!!.message, "Excalibur")
        assertEquals(stack.enchanting.enchantments.entries.single().let { it.key.identifier to it.value }, minecraft("sharpness") to 3)
        assertTrue(stack.hide.enchantments)
        assertFalse(stack.hide.unbreakable)
        assertEquals(stack.nbt.nbt, mapOf("CustomModelData" to 7, "mod" to 1))
    }

    fun `unchanged stack is the same on the network`() {
        val data = sword()
        assertEquals(write { writeItemStack(read(data)) }, data)
    }

    fun `changes keep everything else`() {
        val stack = read(sword())
        val changed = read(write { writeItemStack(stack.with(durability = 100)!!.let { it.copy(count = 2, display = it.display.copy(displayName = TextComponent("Sting"))) }) })
        assertEquals(changed.count, 2)
        assertEquals(changed.durability!!.durability, 100)
        assertEquals(changed.display.displayName!!.message, "Sting")
        assertEquals(changed.enchanting, stack.enchanting)
        assertEquals(changed.nbt, stack.nbt)
        assertEquals(changed.components, stack.components)
    }

    fun `properties can be removed`() {
        val stack = read(sword())
        val plain = ItemStack(stack.item)
        val changed = read(write { writeItemStack(stack.copy(durability = null, display = plain.display, enchanting = plain.enchanting)) })
        assertNull(changed.durability)
        assertEquals(changed.display, plain.display)
        assertTrue(ItemComponentTypes.RARITY in changed.components)
        assertFalse(ItemComponentTypes.ENCHANTMENTS in changed.components)
    }

    fun `components without a property matter`() {
        fun rarity(rarity: Int) = read(stack("dirt", added = 1) { type(ItemComponentTypes.RARITY); writeVarInt(rarity) })
        assertTrue(rarity(1).matches(rarity(1)))
        assertFalse(rarity(1).matches(rarity(2)))
        assertFalse(rarity(1).matches(read(stack("dirt"))))
    }

    fun `stacks inside of a stack`() {
        val arrow = stack("firework_rocket")
        val data = stack("crossbow", added = 1) { type(ItemComponentTypes.CHARGED_PROJECTILES); writeVarInt(1); writeBareByteArray(arrow) }
        val stack = read(data)
        assertEquals(stack.nbt.nbt["Charged"], true)
        assertEquals(((stack.nbt.nbt["ChargedProjectiles"] as List<*>).single() as Map<*, *>)["id"], "minecraft:firework_rocket")
        assertEquals(write { writeItemStack(stack) }, data)
    }

    @Test(expectedExceptions = [IllegalArgumentException::class])
    fun `unknown type`() {
        read(stack("dirt", added = 1) { writeVarInt(57) })
    }
}
