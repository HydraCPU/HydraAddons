package com.hydraaddons.config

import com.hydraaddons.module.ModuleRegistry
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

object ConfigManager {
	private val logger = LoggerFactory.getLogger("hydraaddons")
	private var unreadable: File? = null

	fun initialize(file: File): Boolean = if (file.exists()) load(file) else save(file)

	fun load(file: File): Boolean {
		if (!file.isFile) return false
		return try {
			val updates = ConfigJson.decode(file.readText())
			for ((state, saved) in updates) {
				state.load(saved.enabled, saved.snapshot())
				state.bind(saved.bindKey, saved.holdBind)
			}
			ModuleRegistry.markChanged()
			if (unreadable == file) unreadable = null
			true
		} catch (error: Exception) {
			unreadable = file
			logger.warn("Cannot read {}. Original settings kept on disk", file, error)
			false
		}
	}

	fun save(file: File): Boolean {
		return try {
			val target = file.absoluteFile.toPath()
			Files.createDirectories(target.parent)
			if (unreadable == file && file.exists()) {
				val backup = target.resolveSibling("${file.name}.${System.currentTimeMillis()}.bak")
				Files.copy(target, backup)
				logger.warn("Preserved unreadable settings in {}", backup)
				unreadable = null
			}
			val temp = Files.createTempFile(target.parent, "hydraaddons-", ".tmp")
			try {
				Files.writeString(temp, ConfigJson.encode())
				try {
					Files.move(temp, target, ATOMIC_MOVE, REPLACE_EXISTING)
				} catch (_: AtomicMoveNotSupportedException) {
					Files.move(temp, target, REPLACE_EXISTING)
				}
			} finally {
				Files.deleteIfExists(temp)
			}
			true
		} catch (error: Exception) {
			logger.warn("Cannot save {}", file, error)
			false
		}
	}
}
