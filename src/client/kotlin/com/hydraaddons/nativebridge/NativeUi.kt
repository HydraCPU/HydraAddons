package com.hydraaddons.nativebridge

import com.hydraaddons.HydraAddons
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Files

object NativeUi {
	private val LOGGER = LoggerFactory.getLogger(HydraAddons.MOD_ID)
	private var loaded = false
	private var available = false
	private var nativeDevice = 0L

	@Volatile
	private var initialized = false

	@Volatile
	private var pendingOpen = false

	fun isAvailable(): Boolean = available

	private fun ensureLoaded(): Boolean {
		if (loaded) return available
		loaded = true
		try {
			val dllFile = extractResource("/assets/hydraaddons/native/hydraaddons_native.dll", "hydraaddons_native.dll")
			System.load(dllFile.absolutePath)
			available = true
		} catch (error: Throwable) {
			LOGGER.warn("Native UI library is not available: {}", error.message)
			available = false
		}
		return available
	}

	private fun extractResource(resourcePath: String, fileName: String): File {
		val dir = File(System.getProperty("java.io.tmpdir"), "hydraaddons-native")
		dir.mkdirs()
		val target = File(dir, fileName)
		val stream = NativeUi::class.java.getResourceAsStream(resourcePath)
			?: throw IllegalStateException("Missing resource $resourcePath")
		stream.use { input ->
			Files.write(target.toPath(), input.readAllBytes())
		}
		return target
	}

	fun initialize(instance: Long, physicalDevice: Long, device: Long, queueFamily: Int, queue: Long) {
		if (!ensureLoaded()) return
		synchronized(this) {
			if (initialized) return
			try {
				val fontDir = extractFonts()
				initNative(instance, physicalDevice, device, queueFamily, queue, fontDir.absolutePath)
				nativeDevice = device
				initialized = true
				if (pendingOpen) setOpenNative(true)
			} catch (error: Throwable) {
				LOGGER.warn("Native UI init failed: {}", error.message)
				available = false
			}
		}
	}

	private fun extractFonts(): File {
		val dir = File(System.getProperty("java.io.tmpdir"), "hydraaddons-native/fonts")
		dir.mkdirs()
		for (name in listOf("Inter-Regular.ttf", "Inter-SemiBold.ttf")) {
			extractResource("/assets/hydraaddons/fonts/$name", "fonts/$name")
		}
		return dir
	}

	fun initializeOpenGl() {
		if (!ensureLoaded()) return
		synchronized(this) {
			if (initialized) return
			try {
				val fontDir = extractFonts()
				initOpenGlNative(fontDir.absolutePath)
				initialized = true
				if (pendingOpen) setOpenNative(true)
			} catch (error: Throwable) {
				LOGGER.warn("Native UI OpenGL init failed: {}", error.message)
				available = false
			}
		}
	}

	fun renderOpenGlFrame(width: Int, height: Int, mouseX: Float, mouseY: Float): String {
		if (!available || !initialized) return ""
		return try {
			renderOpenGlNative(width, height, mouseX, mouseY) ?: ""
		} catch (error: Throwable) {
			LOGGER.warn("Native OpenGL render failed: {}", error.message)
			available = false
			""
		}
	}

	fun shutdown() {
		if (!available || !initialized) return
		synchronized(this) {
			try {
				shutdownNative()
			} catch (error: Throwable) {
				LOGGER.warn("Native UI shutdown failed: {}", error.message)
			}
			initialized = false
			nativeDevice = 0L
		}
	}

	fun syncSchema(json: String) {
		if (!available || !initialized) return
		try {
			setSchema(json)
		} catch (error: Throwable) {
			LOGGER.warn("Schema sync failed: {}", error.message)
		}
	}

	fun renderFrame(image: Long, width: Int, height: Int, format: Int, mouseX: Float, mouseY: Float): String {
		if (!available || !initialized) return ""
		return try {
			renderNative(image, width, height, format, mouseX, mouseY) ?: ""
		} catch (error: Throwable) {
			LOGGER.warn("Native render failed: {}", error.message)
			available = false
			""
		}
	}

	fun setOpen(open: Boolean) {
		pendingOpen = open
		if (!available || !initialized) return
		try {
			setOpenNative(open)
		} catch (_: Throwable) {
		}
	}

	fun onMouseButton(button: Int, pressed: Boolean) {
		if (!available || !initialized) return
		try {
			onMouseButtonNative(button, pressed)
		} catch (_: Throwable) {
		}
	}

	fun onScroll(delta: Double) {
		if (!available || !initialized) return
		try {
			onScrollNative(delta.toFloat())
		} catch (_: Throwable) {
		}
	}

	fun onKey(key: Int, action: Int) {
		if (!available || !initialized) return
		try {
			onKeyNative(key, action)
		} catch (_: Throwable) {
		}
	}

	fun onChar(codePoint: Int) {
		if (!available || !initialized) return
		try {
			onCharNative(codePoint)
		} catch (_: Throwable) {
		}
	}

	fun invalidateSwapchain() {
		if (!available || !initialized) return
		try {
			invalidateSwapchainNative()
		} catch (_: Throwable) {
		}
	}

	private external fun initNative(instance: Long, physicalDevice: Long, device: Long, queueFamily: Int, queue: Long, fontDir: String)
	private external fun initOpenGlNative(fontDir: String)
	private external fun renderOpenGlNative(width: Int, height: Int, mouseX: Float, mouseY: Float): String?
	private external fun shutdownNative()
	private external fun setSchema(json: String)
	private external fun renderNative(image: Long, width: Int, height: Int, format: Int, mouseX: Float, mouseY: Float): String?
	private external fun setOpenNative(open: Boolean)
	private external fun onMouseButtonNative(button: Int, pressed: Boolean)
	private external fun onScrollNative(delta: Float)
	private external fun onKeyNative(key: Int, action: Int)
	private external fun onCharNative(codePoint: Int)
	private external fun invalidateSwapchainNative()
}
