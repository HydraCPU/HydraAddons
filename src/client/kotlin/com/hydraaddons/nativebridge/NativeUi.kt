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

	private var lastPanel: String? = null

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
		initialized = false
		lastPanel = null
		guarded("shutdown", Unit) { shutdownNative() }
		surfaceReady = true
	}

	fun syncPanel(json: String) {
		if (lastPanel === json || !isAvailable()) return
		guarded("HUD sync", Unit) {
			setPanelNative(json)
			lastPanel = json
		}
	}

	fun syncSchema(json: String): Boolean = isAvailable() && guarded("schema sync", false) {
		setSchema(json)
		true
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
		if (initialized) guarded("swapchain invalidation", Unit) { invalidateSwapchainNative() }
	}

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
