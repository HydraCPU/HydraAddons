package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.util.skyBlockItemId
import com.hydraaddons.slayer.SlayerNames
import net.minecraft.core.component.DataComponents
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.CustomData

object SlayerSwapHotbar {
	private val lastData = arrayOfNulls<CustomData?>(9)
	private val lastId = arrayOfNulls<String?>(9)

	fun clear() {
		lastData.fill(null)
		lastId.fill(null)
	}

	fun weaponAt(inventory: Inventory, slot: Int): SlayerSwapWeapon? =
		if (slot in SlayerSwapPlan.HOTBAR) identify(slot, inventory.getItem(slot)) else null

	fun weaponFor(stack: ItemStack): SlayerSwapWeapon? {
		if (stack.isEmpty) return null
		return matchWeapon(stack, skyBlockItemId(stack.get(DataComponents.CUSTOM_DATA)))
	}

	fun apply(inventory: Inventory, request: SlayerSwapRequest): Boolean {
		if (request.fromSlot == request.toSlot || inventory.selectedSlot != request.fromSlot ||
			weaponAt(inventory, request.toSlot) != request.weapon) return false
		inventory.setSelectedSlot(request.toSlot)
		return inventory.selectedSlot == request.toSlot
	}

	private fun identify(slot: Int, stack: ItemStack): SlayerSwapWeapon? {
		if (stack.isEmpty) {
			lastData[slot] = null
			lastId[slot] = null
			return null
		}
		val data = stack.get(DataComponents.CUSTOM_DATA)
		if (data !== lastData[slot]) {
			lastData[slot] = data
			lastId[slot] = skyBlockItemId(data)
		}
		return matchWeapon(stack, lastId[slot])
	}

	private fun matchWeapon(stack: ItemStack, id: String?): SlayerSwapWeapon? {
		if (id != null) return SlayerSwapWeapon.entries.firstOrNull {
			it.itemId.equals(id, ignoreCase = true) || id.equals("STARRED_${it.itemId}", ignoreCase = true)
		}
		val name = SlayerNames.stripFormatting(stack.hoverName.string)
		return when {
			stack.item == Items.BOW && name.equals("Terminator", ignoreCase = true) -> SlayerSwapWeapon.TERMINATOR
			stack.item == Items.BLAZE_ROD && name.equals("Atomsplit Katana", ignoreCase = true) -> SlayerSwapWeapon.ATOMSPLIT
			else -> null
		}
	}
}
