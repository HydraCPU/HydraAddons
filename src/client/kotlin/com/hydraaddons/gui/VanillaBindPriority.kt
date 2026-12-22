package com.hydraaddons.gui

import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.KeyMapping
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW

object VanillaBindPriority {
	fun isReserved(
		key: Int,
		mappings: Array<KeyMapping>,
		debugKeys: Array<KeyMapping>,
		debugModifierDown: Boolean = false,
	): Boolean {
		val input = input(key) ?: return false
		val includeDebugKeys = debugModifierDown && input.type == InputConstants.Type.KEYSYM
		return mappings.any { it.matches(input) && (includeDebugKeys || isStandalone(it, debugKeys)) }
	}

	fun labels(keys: Set<Int>, mappings: Array<KeyMapping>, debugKeys: Array<KeyMapping>): Map<Int, String> = buildMap {
		for (key in keys) {
			val input = input(key) ?: continue
			val labels = mappings.asSequence().filter { it.matches(input) && isStandalone(it, debugKeys) }
				.map { control ->
					Component.translatable(control.name).string.replace('\n', ' ').replace('\r', ' ').trim()
						.ifBlank { control.name }
				}.distinct().toList()
			if (labels.isNotEmpty()) put(key, labels.joinToString(", "))
		}
	}

	private fun isStandalone(control: KeyMapping, debugKeys: Array<KeyMapping>) = debugKeys.none { it === control }

	private fun input(key: Int): InputConstants.Key? {
		val button = MouseBinding.button(key)
		if (button != null) return InputConstants.Type.MOUSE.getOrCreate(button)
		return key.takeIf { it in 1..GLFW.GLFW_KEY_LAST }?.let(InputConstants.Type.KEYSYM::getOrCreate)
	}
}
