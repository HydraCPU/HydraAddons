package com.hydraaddons.config

import com.hydraaddons.ModuleRegistry
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

object ConfigManager {
	private val logger = LoggerFactory.getLogger("hydraaddons")
	private var lastNewerSettings: Path? = null

	private fun normalize(file: File): Path = file.toPath().toAbsolutePath().normalize()

	@Synchronized
	fun initialize(file: File): Boolean = if (file.exists()) load(file) else save(file)

	@Synchronized
	fun load(file: File): Boolean {
		if (!file.isFile) return false
		val key = normalize(file)
		return try {
			val updates = ConfigJson.decode(Files.readAllBytes(key))
			for ((state, saved) in updates) {
				state.load(saved.enabled, saved.snapshot())
				state.bind(saved.bindKey, saved.holdBind)
			}
			ModuleRegistry.markChanged()
			if (lastNewerSettings == key) lastNewerSettings = null
			true
		} catch (error: NewerConfigSchema) {
			keepNewerSettings(key, error.version)
			false
		} catch (error: Exception) {
			logger.warn("Cannot read {}. Original settings kept on disk", file, error)
			false
		}
	}

	@Synchronized
	fun save(file: File): Boolean = write(normalize(file))

	@Synchronized
	internal fun write(
		target: Path,
		excludeModules: Set<String> = emptySet(),
		activeConfig: String? = null,
		customPayload: ((com.google.gson.JsonObject?) -> String)? = null,
	): Boolean {
		return try {
			val original = if (Files.isRegularFile(target)) Files.readAllBytes(target) else null
			val existing = original?.let { ConfigJson.readForSave(it, excludeModules) }
			if (lastNewerSettings == target) lastNewerSettings = null
			Files.createDirectories(target.parent)
			if (original != null && existing == null) preserveUnreadableSettings(target, original)
			val temp = Files.createTempFile(target.parent, "hydraaddons-", ".tmp")
			try {
				val payload = customPayload?.invoke(existing) ?: ConfigJson.encode(existing, excludeModules, activeConfig)
				Files.writeString(temp, payload)
				try {
					Files.move(temp, target, ATOMIC_MOVE, REPLACE_EXISTING)
				} catch (_: AtomicMoveNotSupportedException) {
					Files.move(temp, target, REPLACE_EXISTING)
				}
			} finally {
				Files.deleteIfExists(temp)
			}
			true
		} catch (error: NewerConfigSchema) {
			keepNewerSettings(target, error.version)
			false
		} catch (error: Exception) {
			logger.warn("Cannot save {}", target, error)
			false
		}
	}

	@Synchronized
	internal fun isNewerSchema(target: Path): Boolean {
		if (!Files.isRegularFile(target)) return false
		return try {
			ConfigJson.decode(Files.readAllBytes(target))
			false
		} catch (error: NewerConfigSchema) {
			keepNewerSettings(target, error.version)
			true
		} catch (_: Exception) {
			false
		}
	}

	private fun preserveUnreadableSettings(target: Path, original: ByteArray) {
		val prefix = "${target.fileName}."
		val parent = target.parent
		// Pending saves can retry after replacement fails; only reuse a backup with the exact bytes.
		val alreadyPreserved = Files.newDirectoryStream(parent) { path ->
			val name = path.fileName.toString()
			name.startsWith(prefix) && name.endsWith(".bak")
		}.use { backups ->
			backups.any { backup ->
				Files.isRegularFile(backup, NOFOLLOW_LINKS) &&
					Files.size(backup) == original.size.toLong() &&
					Files.readAllBytes(backup).contentEquals(original)
			}
		}
		if (alreadyPreserved) return

		val backup = Files.createTempFile(parent, prefix, ".bak")
		try {
			Files.write(backup, original)
		} catch (error: Exception) {
			try {
				Files.deleteIfExists(backup)
			} catch (cleanupError: Exception) {
				error.addSuppressed(cleanupError)
			}
			throw error
		}
		logger.warn("Preserved unreadable settings in {}", backup)
	}

	private fun keepNewerSettings(target: Path, version: String) {
		if (lastNewerSettings != target) logger.warn("Keeping newer HydraAddons settings (schema {}) in {} unchanged", version, target)
		lastNewerSettings = target
	}
}
