package com.hydraaddons.nativebridge

import com.hydraaddons.HydraAddons
import org.lwjgl.vulkan.VK10.VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR
import org.slf4j.LoggerFactory
import java.nio.LongBuffer

object NativeUi {
	private val LOGGER = LoggerFactory.getLogger(HydraAddons.MOD_ID)
	@Volatile private var initialized = false
	@Volatile private var surfaceReady = true
	@Volatile private var failed = false

	fun isAvailable(): Boolean = initialized && !failed && surfaceReady

	@Volatile private var lastPanel: String? = null
	@Volatile private var lastInvalidSchema: String? = null

	private inline fun <T> guarded(operation: String, fallback: T, action: () -> T): T {
		try {
			return action()
		} catch (error: Exception) {
			disable(operation, error)
		} catch (error: LinkageError) {
			disable(operation, error)
		}
		return fallback
	}

	private fun disable(operation: String, error: Throwable) {
		failed = true
		LOGGER.warn("Native UI disabled during $operation", error)
	}

	@Synchronized
	private fun start(init: (String) -> Unit) {
		if (initialized || !NativeLibrary.ensureLoaded()) return
		failed = false
		surfaceReady = true
		guarded("startup", Unit) {
			init(NativeLibrary.extractFonts().absolutePath)
			initialized = true
		}
	}

	fun initialize(instance: Long, physicalDevice: Long, device: Long, queueFamily: Int, queue: Long) =
		start { initNative(instance, physicalDevice, device, queueFamily, queue, it) }

	fun initializeOpenGl() = start { initOpenGlNative(it) }

	@Synchronized
	fun shutdown() {
		if (!initialized) return
		runTeardown("shutdown") { shutdownNative() }
		initialized = false
		lastPanel = null
		lastInvalidSchema = null
		surfaceReady = true
	}

	fun syncPanel(json: String) {
		if (lastPanel == json || !isAvailable()) return
		try {
			setPanelNative(json)
			lastPanel = json
		} catch (error: IllegalArgumentException) {
			lastPanel = json
			LOGGER.warn("Ignoring invalid HUD panel payload", error)
		} catch (error: Exception) {
			disable("HUD sync", error)
		} catch (error: LinkageError) {
			disable("HUD sync", error)
		}
	}

	fun syncSchema(json: String): Boolean {
		if (!isAvailable() || json == lastInvalidSchema) return false
		return try {
			setSchema(json)
			lastInvalidSchema = null
			true
		} catch (error: IllegalArgumentException) {
			lastInvalidSchema = json
			LOGGER.warn("Ignoring invalid menu schema payload", error)
			false
		} catch (error: Exception) {
			disable("schema sync", error)
			false
		} catch (error: LinkageError) {
			disable("schema sync", error)
			false
		}
	}

	fun renderOpenGlFrame(width: Int, height: Int, mouseX: Float, mouseY: Float, text: String?, alpha: Float): String {
		if (!isAvailable()) return ""
		return guarded("OpenGL frame", "") { renderOpenGlNative(width, height, mouseX, mouseY, text, alpha).orEmpty() }
	}

	fun renderFrame(image: Long, width: Int, height: Int, format: Int, mouseX: Float, mouseY: Float, wait: LongBuffer, text: String?, alpha: Float): String {
		if (!isAvailable()) return ""
		return guarded("Vulkan frame", "") { renderNative(image, width, height, format, mouseX, mouseY, wait, text, alpha).orEmpty() }
	}

	fun setOpen(open: Boolean) {
		if (initialized && !failed) guarded("menu visibility", Unit) { setOpenNative(open) }
	}

	fun cancelInput() {
		if (initialized && !failed) guarded("cancel menu input", Unit) { cancelInputNative() }
	}

	fun onMouseButton(button: Int, pressed: Boolean, relativeX: Float, relativeY: Float) {
		if (isAvailable()) guarded("mouse button", Unit) { onMouseButtonNative(button, pressed, relativeX, relativeY) }
	}

	fun onScroll(delta: Double) {
		if (isAvailable()) guarded("mouse scroll", Unit) { onScrollNative(delta.toFloat()) }
	}

	fun onKey(key: Int, action: Int) {
		if (isAvailable()) guarded("key input", Unit) { onKeyNative(key, action) }
	}

	fun onChar(codePoint: Int) {
		if (isAvailable()) guarded("character input", Unit) { onCharNative(codePoint) }
	}

	fun configureSwapchain(info: VkSwapchainCreateInfoKHR, supportedUsage: Int) {
		if (!initialized || failed) return
		surfaceReady = supportedUsage and VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT != 0
		if (surfaceReady) {
			info.imageUsage(info.imageUsage() or VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT)
		} else {
			LOGGER.warn("HydraAddons UI unavailable on this Vulkan surface: color attachments unsupported")
		}
	}

	fun invalidateSwapchain() {
		if (initialized) runTeardown("swapchain invalidation") { invalidateSwapchainNative() }
	}

	// Unlike ordinary UI work, teardown must fail the parent Vulkan operation
	// when native resources could not be retired. Keep initialized so cleanup can retry.
	private inline fun runTeardown(operation: String, action: () -> Unit) {
		try {
			action()
		} catch (error: RuntimeException) {
			disable(operation, error)
			throw error
		} catch (error: LinkageError) {
			disable(operation, error)
			throw error
		}
	}

	external fun extractDungeonMap(json: String, width: Int, height: Int, needAtlas: Boolean): IntArray?

	private external fun initNative(instance: Long, physicalDevice: Long, device: Long, queueFamily: Int, queue: Long, fontDir: String)
	private external fun initOpenGlNative(fontDir: String)
	private external fun renderOpenGlNative(width: Int, height: Int, mouseX: Float, mouseY: Float, text: String?, alpha: Float): String?
	private external fun shutdownNative()
	private external fun setPanelNative(json: String)
	private external fun setSchema(json: String)
	private external fun renderNative(image: Long, width: Int, height: Int, format: Int, mouseX: Float, mouseY: Float, wait: LongBuffer, text: String?, alpha: Float): String?
	private external fun setOpenNative(open: Boolean)
	private external fun cancelInputNative()
	private external fun onMouseButtonNative(button: Int, pressed: Boolean, relativeX: Float, relativeY: Float)
	private external fun onScrollNative(delta: Float)
	private external fun onKeyNative(key: Int, action: Int)
	private external fun onCharNative(codePoint: Int)
	private external fun invalidateSwapchainNative()
}
