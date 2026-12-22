package com.hydraaddons.nativebridge

import com.hydraaddons.HydraAddons
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Files

internal object NativeLibrary {
	private val LOGGER = LoggerFactory.getLogger(HydraAddons.MOD_ID)
	private val extraction by lazy { NativeExtraction.create() }
	private val nativeDir get() = extraction.directory.toFile()
	private var loaded = false
	private var available = false

	@Synchronized
	fun ensureLoaded(): Boolean {
		if (loaded) return available
		loaded = true
		try {
			val name = System.mapLibraryName("hydraaddons_native")
			val library = extractResource("/assets/hydraaddons/native/$name", name)
			System.load(library.absolutePath)
			LOGGER.info("Loaded HydraAddons UI library {}", name)
			available = true
		} catch (error: LinkageError) {
			LOGGER.warn("Cannot load native UI library", error)
		} catch (error: Exception) {
			LOGGER.warn("Cannot extract native UI library", error)
		}
		return available
	}

	private fun extractResource(resourcePath: String, fileName: String): File {
		val target = File(nativeDir, fileName).apply { deleteOnExit() }
		val stream = NativeLibrary::class.java.getResourceAsStream(resourcePath)
			?: throw IllegalStateException("Missing resource $resourcePath")
		stream.use { input ->
			Files.write(target.toPath(), input.readAllBytes())
		}
		return target
	}

	fun extractFonts(): File {
		val dir = File(nativeDir, "fonts").apply {
			mkdirs()
			deleteOnExit()
		}
		for (name in listOf("Inter-Regular.ttf", "Inter-SemiBold.ttf")) {
			extractResource("/assets/hydraaddons/fonts/$name", "fonts/$name")
		}
		return dir
	}
}
