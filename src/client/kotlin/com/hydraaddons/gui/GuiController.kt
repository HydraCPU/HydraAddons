package com.hydraaddons.gui

import com.hydraaddons.config.ConfigManager
import com.hydraaddons.module.ModuleRegistry
import com.hydraaddons.nativebridge.NativeUi
import net.minecraft.client.Minecraft
import org.lwjgl.glfw.GLFW
import org.lwjgl.system.MemoryStack
import java.io.File

object GuiController {
	private var open = false
	private var lastSchemaVersion = -1L
	private var configFile: File? = null

	fun configure(file: File) {
		configFile = file
	}

	fun isOpen(): Boolean = open

	fun toggle() {
		if (!open && !canOpen()) return
		setOpen(!open)
	}

	private fun canOpen(): Boolean {
		val mc = Minecraft.getInstance() ?: return false
		if (!NativeUi.isAvailable()) return false
		if (mc.level == null || mc.player == null) return false
		return !isBlocked(mc)
	}

	private fun isBlocked(mc: Minecraft): Boolean {
		return try {
			if (mc.gui.screen() != null) return true
			if (!mc.isWindowActive()) return true
			val window = mc.window.handle()
			GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_ICONIFIED) != 0
		} catch (_: Throwable) {
			true
		}
	}

	private fun guardBlocked(): Boolean {
		if (!open) return false
		val mc = Minecraft.getInstance() ?: return false
		if (!isBlocked(mc)) return false
		setOpen(false)
		return true
	}

	fun setOpen(value: Boolean) {
		if (open == value) return
		open = value
		NativeUi.setOpen(value)
		val mc = Minecraft.getInstance() ?: return
		try {
			if (value) {
				mc.mouseHandler.releaseMouse()
			} else if (mc.gui.screen() == null && !isBlocked(mc)) {
				mc.mouseHandler.grabMouse()
			}
		} catch (_: Throwable) {
		}
	}

	fun renderOverlay(image: Long, width: Int, height: Int, format: Int) {
		if (!NativeUi.isAvailable() || image == 0L || width <= 0 || height <= 0) return
		val mc = Minecraft.getInstance() ?: return
		if (open && isBlocked(mc)) setOpen(false)
		if (ModuleRegistry.version != lastSchemaVersion) {
			lastSchemaVersion = ModuleRegistry.version
			NativeUi.syncSchema(ModuleRegistry.toSchemaJson())
		}
		val mouse = cursorPosition(mc, width, height)
		val events = NativeUi.renderFrame(image, width, height, format, mouse.first, mouse.second)
		if (events.isNotEmpty()) handleEvents(events)
	}

	fun renderOverlayOpenGl(width: Int, height: Int) {
		if (!NativeUi.isAvailable() || width <= 0 || height <= 0) return
		val mc = Minecraft.getInstance() ?: return
		if (open && isBlocked(mc)) setOpen(false)
		syncSchema()
		val mouse = cursorPosition(mc, width, height)
		val events = NativeUi.renderOpenGlFrame(width, height, mouse.first, mouse.second)
		if (events.isNotEmpty()) handleEvents(events)
	}

	private fun syncSchema() {
		if (ModuleRegistry.version != lastSchemaVersion) {
			lastSchemaVersion = ModuleRegistry.version
			NativeUi.syncSchema(ModuleRegistry.toSchemaJson())
		}
	}

	private fun cursorPosition(mc: Minecraft, width: Int, height: Int): Pair<Float, Float> {
		return try {
			val window = mc.window
			MemoryStack.stackPush().use { stack ->
				val x = stack.mallocDouble(1)
				val y = stack.mallocDouble(1)
				GLFW.glfwGetCursorPos(window.handle(), x, y)
				val windowWidth = window.width.coerceAtLeast(1)
				val windowHeight = window.height.coerceAtLeast(1)
				Pair(
					(x.get(0) * width / windowWidth).toFloat(),
					(y.get(0) * height / windowHeight).toFloat(),
				)
			}
		} catch (_: Throwable) {
			Pair(0f, 0f)
		}
	}

	private fun handleEvents(events: String) {
		var changed = false
		for (line in events.split('\n')) {
			if (line.isEmpty()) continue
			val parts = line.split('|')
			when (parts[0]) {
				"toggle" -> if (parts.size >= 4) {
					if (ModuleRegistry.setEnabled(parts[1], parts[3] == "1")) changed = true
				}
				"value" -> if (parts.size >= 4) {
					val raw: Any = when {
						parts[3] == "true" -> true
						parts[3] == "false" -> false
						else -> parts[3].toDoubleOrNull() ?: parts[3].toIntOrNull() ?: parts[3]
					}
					if (ModuleRegistry.setValue(parts[1], parts[2], raw)) changed = true
				}
				"close" -> setOpen(false)
			}
		}
		if (changed) {
			configFile?.let { ConfigManager.save(it) }
		}
	}

	fun onMouseButton(button: Int, pressed: Boolean) {
		if (!open || guardBlocked()) return
		NativeUi.onMouseButton(button, pressed)
	}

	fun onScroll(delta: Double) {
		if (!open || guardBlocked()) return
		NativeUi.onScroll(delta)
	}

	fun onKey(key: Int, action: Int): Boolean {
		if (key == GLFW.GLFW_KEY_RIGHT_SHIFT && action == GLFW.GLFW_PRESS) {
			if (open) {
				setOpen(false)
				return true
			}
			if (!canOpen()) return false
			setOpen(true)
			return true
		}
		if (!open) return false
		if (guardBlocked()) return false
		NativeUi.onKey(key, action)
		return true
	}

	fun onChar(codePoint: Int) {
		if (!open || guardBlocked()) return
		NativeUi.onChar(codePoint)
	}
}
