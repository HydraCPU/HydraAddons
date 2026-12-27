package com.hydraaddons.dungeon

import com.google.gson.JsonParser
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

data class DungeonRoomData(
	val name: String,
	val type: RoomType,
	val cores: List<Int>,
	val maxSecrets: Int,
	val crypts: Int,
	val shape: String,
)

object DungeonRoomDatabase {
	private const val RESOURCE_PATH = "/assets/hydraaddons/dungeon/rooms.json"

	private val loaded: Pair<Map<Int, DungeonRoomData>, Map<String, DungeonRoomData>> by lazy { load() }

	val roomCount: Int get() = loaded.second.size
	val coreCount: Int get() = loaded.first.size

	fun findByCore(coreHash: Int): DungeonRoomData? = loaded.first[coreHash]

	fun findByName(name: String): DungeonRoomData? = loaded.second[name.lowercase()]

	private fun load(): Pair<Map<Int, DungeonRoomData>, Map<String, DungeonRoomData>> {
		val stream = DungeonRoomDatabase::class.java.getResourceAsStream(RESOURCE_PATH)
			?: return emptyMap<Int, DungeonRoomData>() to emptyMap()
		val byCore = HashMap<Int, DungeonRoomData>(512)
		val byName = HashMap<String, DungeonRoomData>(256)
		InputStreamReader(stream, StandardCharsets.UTF_8).use { reader ->
			val arr = JsonParser.parseReader(reader).asJsonArray
			for (element in arr) {
				val obj = element.asJsonObject
				val name = obj.get("name")?.asString ?: continue
				val type = parseType(obj.get("type")?.asString.orEmpty())
				val maxSecrets = obj.get("maxSecrets")?.asInt ?: 0
				val crypts = obj.get("crypts")?.asInt ?: 0
				val shape = obj.get("shape")?.asString.orEmpty()
				val cores = mutableListOf<Int>()
				obj.getAsJsonArray("cores")?.forEach { cores.add(it.asInt) }
				val data = DungeonRoomData(name, type, cores, maxSecrets, crypts, shape)
				byName[name.lowercase()] = data
				for (core in cores) byCore[core] = data
			}
		}
		return byCore to byName
	}

	private fun parseType(raw: String): RoomType = when (raw.uppercase()) {
		"BLOOD" -> RoomType.BLOOD
		"CHAMPION" -> RoomType.YELLOW
		"ENTRANCE" -> RoomType.ENTRANCE
		"FAIRY" -> RoomType.FAIRY
		"PUZZLE" -> RoomType.PUZZLE
		"TRAP" -> RoomType.TRAP
		"NORMAL", "RARE" -> RoomType.NORMAL
		else -> RoomType.NORMAL
	}
}
