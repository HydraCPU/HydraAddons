package com.hydraaddons.gui

import com.google.gson.JsonParseException
import com.google.gson.JsonParser

internal object MenuEventCodec {
	fun decode(payload: String): List<List<String>> {
		if (payload.isBlank()) return emptyList()
		val root = try { JsonParser.parseString(payload) } catch (_: JsonParseException) { return emptyList() }
		if (!root.isJsonArray) return emptyList()
		return root.asJsonArray.mapNotNull { event ->
			if (!event.isJsonArray) return@mapNotNull null
			val fields = event.asJsonArray
			if (fields.size() !in 4..5 || fields.any { !it.isJsonPrimitive || !it.asJsonPrimitive.isString }) {
				return@mapNotNull null
			}
			fields.map { it.asString }
		}
	}
}
