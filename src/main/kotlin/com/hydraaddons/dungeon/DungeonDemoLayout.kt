package com.hydraaddons.dungeon

object DungeonDemoLayout {
	fun build(cheat: Boolean): DungeonSnapshot {
		val cells = linkedMapOf<Pair<Int, Int>, RoomCell>()
		fun put(
			col: Int,
			row: Int,
			type: RoomType,
			check: Checkmark,
			explored: Boolean,
			group: Int,
			name: String = "",
			sf: Int = -1,
			st: Int = -1,
			mimic: Boolean = false,
		) {
			val finalType = if (!explored && !cheat) RoomType.UNKNOWN else type
			val finalName = if (!explored && !cheat) "" else name
			val finalSf = if (!explored && !cheat) -1 else sf
			val finalSt = if (!explored && !cheat) -1 else st
			cells[col to row] = RoomCell(col, row, finalType, check, explored, group, finalName, finalSf, finalSt, mimic && cheat)
		}

		put(0, 0, RoomType.NORMAL, Checkmark.WHITE, true, 1, "Layers", 2, 8)
		put(0, 1, RoomType.NORMAL, Checkmark.WHITE, true, 1, "Layers", 2, 8)
		put(1, 1, RoomType.NORMAL, Checkmark.WHITE, true, 1, "Layers", 2, 8)
		put(1, 0, RoomType.ENTRANCE, Checkmark.OPENED, true, 2, "Entrance")
		put(2, 0, RoomType.NORMAL, Checkmark.UNOPENED, false, 3, "Slime", 0, 4)
		put(3, 0, RoomType.NORMAL, Checkmark.UNOPENED, false, 3, "Slime", 0, 4)
		put(4, 0, RoomType.NORMAL, Checkmark.UNOPENED, false, 3, "Slime", 0, 4)

		put(2, 1, RoomType.NORMAL, Checkmark.GREEN, true, 4, "Golden Oasis", 3, 3)
		put(3, 1, RoomType.NORMAL, Checkmark.OPENED, true, 5, "Temple", 0, 5)
		put(4, 1, RoomType.YELLOW, Checkmark.UNOPENED, false, 6, "Shadow Assassin")

		put(0, 2, RoomType.NORMAL, Checkmark.WHITE, true, 7, "Gravel", 4, 6)
		put(0, 3, RoomType.NORMAL, Checkmark.WHITE, true, 7, "Gravel", 4, 6)
		put(0, 4, RoomType.NORMAL, Checkmark.WHITE, true, 7, "Gravel", 4, 6)
		put(1, 2, RoomType.NORMAL, Checkmark.GREEN, true, 8, "Mural", 1, 1)
		put(2, 2, RoomType.PUZZLE, Checkmark.OPENED, true, 9, "Ice Path")
		put(3, 2, RoomType.NORMAL, Checkmark.UNOPENED, false, 10, "Market", 0, 6)
		put(4, 2, RoomType.NORMAL, Checkmark.UNOPENED, false, 10, "Market", 0, 6)
		put(3, 3, RoomType.NORMAL, Checkmark.UNOPENED, false, 10, "Market", 0, 6)
		put(5, 2, RoomType.PUZZLE, Checkmark.UNOPENED, false, 11, "Tic Tac Toe", 0, 1)

		put(1, 3, RoomType.NORMAL, Checkmark.WHITE, true, 12, "Small Waterfall", 1, 2)
		put(2, 3, RoomType.FAIRY, Checkmark.OPENED, true, 13, "Fairy")
		put(4, 3, RoomType.NORMAL, Checkmark.UNOPENED, false, 14, "Gold", 0, 4, mimic = true)
		put(4, 4, RoomType.NORMAL, Checkmark.UNOPENED, false, 14, "Gold", 0, 4, mimic = true)
		put(5, 3, RoomType.PUZZLE, Checkmark.UNOPENED, false, 15, "Water Board")

		put(1, 4, RoomType.NORMAL, Checkmark.GREEN, true, 16, "Criss Cross", 1, 1)
		put(2, 4, RoomType.NORMAL, Checkmark.UNOPENED, false, 17, "Cathedral", 0, 10)
		put(3, 4, RoomType.NORMAL, Checkmark.UNOPENED, false, 17, "Cathedral", 0, 10)
		put(2, 5, RoomType.NORMAL, Checkmark.UNOPENED, false, 17, "Cathedral", 0, 10)
		put(3, 5, RoomType.NORMAL, Checkmark.UNOPENED, false, 17, "Cathedral", 0, 10)

		put(0, 5, RoomType.TRAP, Checkmark.WHITE, true, 18, "New Trap", 2, 3)
		put(1, 5, RoomType.NORMAL, Checkmark.GREEN, true, 19, "Basement", 1, 1)
		put(4, 5, RoomType.BLOOD, Checkmark.UNOPENED, false, 20, "Blood")

		val doors = mutableListOf(
			DoorEdge(0, 0, horizontal = false, DoorType.MERGED, true),
			DoorEdge(0, 1, horizontal = true, DoorType.MERGED, true),
			DoorEdge(2, 0, horizontal = true, DoorType.MERGED, true),
			DoorEdge(3, 0, horizontal = true, DoorType.MERGED, true),
			DoorEdge(0, 2, horizontal = false, DoorType.MERGED, true),
			DoorEdge(0, 3, horizontal = false, DoorType.MERGED, true),
			DoorEdge(3, 2, horizontal = true, DoorType.MERGED, true),
			DoorEdge(3, 2, horizontal = false, DoorType.MERGED, true),
			DoorEdge(4, 3, horizontal = false, DoorType.MERGED, true),
			DoorEdge(2, 4, horizontal = true, DoorType.MERGED, true),
			DoorEdge(2, 5, horizontal = true, DoorType.MERGED, true),
			DoorEdge(2, 4, horizontal = false, DoorType.MERGED, true),
			DoorEdge(3, 4, horizontal = false, DoorType.MERGED, true),

			DoorEdge(1, 0, horizontal = false, DoorType.ENTRANCE, true),
			DoorEdge(1, 1, horizontal = true, DoorType.NORMAL, true),
			DoorEdge(2, 0, horizontal = false, DoorType.NORMAL, false),
			DoorEdge(2, 1, horizontal = true, DoorType.NORMAL, true),
			DoorEdge(2, 1, horizontal = false, DoorType.NORMAL, true),
			DoorEdge(3, 1, horizontal = true, DoorType.NORMAL, false),
			DoorEdge(3, 1, horizontal = false, DoorType.WITHER, true),
			DoorEdge(1, 1, horizontal = false, DoorType.NORMAL, true),
			DoorEdge(0, 2, horizontal = true, DoorType.NORMAL, true),
			DoorEdge(1, 2, horizontal = false, DoorType.NORMAL, true),
			DoorEdge(1, 3, horizontal = false, DoorType.NORMAL, true),
			DoorEdge(1, 4, horizontal = false, DoorType.NORMAL, true),
			DoorEdge(0, 5, horizontal = true, DoorType.NORMAL, true),
			DoorEdge(2, 3, horizontal = true, DoorType.WITHER, true),
			DoorEdge(2, 3, horizontal = false, DoorType.WITHER, false),
		)
		if (cheat) {
			doors.add(DoorEdge(4, 2, horizontal = true, DoorType.NORMAL, false))
			doors.add(DoorEdge(3, 3, horizontal = true, DoorType.NORMAL, false))
			doors.add(DoorEdge(4, 3, horizontal = true, DoorType.NORMAL, false))
			doors.add(DoorEdge(3, 5, horizontal = true, DoorType.BLOOD, false))
		}

		val players = listOf(
			PlayerMarker("You", DungeonClass.MAGE, 2.26f, 2.24f, 135f, self = true),
			PlayerMarker("ArcherPro", DungeonClass.ARCHER, 1.48f, 3.32f, 45f, self = false),
		)

		val stats = DungeonStats(
			floor = DungeonFloor.M5,
			hasStarted = true,
			inBoss = false,
			clearedPercent = 38,
			timeSeconds = 161,
			secretsFound = 15,
			secretsPercent = 31.9,
			secretsTotalEstimate = 47,
			crypts = 3,
			deaths = 0,
			completedPuzzles = 0,
			totalPuzzles = 2,
			failedPuzzles = 0,
			completedRooms = 11,
			unknownRooms = cells.values.count { !it.explored },
			mimicKilled = false,
			princeKilled = true,
		)

		return DungeonSnapshot(
			gridCols = 6,
			gridRows = 6,
			cells = cells,
			doors = doors,
			players = players,
			stats = stats,
			currentCell = 2 * 6 + 2,
		)
	}
}
