package com.hydraaddons.gui

import com.hydraaddons.combat.AutoClickerService
import com.hydraaddons.config.ConfigManager
import com.hydraaddons.config.PendingSave
import com.hydraaddons.module.ModuleHotkeys
import com.hydraaddons.module.ModuleRegistry
import com.hydraaddons.nativebridge.NativeUi
import com.hydraaddons.slayer.SlayerAlertsService
import com.hydraaddons.slayer.SlayerAutoSwapService
import com.mojang.blaze3d.platform.Window
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import org.lwjgl.glfw.GLFW
import org.lwjgl.system.MemoryStack
import java.io.File
import java.nio.LongBuffer

object GuiController {
	private val focus = MenuFocus()
	private val hotkeys = ModuleHotkeys(ModuleRegistry.allStates()) {
		ModuleRegistry.markChanged()
		pending?.changed()
	}
	private val open get() = focus.open
	private val inactiveCursor = Pair(-Float.MAX_VALUE, -Float.MAX_VALUE)
	private var lastSchemaVersion = -1L
	private var pending: PendingSave? = null

	fun configure(file: File) {
		pending = PendingSave { ConfigManager.save(file) }
	}

	fun tick() {
		pending?.tick()
		val mc = Minecraft.getInstance()
		if (open && (!NativeUi.isAvailable() || isBlocked(mc))) setOpen(false)
		if (!canUseHotkeys(mc)) hotkeys.reset()
	}

	fun shutdown() {
		hotkeys.reset()
		pending?.flush()
		focus.setOpen(false)
		lastSchemaVersion = -1L
		NativeUi.shutdown()
	}

	fun isOpen(): Boolean = open

	fun toggle() {
		if (!open && !canOpen()) return
		setOpen(!open)
	}

	private fun canOpen(): Boolean {
		val mc = Minecraft.getInstance()
		if (!NativeUi.isAvailable()) return false
		return !isBlocked(mc) && isFocused(mc.window)
	}

	private fun isFocused(window: Window) = window.isFocused && !window.isIconified

	private fun isBlocked(mc: Minecraft) = mc.gui.screen() != null || mc.level == null || mc.player == null

	private fun canUseHotkeys(mc: Minecraft) = !open && !isBlocked(mc) && mc.gui.overlay() == null &&
		isFocused(mc.window) && !mc.isPaused && mc.mouseHandler.isMouseGrabbed

	fun updateFocus(window: Window) {
		if (!isFocused(window)) {
			hotkeys.reset()
			SlayerAutoSwapService.cancelPending()
		}
		if (!open || !focus.update(isFocused(window))) return
		if (!focus.acceptsInput) {
			NativeUi.cancelInput()
			pending?.flush()
		}
	}

	fun onAutoPause(): Boolean = focus.requestAutoPause()

	fun pausesWorld(): Boolean = focus.paused

	private fun acceptsInput(): Boolean = focus.acceptsInput && !guardBlocked()

	private fun guardBlocked(): Boolean {
		if (!open) return false
		val mc = Minecraft.getInstance()
		if (!isBlocked(mc)) return false
		setOpen(false)
		return true
	}

	fun setOpen(value: Boolean) {
		if (open == value) return
		focus.setOpen(value)
		if (!value) pending?.flush()
		NativeUi.setOpen(value)
		val mc = Minecraft.getInstance()
		try {
			if (value) {
				hotkeys.reset()
				AutoClickerService.stop()
				SlayerAutoSwapService.cancelPending()
				KeyMapping.releaseAll()
				mc.mouseHandler.releaseMouse()
			} else if (isFocused(mc.window) && !isBlocked(mc)) {
				mc.mouseHandler.grabMouse()
			}
		} catch (error: RuntimeException) {
			UiErrors.report("mouse capture", error)
		}
	}

	fun renderOverlay(image: Long, width: Int, height: Int, format: Int, wait: LongBuffer) {
		if (image == 0L || !wait.isDirect || wait.isReadOnly || wait.position() != 0 || wait.remaining() != 1) return
		render(width, height) { x, y, text, alpha ->
			NativeUi.renderFrame(image, width, height, format, x, y, wait, text, alpha)
		}
	}

	fun renderOverlayOpenGl(width: Int, height: Int) {
		render(width, height) { x, y, text, alpha ->
			NativeUi.renderOpenGlFrame(width, height, x, y, text, alpha)
		}
	}

	private inline fun render(width: Int, height: Int, draw: (Float, Float, String?, Float) -> String) {
		if (width <= 0 || height <= 0) return
		if (!open) {
			val now = System.nanoTime() / 1_000_000L
			val alert = SlayerAlertsService.current(now) ?: return
			val mc = Minecraft.getInstance()
			if (mc.level != null && mc.player != null && !mc.gui.hud.isHidden()) {
				draw(inactiveCursor.first, inactiveCursor.second, alert.text, alert.opacity(now))
			}
			return
		}
		if (!NativeUi.isAvailable() || isBlocked(Minecraft.getInstance())) {
			setOpen(false)
			return
		}
		val mc = Minecraft.getInstance()
		syncSchema()
		val mouse = if (focus.acceptsInput) cursorPosition(mc, width, height) else inactiveCursor
		val events = draw(mouse.first, mouse.second, null, 0f)
		if (events.isNotEmpty()) handleEvents(events)
		if (!NativeUi.isAvailable()) setOpen(false)
	}

	private fun syncSchema() {
		val version = ModuleRegistry.version
		if (version == lastSchemaVersion) return
		if (NativeUi.syncSchema(ModuleRegistry.toSchemaJson())) lastSchemaVersion = version
	}

	private fun cursorPosition(mc: Minecraft, width: Int = 1, height: Int = 1): Pair<Float, Float> {
		return try {
			val window = mc.window
			MemoryStack.stackPush().use { stack ->
				val x = stack.mallocDouble(1)
				val y = stack.mallocDouble(1)
				GLFW.glfwGetCursorPos(window.handle(), x, y)
				val windowWidth = window.screenWidth.coerceAtLeast(1)
				val windowHeight = window.screenHeight.coerceAtLeast(1)
				Pair(
					(x.get(0) * width / windowWidth).toFloat(),
					(y.get(0) * height / windowHeight).toFloat(),
				)
			}
		} catch (error: RuntimeException) {
			UiErrors.report("cursor position", error)
			Pair(0f, 0f)
		}
	}

	private fun handleEvents(events: String) {
		if (MenuEvents.apply(events) { setOpen(false) }) {
			pending?.changed()
			if (!open) pending?.flush()
		}
	}

	fun onMouseButton(button: Int, pressed: Boolean) {
		if (!acceptsInput()) return
		val (x, y) = cursorPosition(Minecraft.getInstance())
		NativeUi.onMouseButton(button, pressed, x, y)
	}

	fun onScroll(delta: Double) {
		if (!acceptsInput()) return
		NativeUi.onScroll(delta)
	}

	fun onKey(key: Int, action: Int): Boolean {
		if (open && !focus.acceptsInput) return true
		if (key == GLFW.GLFW_KEY_RIGHT_SHIFT && action == GLFW.GLFW_PRESS) {
			if (open) {
				setOpen(false)
				return true
			}
			if (!canOpen()) return false
			setOpen(true)
			return true
		}
		if (!open) {
			if (action == GLFW.GLFW_RELEASE) return hotkeys.release(key)
			if (action == GLFW.GLFW_REPEAT) return hotkeys.isPressed(key)
			return action == GLFW.GLFW_PRESS && canUseHotkeys(Minecraft.getInstance()) && hotkeys.press(key)
		}
		if (guardBlocked()) return false
		NativeUi.onKey(key, action)
		return true
	}

	fun onChar(codePoint: Int) {
		if (!acceptsInput()) return
		NativeUi.onChar(codePoint)
	}
}
