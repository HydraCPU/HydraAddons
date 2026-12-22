package com.hydraaddons.gui

import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.config.ConfigManager
import com.hydraaddons.config.PendingSave
import com.hydraaddons.module.ModuleHotkeys
import com.hydraaddons.ModuleRegistry
import com.hydraaddons.nativebridge.NativeUi
import com.mojang.blaze3d.platform.Window
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import org.lwjgl.glfw.GLFW
import org.lwjgl.system.MemoryStack
import java.io.File
import java.nio.LongBuffer

object GuiController {
	private val focus = MenuFocus()
	private val gui = requireNotNull(ModuleRegistry.state(GuiModule.ID))
	private val hotkeys = ModuleHotkeys(ModuleRegistry.allStates()) {
		ModuleRegistry.markChanged()
		pending?.changed()
	}
	private val open get() = focus.open
	private const val INACTIVE_CURSOR = -Float.MAX_VALUE
	private var lifecycle: MenuLifecycle? = null
	private var alerts: HudAlertSource? = null
	private var panels: HudPanelSource? = null
	private var lastSchemaVersion = -1L
	@Volatile private var bindLabels: Map<Int, String> = emptyMap()
	private var lastSchemaBindLabels: Map<Int, String> = emptyMap()
	private var pending: PendingSave? = null

	fun configure(file: File, lifecycle: MenuLifecycle, alerts: HudAlertSource, panels: HudPanelSource) {
		this.panels = panels
		this.lifecycle = lifecycle
		this.alerts = alerts
		pending = PendingSave { ConfigManager.save(file) }
	}

	fun tick() {
		pending?.tick()
		val mc = Minecraft.getInstance()
		if (focus.consumeOpenRequest() && isFocused(mc.window) && NativeUi.isAvailable()) {
			if (mc.gui.screen() is ChatScreen) mc.gui.setScreen(null)
			if (!isBlocked(mc)) setOpen(true)
		}
		if (open && (!NativeUi.isAvailable() || isBlocked(mc))) setOpen(false)
		if (open) refreshBindLabels(mc)
		if (!canUseHotkeys(mc)) hotkeys.reset()
		else hotkeys.cancelReservedHolds {
			VanillaBindPriority.isReserved(it, mc.options.keyMappings, mc.options.debugKeys)
		}
	}

	fun shutdown() {
		hotkeys.reset()
		pending?.flush()
		focus.setOpen(false)
		lastSchemaVersion = -1L
		bindLabels = emptyMap()
		lastSchemaBindLabels = emptyMap()
		NativeUi.shutdown()
	}

	fun isOpen(): Boolean = open

	fun requestOpen() = focus.requestOpen()

	private fun canOpen(mc: Minecraft): Boolean {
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
			lifecycle?.onFocusLost()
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

	fun setOpen(value: Boolean) = setOpen(value, restoreMouse = true)

	fun closeForScreen() = setOpen(false, restoreMouse = false)

	private fun setOpen(value: Boolean, restoreMouse: Boolean) {
		if (open == value) return
		focus.setOpen(value)
		if (!value) pending?.flush()
		NativeUi.setOpen(value)
		val mc = Minecraft.getInstance()
		try {
			if (value) {
				refreshBindLabels(mc)
				hotkeys.reset()
				lifecycle?.onMenuOpened()
				KeyMapping.releaseAll()
				mc.mouseHandler.releaseMouse()
			} else if (restoreMouse && isFocused(mc.window) && !isBlocked(mc)) {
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
		val panel = panels?.panel
		if (panel != null) NativeUi.syncPanel(panel.json)
		if (!open) {
			val now = monotonicMillis()
			val alert = alerts?.current(now)
			if (alert == null && panel?.visible != true) return
			val mc = Minecraft.getInstance()
			if (mc.level != null && mc.player != null && !mc.gui.hud.isHidden()) {
				draw(INACTIVE_CURSOR, INACTIVE_CURSOR, alert?.text, alert?.opacity(now) ?: 0f)
			}
			return
		}
		if (!NativeUi.isAvailable() || isBlocked(Minecraft.getInstance())) {
			setOpen(false)
			return
		}
		val mc = Minecraft.getInstance()
		syncSchema()
		val events = if (focus.acceptsInput) {
			withCursor(mc.window, width, height) { x, y -> draw(x, y, null, 0f) }
		} else {
			draw(INACTIVE_CURSOR, INACTIVE_CURSOR, null, 0f)
		}
		if (events.isNotEmpty()) handleEvents(events)
		if (!NativeUi.isAvailable()) setOpen(false)
	}

	private fun refreshBindLabels(mc: Minecraft) {
		val keys = buildSet {
			gui.int(GuiModule.OPEN).takeIf { it > 0 }?.let(::add)
			for (state in ModuleRegistry.allStates()) if (state.bindKey > 0) add(state.bindKey)
		}
		bindLabels = VanillaBindPriority.labels(keys, mc.options.keyMappings, mc.options.debugKeys)
	}

	private fun syncSchema() {
		val version = ModuleRegistry.version
		val labels = bindLabels
		if (version == lastSchemaVersion && labels == lastSchemaBindLabels) return
		if (NativeUi.syncSchema(ModuleRegistry.toSchemaJson(labels)) || NativeUi.isAvailable()) {
			lastSchemaVersion = version
			lastSchemaBindLabels = labels
		}
	}

	private inline fun <T> withCursor(window: Window, width: Int, height: Int, action: (Float, Float) -> T): T {
		val x: Float
		val y: Float
		try {
			MemoryStack.stackPush().use { stack ->
				val rawX = stack.mallocDouble(1)
				val rawY = stack.mallocDouble(1)
				GLFW.glfwGetCursorPos(window.handle(), rawX, rawY)
				x = cursorCoordinate(rawX.get(0), window.screenWidth, width)
				y = cursorCoordinate(rawY.get(0), window.screenHeight, height)
			}
		} catch (error: RuntimeException) {
			UiErrors.report("cursor position", error)
			return action(INACTIVE_CURSOR, INACTIVE_CURSOR)
		}
		return action(x, y)
	}

	private fun handleEvents(events: String) {
		if (MenuEvents.apply(events) { setOpen(false) }) {
			pending?.changed()
			if (open) refreshBindLabels(Minecraft.getInstance()) else pending?.flush()
		}
	}

	fun onMouseButton(button: Int, action: Int): Boolean {
		if (!open) {
			val key = MouseBinding.key(button)
			return key != 0 && onKey(key, action)
		}
		if (acceptsInput() && button in 0..GLFW.GLFW_MOUSE_BUTTON_LAST) {
			withCursor(Minecraft.getInstance().window, 1, 1) { x, y ->
				NativeUi.onMouseButton(button, action == GLFW.GLFW_PRESS, x, y)
			}
		}
		return true
	}

	fun onScroll(delta: Double) {
		if (!acceptsInput()) return
		NativeUi.onScroll(delta)
	}

	fun onKey(key: Int, action: Int): Boolean {
		if (open && !focus.acceptsInput) return true
		if (!open) {
			if (action == GLFW.GLFW_RELEASE) return hotkeys.release(key)
			if (key <= 0) return false
			val mc = Minecraft.getInstance()
			val options = mc.options
			if (hotkeys.isPressed(key)) {
				return hotkeys.repeat(key, VanillaBindPriority.isReserved(key, options.keyMappings, options.debugKeys))
			}
			if (action != GLFW.GLFW_PRESS) return false
			val vanillaReserved = VanillaBindPriority.isReserved(key, options.keyMappings, options.debugKeys, options.keyDebugModifier.isDown)
			if (GuiModule.matches(gui, key)) {
				if (vanillaReserved || !canOpen(mc)) return false
				setOpen(true)
				return true
			}
			return canUseHotkeys(mc) && hotkeys.press(key, vanillaReserved)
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
