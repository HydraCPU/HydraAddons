package com.hydraaddons.dungeon

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import kotlin.math.abs

data class GridVec(val x: Int, val y: Int, val z: Int) {
	fun offset(dx: Int, dy: Int, dz: Int): GridVec = GridVec(x + dx, y + dy, z + dz)

	fun distSq(other: GridVec): Double {
		val dx = (x - other.x).toDouble()
		val dy = (y - other.y).toDouble()
		val dz = (z - other.z).toDouble()
		return dx * dx + dy * dy + dz * dz
	}

	fun distSq(ox: Double, oy: Double, oz: Double): Double {
		val dx = x - ox
		val dy = y - oy
		val dz = z - oz
		return dx * dx + dy * dy + dz * dz
	}
}

enum class SecretKind(val label: String, val defaultColor: Int) {
	CHEST("Chest", 0x4DFF6E),
	WITHER_ESSENCE("Essence", 0xC266FF),
	REDSTONE_KEY("Redstone Key", 0xFF3B3B),
	LEVER("Lever", 0xFF9933),
	BAT("Bat", 0xFFE047),
	ITEM("Item", 0x38E8FF),
}

data class RoomSecretCoords(
	val chest: List<GridVec> = emptyList(),
	val wither: List<GridVec> = emptyList(),
	val redstoneKey: List<GridVec> = emptyList(),
	val lever: List<GridVec> = emptyList(),
	val bat: List<GridVec> = emptyList(),
	val item: List<GridVec> = emptyList(),
) {
	val isEmpty: Boolean
		get() = chest.isEmpty() && wither.isEmpty() && redstoneKey.isEmpty() && lever.isEmpty() && bat.isEmpty() && item.isEmpty()
}

object DungeonRoomGeometry {
	const val START_X = -185
	const val START_Z = -185
	const val ROOM_SIZE = 32
	const val HALF_ROOM = 15

	val CORNER_OFFSETS = arrayOf(
		-HALF_ROOM to -HALF_ROOM,
		HALF_ROOM to -HALF_ROOM,
		HALF_ROOM to HALF_ROOM,
		-HALF_ROOM to HALF_ROOM,
	)

	private val secretItemTerms = listOf(
		"decoy",
		"defuse kit",
		"dungeon chest key",
		"healing viii",
		"inflatable jerry",
		"spirit leap",
		"training weights",
		"treasure talisman",
		"revive stone",
	)

	fun normalizeRoomKey(name: String): String = buildString(name.length) {
		for (ch in name) {
			if (ch.isLetterOrDigit()) append(ch.lowercaseChar())
		}
	}

	fun rotate(pos: GridVec, degree: Int): GridVec = when (((degree % 360) + 360) % 360) {
		90 -> GridVec(pos.z, pos.y, -pos.x)
		180 -> GridVec(-pos.x, pos.y, -pos.z)
		270 -> GridVec(-pos.z, pos.y, pos.x)
		else -> pos
	}

	fun realFromCenter(rel: GridVec, center: GridVec, degree: Int): GridVec =
		rotate(rel, degree).offset(center.x, 0, center.z)

	fun realFromClay(rel: GridVec, clay: GridVec, rotation: Int): GridVec {
		val worldRot = (360 - (((rotation % 360) + 360) % 360)) % 360
		return rotate(rel, worldRot).offset(clay.x, 0, clay.z)
	}

	fun relativeFromClay(world: GridVec, clay: GridVec, rotation: Int): GridVec {
		val norm = ((rotation % 360) + 360) % 360
		return rotate(world.offset(-clay.x, 0, -clay.z), norm)
	}

	fun isInsideRoomTile(pos: GridVec, center: GridVec): Boolean =
		abs(pos.x - center.x) <= HALF_ROOM && abs(pos.z - center.z) <= HALF_ROOM && pos.y in 50..140

	fun isSecretDropName(strippedName: String?): Boolean {
		if (strippedName.isNullOrBlank()) return false
		val lower = strippedName.trim().lowercase()
		if (lower == "trap") return true
		return secretItemTerms.any { lower.contains(it) }
	}
}

object DungeonSecretDatabase {
	private data class RawCoord(val x: Int = 0, val y: Int = 0, val z: Int = 0)
	private data class RawRoomSecrets(
		val chest: List<RawCoord>? = null,
		val wither: List<RawCoord>? = null,
		val redstoneKey: List<RawCoord>? = null,
		val lever: List<RawCoord>? = null,
		val bat: List<RawCoord>? = null,
		val item: List<RawCoord>? = null,
	)

	private val byNormalizedName: Map<String, RoomSecretCoords> = load()

	val size: Int get() = byNormalizedName.size

	fun findByRoomName(name: String): RoomSecretCoords? =
		byNormalizedName[DungeonRoomGeometry.normalizeRoomKey(name)]

	private fun load(): Map<String, RoomSecretCoords> {
		val stream = DungeonSecretDatabase::class.java.getResourceAsStream("/assets/hydraaddons/dungeon/secret_coords.json")
			?: return emptyMap()
		val type = object : TypeToken<Map<String, RawRoomSecrets>>() {}.type
		val raw: Map<String, RawRoomSecrets> = InputStreamReader(stream, StandardCharsets.UTF_8).use { reader ->
			Gson().fromJson(reader, type) ?: emptyMap()
		}
		val out = HashMap<String, RoomSecretCoords>(raw.size * 2)
		for ((name, sc) in raw) {
			val coords = RoomSecretCoords(
				chest = sc.chest.orEmpty().map { GridVec(it.x, it.y, it.z) },
				wither = sc.wither.orEmpty().map { GridVec(it.x, it.y, it.z) },
				redstoneKey = sc.redstoneKey.orEmpty().map { GridVec(it.x, it.y, it.z) },
				lever = sc.lever.orEmpty().map { GridVec(it.x, it.y, it.z) },
				bat = sc.bat.orEmpty().map { GridVec(it.x, it.y, it.z) },
				item = sc.item.orEmpty().map { GridVec(it.x, it.y, it.z) },
			)
			if (!coords.isEmpty) out[DungeonRoomGeometry.normalizeRoomKey(name)] = coords
		}
		return out
	}
}
