package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.slayer.SlayerNames
import net.minecraft.core.component.DataComponents
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

object SlayerSwapHotbar {
	fun weaponAt(inventory: Inventory, slot: Int): SlayerSwapWeapon? =
		if (slot in SlayerSwapPlan.HOTBAR) identify(inventory.getItem(slot)) else null

	fun apply(inventory: Inventory, request: SlayerSwapRequest): Boolean {
		if (request.fromSlot == request.toSlot || inventory.selectedSlot != request.fromSlot ||
			weaponAt(inventory, request.toSlot) != request.weapon) return false
		inventory.setSelectedSlot(request.toSlot)
		return inventory.selectedSlot == request.toSlot
	}

	private fun identify(stack: ItemStack): SlayerSwapWeapon? {
		if (stack.isEmpty) return null
		val tag = stack.get(DataComponents.CUSTOM_DATA)?.copyTag()
		val id = tag?.getCompound("ExtraAttributes")?.flatMap { it.getString("id") }?.orElse(null)
			?: tag?.getString("id")?.orElse(null)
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
