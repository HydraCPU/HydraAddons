package com.hydraaddons.config

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.hydraaddons.module.ModuleState
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class DecodedSharedConfig(
	val name: String,
	val updates: Map<ModuleState, ModuleState>,
	val json: String,
)

object ConfigShareCodec {
	const val PREFIX = "HA1:"
	const val FORMAT = "hydraaddons-config"
	const val MAX_ENCODED_LENGTH = 256 * 1024
	const val MAX_DECOMPRESSED_BYTES = 256 * 1024
	private const val SCHEMA_VERSION = 1

	fun encode(name: String, profileJson: String, excludeModules: Set<String> = emptySet()): String {
		val cleanName = ConfigName.normalize(name) ?: throw IllegalArgumentException("Invalid config name")
		val parsed = JsonParser.parseString(profileJson).asJsonObject
		val modules = parsed.getAsJsonObject("modules")?.deepCopy()
			?: throw IllegalArgumentException("Missing modules object")
		for (id in excludeModules) modules.remove(id)
		val payload = JsonObject().apply {
			addProperty("format", FORMAT)
			addProperty("schemaVersion", SCHEMA_VERSION)
			addProperty("name", cleanName)
			add("modules", modules)
		}
		val compressed = ByteArrayOutputStream().use { out ->
			GZIPOutputStream(out).use { gzip ->
				gzip.write(payload.toString().encodeToByteArray())
			}
			out.toByteArray()
		}
		return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(compressed)
	}

	fun decode(raw: String, excludeModules: Set<String> = emptySet()): DecodedSharedConfig {
		val compact = raw.filterNot { it.isWhitespace() }
		if (compact.isEmpty()) throw IllegalArgumentException("Clipboard is empty")
		if (compact.length > MAX_ENCODED_LENGTH) throw IllegalArgumentException("Config string is too large")
		if (!compact.startsWith(PREFIX)) throw IllegalArgumentException("Invalid config prefix")
		val compressed = try {
			Base64.getUrlDecoder().decode(compact.removePrefix(PREFIX))
		} catch (_: IllegalArgumentException) {
			throw IllegalArgumentException("Invalid Base64 data")
		}
		val bytes = decompressBounded(compressed)
		val root = try {
			JsonParser.parseString(bytes.decodeToString(throwOnInvalidSequence = true)).asJsonObject
		} catch (_: Exception) {
			throw IllegalArgumentException("Invalid config JSON")
		}
		val format = root.get("format")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
		if (format != FORMAT) throw IllegalArgumentException("Unsupported config format")
		val rawName = root.get("name")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
			?: throw IllegalArgumentException("Missing config name")
		val cleanName = ConfigName.normalize(rawName) ?: throw IllegalArgumentException("Invalid config name")
		val updates = try {
			ConfigJson.decode(bytes, excludeModules)
		} catch (error: NewerConfigSchema) {
			throw error
		} catch (_: Exception) {
			throw IllegalArgumentException("Invalid config modules")
		}
		val modules = root.getAsJsonObject("modules")?.deepCopy()
			?: throw IllegalArgumentException("Missing modules object")
		for (id in excludeModules) modules.remove(id)
		val stored = JsonObject().apply {
			addProperty("schemaVersion", SCHEMA_VERSION)
			add("modules", modules)
		}
		return DecodedSharedConfig(cleanName, updates, stored.toString())
	}

	private fun decompressBounded(compressed: ByteArray): ByteArray {
		val out = ByteArrayOutputStream()
		val buffer = ByteArray(4096)
		try {
			GZIPInputStream(ByteArrayInputStream(compressed)).use { gzip ->
				while (true) {
					val read = gzip.read(buffer)
					if (read < 0) break
					if (out.size() + read > MAX_DECOMPRESSED_BYTES) {
						throw IllegalArgumentException("Config payload exceeds size limit")
					}
					out.write(buffer, 0, read)
				}
			}
		} catch (error: IllegalArgumentException) {
			throw error
		} catch (_: Exception) {
			throw IllegalArgumentException("Invalid GZIP data")
		}
		return out.toByteArray()
	}
}
