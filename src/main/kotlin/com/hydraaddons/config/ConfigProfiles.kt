package com.hydraaddons.config

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.gui.GuiModule
import com.hydraaddons.module.ModuleState
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.Locale

object ConfigName {
	internal const val MAX_LENGTH = 40
	private val forbidden = setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')
	private val reserved = setOf(
		"CON", "PRN", "AUX", "NUL",
		"COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
		"LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
	)

	fun normalize(raw: String): String? {
		val name = raw.trim()
		if (name.isEmpty() || name.length > MAX_LENGTH) return null
		if (name == "." || name == ".." || name.endsWith('.')) return null
		for (ch in name) {
			if (ch.code < 0x20 || ch in forbidden) return null
		}
		val base = name.substringBefore('.').uppercase(Locale.ROOT)
		if (base in reserved) return null
		return name
	}

	fun isValid(raw: String): Boolean = normalize(raw) != null

	fun unique(rawBase: String, existing: Collection<String>): String {
		val base = normalize(rawBase) ?: ConfigProfileStore.DEFAULT_NAME
		if (existing.none { it.equals(base, ignoreCase = true) }) return base
		for (index in 2..9999) {
			val suffix = "-$index"
			val cut = (MAX_LENGTH - suffix.length).coerceAtLeast(1)
			val prefix = base.take(cut).trimEnd(' ', '.')
			val candidate = normalize((prefix.ifEmpty { ConfigProfileStore.DEFAULT_NAME.take(cut) }) + suffix) ?: continue
			if (existing.none { it.equals(candidate, ignoreCase = true) }) return candidate
		}
		throw IllegalStateException("Could not allocate unique config name")
	}
}

data class ExportedConfig(val name: String, val data: String)

data class ImportResult(
	val ok: Boolean,
	val name: String = "",
	val renamed: Boolean = false,
	val error: String = "",
)

class ConfigProfileStore(
	rootFile: Path,
	profilesDir: Path,
	private val excludedModules: Set<String> = setOf(GuiModule.ID),
) {
	private val logger = LoggerFactory.getLogger("hydraaddons")
	private val root = rootFile.toAbsolutePath().normalize()
	private val dir = profilesDir.toAbsolutePath().normalize()

	@Volatile
	var activeName: String = ""
		private set

	@Volatile
	private var cachedProfiles: List<String> = emptyList()

	@Synchronized
	fun list(): List<String> = cachedProfiles

	@Synchronized
	fun initialize(): Boolean {
		val rootLoaded = ConfigManager.initialize(root.toFile())
		if (!rootLoaded && ConfigManager.isNewerSchema(root)) return false
		return try {
			Files.createDirectories(dir)
			val storedActive = if (Files.isRegularFile(root)) {
				try {
					ConfigJson.readActiveConfig(Files.readAllBytes(root))
				} catch (_: Exception) {
					null
				}
			} else null
			var profiles = scanProfiles()
			if (profiles.isEmpty()) {
				val initial = DEFAULT_NAME
				val path = resolveProfile(initial) ?: return false
				if (!ConfigManager.write(path, excludedModules)) return false
				activeName = initial
				cachedProfiles = listOf(initial)
				val savedRoot = ConfigManager.write(root, activeConfig = initial)
				ModuleRegistry.markChanged()
				return rootLoaded && savedRoot
			}
			cachedProfiles = profiles
			val chosen = findProfile(storedActive, profiles)
				?: findProfile(DEFAULT_NAME, profiles)
				?: profiles.first()
			activeName = chosen
			val applied = applyProfileFile(chosen)
			val savedRoot = if (storedActive != chosen) {
				ConfigManager.write(root, activeConfig = chosen)
			} else true
			ModuleRegistry.markChanged()
			rootLoaded && applied && savedRoot
		} catch (error: Exception) {
			logger.warn("Cannot initialize config profiles in {}", dir, error)
			false
		}
	}

	@Synchronized
	fun refresh(): Boolean {
		return try {
			Files.createDirectories(dir)
			val scanned = scanProfiles()
			val changed = scanned != cachedProfiles
			cachedProfiles = scanned
			if (scanned.isNotEmpty() && findProfile(activeName, scanned) == null) {
				activeName = findProfile(DEFAULT_NAME, scanned) ?: scanned.first()
				ModuleRegistry.markChanged()
				return true
			}
			if (changed) ModuleRegistry.markChanged()
			changed
		} catch (error: Exception) {
			logger.warn("Cannot refresh config profiles in {}", dir, error)
			false
		}
	}

	@Synchronized
	fun saveActive(): Boolean {
		if (activeName.isEmpty()) return ConfigManager.write(root)
		val path = resolveProfile(activeName) ?: return false
		val profileSaved = ConfigManager.write(path, excludedModules)
		val rootSaved = ConfigManager.write(root, activeConfig = activeName)
		return profileSaved && rootSaved
	}

	@Synchronized
	fun switchTo(rawName: String): Boolean {
		val normalized = ConfigName.normalize(rawName) ?: return false
		refresh()
		val target = findProfile(normalized, cachedProfiles) ?: return false
		if (target == activeName) return false
		if (!applyProfileFile(target)) return false
		activeName = target
		val rootSaved = ConfigManager.write(root, activeConfig = target)
		ModuleRegistry.markChanged()
		return rootSaved
	}

	@Synchronized
	fun create(rawName: String, copyCurrent: Boolean): Boolean {
		val name = ConfigName.normalize(rawName) ?: return false
		if (ConfigManager.isNewerSchema(root)) return false
		refresh()
		if (findProfile(name, cachedProfiles) != null) return false
		val path = resolveProfile(name) ?: return false
		if (Files.exists(path)) return false
		val saved = ConfigManager.write(path, excludedModules, customPayload = { existing ->
			if (copyCurrent) ConfigJson.encode(existing, excludedModules)
			else ConfigJson.encodeDefaults(excludedModules)
		})
		if (!saved) return false
		if (!copyCurrent) resetNonExcludedToDefaults()
		activeName = name
		cachedProfiles = scanProfiles()
		val rootSaved = ConfigManager.write(root, activeConfig = name)
		ModuleRegistry.markChanged()
		return rootSaved
	}

	@Synchronized
	fun rename(oldRaw: String, newRaw: String): Boolean {
		val newName = ConfigName.normalize(newRaw) ?: return false
		if (ConfigManager.isNewerSchema(root)) return false
		refresh()
		val oldName = findProfile(oldRaw, cachedProfiles) ?: return false
		if (oldName == newName) return false
		val collision = findProfile(newName, cachedProfiles)
		if (collision != null && collision != oldName) return false
		val source = resolveProfile(oldName) ?: return false
		val target = resolveProfile(newName) ?: return false
		if (!Files.isRegularFile(source)) return false
		return try {
			if (oldName.equals(newName, ignoreCase = true)) {
				val temp = Files.createTempFile(dir, "hydraaddons-rename-", ".tmp")
				try {
					moveReplace(source, temp)
					moveReplace(temp, target)
				} finally {
					Files.deleteIfExists(temp)
				}
			} else {
				if (Files.exists(target)) return false
				moveReplace(source, target)
			}
			val wasActive = activeName == oldName
			if (wasActive) activeName = newName
			cachedProfiles = scanProfiles()
			val rootSaved = if (wasActive) ConfigManager.write(root, activeConfig = newName) else true
			ModuleRegistry.markChanged()
			rootSaved
		} catch (error: Exception) {
			logger.warn("Cannot rename config {} to {}", oldName, newName, error)
			false
		}
	}

	@Synchronized
	fun delete(rawName: String): Boolean {
		refresh()
		val targetName = findProfile(rawName, cachedProfiles) ?: return false
		if (cachedProfiles.size <= 1) return false
		val targetPath = resolveProfile(targetName) ?: return false
		val deletingActive = targetName == activeName
		if (deletingActive) {
			val remaining = cachedProfiles.filter { it != targetName }
			val replacement = findProfile(DEFAULT_NAME, remaining) ?: remaining.first()
			if (!applyProfileFile(replacement)) return false
			activeName = replacement
			if (!ConfigManager.write(root, activeConfig = replacement)) return false
		}
		return try {
			Files.deleteIfExists(targetPath)
			cachedProfiles = scanProfiles()
			ModuleRegistry.markChanged()
			true
		} catch (error: Exception) {
			logger.warn("Cannot delete config {}", targetName, error)
			cachedProfiles = scanProfiles()
			ModuleRegistry.markChanged()
			false
		}
	}

	@Synchronized
	fun exportConfig(rawName: String? = null): ExportedConfig? {
		refresh()
		val targetName = if (rawName.isNullOrBlank()) {
			activeName.takeIf { it.isNotEmpty() } ?: return null
		} else {
			findProfile(rawName, cachedProfiles) ?: return null
		}
		return try {
			val profileJson = if (targetName == activeName) {
				ConfigJson.encode(excludeModules = excludedModules)
			} else {
				val path = resolveProfile(targetName) ?: return null
				if (!Files.isRegularFile(path)) return null
				val bytes = Files.readAllBytes(path)
				ConfigJson.decode(bytes, excludedModules)
				bytes.decodeToString(throwOnInvalidSequence = true)
			}
			ExportedConfig(targetName, ConfigShareCodec.encode(targetName, profileJson, excludedModules))
		} catch (error: Exception) {
			logger.warn("Cannot export config {}", targetName, error)
			null
		}
	}

	@Synchronized
	fun importConfig(raw: String): ImportResult {
		if (ConfigManager.isNewerSchema(root)) {
			return ImportResult(false, error = "Main config uses a newer schema version")
		}
		val decoded = try {
			ConfigShareCodec.decode(raw, excludedModules)
		} catch (error: NewerConfigSchema) {
			return ImportResult(false, error = "Config uses newer schema ${error.version}")
		} catch (error: IllegalArgumentException) {
			return ImportResult(false, error = error.message ?: "Invalid config string")
		}
		refresh()
		val renamed = findProfile(decoded.name, cachedProfiles) != null
		val finalName = ConfigName.unique(decoded.name, cachedProfiles)
		val path = resolveProfile(finalName) ?: return ImportResult(false, error = "Invalid config name")
		val saved = ConfigManager.write(path, excludedModules, customPayload = { decoded.json })
		if (!saved) return ImportResult(false, error = "Cannot save imported config")
		for (state in ModuleRegistry.allStates()) {
			if (state.module.id in excludedModules) continue
			val savedState = decoded.updates[state] ?: ModuleState(state.module)
			state.load(savedState.configuredEnabled, savedState.snapshot())
			state.bind(savedState.bindKey, savedState.holdBind)
		}
		activeName = finalName
		cachedProfiles = scanProfiles()
		val rootSaved = ConfigManager.write(root, activeConfig = finalName)
		ModuleRegistry.markChanged()
		return if (rootSaved) ImportResult(true, finalName, renamed)
		else ImportResult(false, error = "Cannot update active config")
	}

	private fun applyProfileFile(name: String): Boolean {
		val path = resolveProfile(name) ?: return false
		if (!Files.isRegularFile(path)) return false
		return try {
			val updates = ConfigJson.decode(Files.readAllBytes(path), excludedModules)
			for (state in ModuleRegistry.allStates()) {
				if (state.module.id in excludedModules) continue
				val saved = updates[state] ?: ModuleState(state.module)
				state.load(saved.configuredEnabled, saved.snapshot())
				state.bind(saved.bindKey, saved.holdBind)
			}
			true
		} catch (error: NewerConfigSchema) {
			logger.warn("Keeping newer config {} unchanged (schema {})", name, error.version)
			false
		} catch (error: Exception) {
			logger.warn("Cannot read config {}. Current settings kept", path, error)
			false
		}
	}

	private fun resetNonExcludedToDefaults() {
		for (state in ModuleRegistry.allStates()) {
			if (state.module.id in excludedModules) continue
			val fresh = ModuleState(state.module)
			state.load(fresh.configuredEnabled, fresh.snapshot())
			state.bind(fresh.bindKey, fresh.holdBind)
		}
	}

	private fun scanProfiles(): List<String> {
		if (!Files.isDirectory(dir)) return emptyList()
		val names = mutableListOf<String>()
		Files.newDirectoryStream(dir, "*.json").use { stream ->
			for (entry in stream) {
				if (!Files.isRegularFile(entry)) continue
				val fileName = entry.fileName.toString()
				val stem = fileName.removeSuffix(".json")
				if (ConfigName.isValid(stem)) names.add(stem)
			}
		}
		return names.sortedWith(String.CASE_INSENSITIVE_ORDER)
	}

	private fun findProfile(name: String?, profiles: List<String>): String? {
		val normalized = name?.let(ConfigName::normalize) ?: return null
		return profiles.firstOrNull { it.equals(normalized, ignoreCase = true) }
	}

	private fun resolveProfile(name: String): Path? {
		val normalized = ConfigName.normalize(name) ?: return null
		val resolved = dir.resolve("$normalized.json").toAbsolutePath().normalize()
		return if (resolved.parent == dir) resolved else null
	}

	private fun moveReplace(source: Path, target: Path) {
		try {
			Files.move(source, target, ATOMIC_MOVE, REPLACE_EXISTING)
		} catch (_: AtomicMoveNotSupportedException) {
			Files.move(source, target, REPLACE_EXISTING)
		}
	}

	companion object {
		const val DEFAULT_NAME = "default"
	}
}

object ConfigProfiles {
	private var store: ConfigProfileStore? = null

	val activeName: String get() = store?.activeName.orEmpty()

	fun defaultDir(configFile: File): File =
		configFile.toPath().toAbsolutePath().normalize().parent.resolve("hydraaddons").resolve("configs").toFile()

	@Synchronized
	fun initialize(configFile: File, profilesDir: File = defaultDir(configFile)): Boolean {
		val next = ConfigProfileStore(configFile.toPath(), profilesDir.toPath())
		store = next
		return next.initialize()
	}

	fun list(): List<String> = store?.list().orEmpty()

	@Synchronized
	fun refresh(): Boolean = store?.refresh() ?: false

	@Synchronized
	fun saveActive(): Boolean = store?.saveActive() ?: false

	@Synchronized
	fun switchTo(name: String): Boolean = store?.switchTo(name) ?: false

	@Synchronized
	fun create(name: String, copyCurrent: Boolean): Boolean = store?.create(name, copyCurrent) ?: false

	@Synchronized
	fun rename(oldName: String, newName: String): Boolean = store?.rename(oldName, newName) ?: false

	@Synchronized
	fun delete(name: String): Boolean = store?.delete(name) ?: false

	@Synchronized
	fun exportConfig(name: String? = null): ExportedConfig? = store?.exportConfig(name)

	@Synchronized
	fun importConfig(raw: String): ImportResult =
		store?.importConfig(raw) ?: ImportResult(false, error = "Config profiles are not initialized")
}
