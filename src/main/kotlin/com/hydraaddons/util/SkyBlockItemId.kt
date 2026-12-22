package com.hydraaddons.util

import net.minecraft.world.item.component.CustomData

fun skyBlockItemId(data: CustomData?): String? {
	val tag = data?.copyTag() ?: return null
	return tag.getCompound("ExtraAttributes").flatMap { it.getString("id") }.orElse(null)
		?: tag.getString("id").orElse(null)
}
