package com.hydraaddons.dungeon

enum class DungeonFloor(
	val label: String,
	val cols: Int,
	val rows: Int,
	val secretPercentNeeded: Double,
	val hasMimic: Boolean,
	val speedLimitSeconds: Int,
) {
	ENTRANCE("E", 4, 4, 0.30, false, 600),
	F1("F1", 4, 5, 0.30, false, 600),
	F2("F2", 5, 5, 0.40, false, 600),
	F3("F3", 5, 5, 0.50, false, 600),
	F4("F4", 6, 5, 0.60, false, 720),
	F5("F5", 6, 6, 0.70, false, 600),
	F6("F6", 6, 6, 0.85, true, 720),
	F7("F7", 6, 6, 1.00, true, 840),
	M1("M1", 4, 5, 1.00, false, 480),
	M2("M2", 5, 5, 1.00, false, 480),
	M3("M3", 5, 5, 1.00, false, 480),
	M4("M4", 6, 5, 1.00, false, 480),
	M5("M5", 6, 6, 1.00, false, 480),
	M6("M6", 6, 6, 1.00, true, 600),
	M7("M7", 6, 6, 1.00, true, 840);

	val number: Int
		get() = label.removePrefix("M").removePrefix("F").toIntOrNull() ?: 0

	val isMaster: Boolean
		get() = label.startsWith("M")

	fun inBossBounds(x: Double, y: Double, z: Double): Boolean = when (number) {
		1 -> x in -72.0..-14.0 && y in 55.0..146.0 && z in -40.0..49.0
		2 -> x in -40.0..24.0 && y in 54.0..99.0 && z in -40.0..59.0
		3 -> x in -40.0..42.0 && y in 64.0..118.0 && z in -40.0..37.0
		4 -> x in -40.0..50.0 && y in 53.0..112.0 && z in -40.0..47.0
		5 -> x in -40.0..50.0 && y in 53.0..112.0 && z in -8.0..118.0
		6 -> x in -40.0..22.0 && y in 51.0..110.0 && z in -8.0..134.0
		7 -> x in -8.0..134.0 && y in 0.0..254.0 && z in -8.0..147.0
		else -> false
	}

	companion object {
		private val regex = Regex("""The Catacombs\s*\((E|F[1-7]|M[1-7])\)""")

		fun parse(line: String): DungeonFloor? {
			val match = regex.find(line) ?: return null
			val code = match.groupValues[1]
			return entries.firstOrNull { it.label == code }
		}
	}
}

enum class RoomType(val code: Int, val special: Boolean) {
	EMPTY(0, false),
	UNKNOWN(1, false),
	NORMAL(2, false),
	ENTRANCE(3, true),
	BLOOD(4, true),
	FAIRY(5, true),
	PUZZLE(6, true),
	TRAP(7, true),
	YELLOW(8, true),
}

enum class Checkmark(val code: Int) {
	NONE(0),
	UNOPENED(1),
	OPENED(2),
	WHITE(3),
	GREEN(4),
	FAILED(5),
}

enum class DoorType(val code: Int) {
	NONE(0),
	NORMAL(1),
	WITHER(2),
	BLOOD(3),
	ENTRANCE(4),
	MERGED(5),
}

enum class DungeonClass(val code: Int) {
	UNKNOWN(0),
	ARCHER(1),
	BERSERK(2),
	MAGE(3),
	TANK(4),
	HEALER(5);

	companion object {
		fun parse(token: String): DungeonClass = when (token.lowercase()) {
			"archer" -> ARCHER
			"berserk" -> BERSERK
			"mage" -> MAGE
			"tank" -> TANK
			"healer" -> HEALER
			else -> UNKNOWN
		}
	}
}

data class RoomCell(
	val col: Int,
	val row: Int,
	val type: RoomType,
	val checkmark: Checkmark = Checkmark.NONE,
	val explored: Boolean = false,
	val groupId: Int = 0,
	val name: String = "",
	val secretsFound: Int = -1,
	val secretsTotal: Int = -1,
	val hasMimic: Boolean = false,
)

data class DoorEdge(
	val col: Int,
	val row: Int,
	val horizontal: Boolean,
	val type: DoorType,
	val opened: Boolean = false,
)

data class PlayerMarker(
	val name: String,
	val dungeonClass: DungeonClass = DungeonClass.UNKNOWN,
	val x: Float,
	val z: Float,
	val yaw: Float,
	val self: Boolean = false,
	val dead: Boolean = false,
	val headHex: String = "",
)

data class RawMapMarker(
	val rawX: Int,
	val rawY: Int,
	val rawRot: Int,
	val self: Boolean,
	val name: String = "",
)

data class ParsedVanillaMap(
	val valid: Boolean = false,
	val roomSize: Int = 16,
	val originX: Int = 5,
	val originY: Int = 5,
	val cells: Map<Pair<Int, Int>, RoomCell> = emptyMap(),
	val doors: List<DoorEdge> = emptyList(),
	val markers: List<PlayerMarker> = emptyList(),
) {
	fun cell(col: Int, row: Int): RoomCell? = cells[col to row]
}

enum class ScanBlock {
	AIR,
	SOLID,
	GOLD_BLOCK,
	BEDROCK,
	SKIPPED_CORE,
	COAL_BLOCK,
	RED_TERRACOTTA,
	TRAPPED_CHEST,
	ENTRANCE_DOOR,
	GLASS,
}

interface DungeonBlockSampler {
	fun isChunkLoaded(chunkX: Int, chunkZ: Int): Boolean
	fun sample(x: Int, y: Int, z: Int): ScanBlock
	fun blockString(x: Int, y: Int, z: Int): String
}

data class ScannedRoom(
	val col: Int,
	val row: Int,
	val type: RoomType,
	val name: String = "",
	val secrets: Int = -1,
	val hasMimic: Boolean = false,
	val coreHash: Int = 0,
	val roomData: DungeonRoomData? = null,
)

data class ScannedDungeonLayout(
	val cells: Map<Pair<Int, Int>, ScannedRoom> = emptyMap(),
	val doors: List<DoorEdge> = emptyList(),
)

data class MergedDungeonMap(
	val cells: Map<Pair<Int, Int>, RoomCell> = emptyMap(),
	val doors: List<DoorEdge> = emptyList(),
	val players: List<PlayerMarker> = emptyList(),
)

data class DungeonStats(
	val floor: DungeonFloor = DungeonFloor.F7,
	val hasStarted: Boolean = false,
	val inBoss: Boolean = false,
	val clearedPercent: Int = 0,
	val timeSeconds: Int = 0,
	val secretsFound: Int = 0,
	val secretsPercent: Double = 0.0,
	val secretsTotalEstimate: Int = 0,
	val crypts: Int = 0,
	val deaths: Int = 0,
	val completedPuzzles: Int = 0,
	val totalPuzzles: Int = 0,
	val failedPuzzles: Int = 0,
	val trackedPuzzles: Int = 0,
	val completedRooms: Int = 0,
	val unknownRooms: Int = 0,
	val mimicKilled: Boolean = false,
	val princeKilled: Boolean = false,
	val batCount: Int = 0,
	val bloodDone: Boolean = false,
)

data class DungeonScoreResult(
	val skill: Int,
	val explore: Int,
	val speed: Int,
	val bonus: Int,
	val total: Int,
	val grade: String,
	val secretsNeeded: Int,
	val secretsMissing: Int,
)

data class DungeonSnapshot(
	val gridCols: Int,
	val gridRows: Int,
	val cells: Map<Pair<Int, Int>, RoomCell>,
	val doors: List<DoorEdge>,
	val players: List<PlayerMarker>,
	val stats: DungeonStats,
	val currentCell: Int = -1,
)
