package com.hydraaddons.dungeon

object DungeonMapParser {
	private const val MAP_SIZE = 128
	private const val COLOR_EMPTY = 0
	private const val COLOR_RED = 18
	private const val COLOR_GREEN = 30
	private const val COLOR_WHITE = 34
	private const val COLOR_ORANGE = 62
	private const val COLOR_BROWN = 63
	private const val COLOR_PURPLE = 66
	private const val COLOR_YELLOW = 74
	private const val COLOR_PINK = 82
	private const val COLOR_GRAY = 85
	private const val COLOR_BLACK = 119

	fun parse(
		colors: ByteArray,
		floor: DungeonFloor? = null,
		rawMarkers: List<RawMapMarker> = emptyList(),
	): ParsedVanillaMap {
		if (colors.size < MAP_SIZE * MAP_SIZE) return ParsedVanillaMap()
		val layout = detectLayout(colors, floor) ?: return ParsedVanillaMap()
		val (roomSize, originX, originY) = layout
		val stride = roomSize + 4
		val rawCells = mutableMapOf<Pair<Int, Int>, RoomCell>()

		for (row in 0 until 6) {
			for (col in 0 until 6) {
				val x0 = originX + col * stride
				val y0 = originY + row * stride
				if (x0 < 0 || y0 < 0 || x0 + roomSize > MAP_SIZE || y0 + roomSize > MAP_SIZE) continue
				val corner = sampleCornerColor(colors, x0, y0, roomSize)
				val type = roomType(corner)
				if (type == RoomType.EMPTY) continue
				val check = detectCheckmark(colors, x0, y0, roomSize, type)
				val explored = type != RoomType.UNKNOWN
				rawCells[col to row] = RoomCell(
					col = col,
					row = row,
					type = type,
					checkmark = check,
					explored = explored,
					name = defaultRoomName(type),
				)
			}
		}

		if (rawCells.isEmpty()) return ParsedVanillaMap()

		val doors = mutableListOf<DoorEdge>()
		val mergeAdj = mutableMapOf<Pair<Int, Int>, MutableList<Pair<Int, Int>>>()
		for ((pos, cell) in rawCells) {
			val (col, row) = pos
			val x0 = originX + col * stride
			val y0 = originY + row * stride
			val right = (col + 1) to row
			if (col + 1 < 6) {
				val rightType = rawCells[right]?.type ?: RoomType.EMPTY
				classifyHorizontalSeam(colors, x0 + roomSize, y0, roomSize, cell.type, rightType)?.let { edge ->
					doors.add(DoorEdge(col, row, horizontal = true, type = edge.first, opened = edge.second))
					if (edge.first == DoorType.MERGED && right in rawCells) {
						mergeAdj.getOrPut(pos) { mutableListOf() }.add(right)
						mergeAdj.getOrPut(right) { mutableListOf() }.add(pos)
					}
				}
			}
			val down = col to (row + 1)
			if (row + 1 < 6) {
				val downType = rawCells[down]?.type ?: RoomType.EMPTY
				classifyVerticalSeam(colors, x0, y0 + roomSize, roomSize, cell.type, downType)?.let { edge ->
					doors.add(DoorEdge(col, row, horizontal = false, type = edge.first, opened = edge.second))
					if (edge.first == DoorType.MERGED && down in rawCells) {
						mergeAdj.getOrPut(pos) { mutableListOf() }.add(down)
						mergeAdj.getOrPut(down) { mutableListOf() }.add(pos)
					}
				}
			}
		}

		val grouped = assignGroups(rawCells, mergeAdj)
		val markers = rawMarkers.map { raw ->
			val px = (raw.rawX + 128) * 0.5f
			val py = (raw.rawY + 128) * 0.5f
			val gx = (0.5f + (px - originX - roomSize / 2f) / stride).coerceIn(0f, 6f)
			val gz = (0.5f + (py - originY - roomSize / 2f) / stride).coerceIn(0f, 6f)
			val yaw = ((raw.rawRot and 15) * 22.5f) % 360f
			PlayerMarker(
				name = raw.name,
				x = gx,
				z = gz,
				yaw = yaw,
				self = raw.self,
			)
		}

		return ParsedVanillaMap(
			valid = true,
			roomSize = roomSize,
			originX = originX,
			originY = originY,
			cells = grouped,
			doors = doors,
			markers = markers,
		)
	}

	private fun colorAt(colors: ByteArray, x: Int, y: Int): Int {
		if (x !in 0 until MAP_SIZE || y !in 0 until MAP_SIZE) return 0
		return colors[y * MAP_SIZE + x].toInt() and 0xFF
	}

	private fun isRoomBaseColor(c: Int): Boolean = when (c) {
		COLOR_GREEN, COLOR_BROWN, COLOR_ORANGE, COLOR_PURPLE, COLOR_YELLOW, COLOR_PINK, COLOR_RED, COLOR_GRAY -> true
		else -> false
	}

	private fun detectLayout(colors: ByteArray, floor: DungeonFloor?): Triple<Int, Int, Int>? {
		val preferredSizes = when {
			floor != null && maxOf(floor.cols, floor.rows) <= 5 -> intArrayOf(18, 16)
			else -> intArrayOf(16, 18)
		}

		fun layout(size: Int, room: Pair<Int, Int>): Triple<Int, Int, Int> {
			val stride = size + 4
			fun origin(pixel: Int, count: Int): Int {
				val centered = (MAP_SIZE - (count * stride - 4)) / 2
				return if (centered >= 0 && pixel >= centered && (pixel - centered) % stride == 0) centered else pixel % stride
			}
			return Triple(size, origin(room.first, floor?.cols ?: 6), origin(room.second, floor?.rows ?: 6))
		}

		for (size in preferredSizes) {
			findSolidSquare(colors, size, COLOR_GREEN)?.let { return layout(size, it) }
		}
		for (size in preferredSizes) {
			findAnyRoomSquare(colors, size)?.let { return layout(size, it) }
		}
		return null
	}

	private fun findSolidSquare(colors: ByteArray, size: Int, target: Int): Pair<Int, Int>? {
		for (y in 0..(MAP_SIZE - size)) {
			for (x in 0..(MAP_SIZE - size)) {
				if (colorAt(colors, x, y) != target) continue
				if (x > 0 && colorAt(colors, x - 1, y) == target) continue
				if (y > 0 && colorAt(colors, x, y - 1) == target) continue
				if (matchesBorder(colors, x, y, size, target)) return x to y
			}
		}
		return null
	}

	private fun findAnyRoomSquare(colors: ByteArray, size: Int): Pair<Int, Int>? {
		for (y in 0..(MAP_SIZE - size)) {
			for (x in 0..(MAP_SIZE - size)) {
				val c = colorAt(colors, x, y)
				if (!isRoomBaseColor(c)) continue
				if (x > 0 && colorAt(colors, x - 1, y) == c) continue
				if (y > 0 && colorAt(colors, x, y - 1) == c) continue
				if (matchesBorder(colors, x, y, size, c)) return x to y
			}
		}
		return null
	}

	private fun matchesBorder(colors: ByteArray, x0: Int, y0: Int, size: Int, target: Int): Boolean {
		for (i in 0 until size) {
			if (colorAt(colors, x0 + i, y0) != target) return false
			if (colorAt(colors, x0 + i, y0 + size - 1) != target) return false
			if (colorAt(colors, x0, y0 + i) != target) return false
			if (colorAt(colors, x0 + size - 1, y0 + i) != target) return false
		}
		val rightOuter = colorAt(colors, x0 + size, y0)
		val bottomOuter = colorAt(colors, x0, y0 + size)
		return rightOuter != target || bottomOuter != target ||
			(x0 + size + 2 < MAP_SIZE && colorAt(colors, x0 + size + 2, y0) == target)
	}

	private fun sampleCornerColor(colors: ByteArray, x0: Int, y0: Int, size: Int): Int {
		val samples = intArrayOf(
			colorAt(colors, x0 + 1, y0 + 1),
			colorAt(colors, x0 + size - 2, y0 + 1),
			colorAt(colors, x0 + 1, y0 + size - 2),
			colorAt(colors, x0 + size - 2, y0 + size - 2),
		)
		for (s in samples) if (isRoomBaseColor(s)) return s
		return COLOR_EMPTY
	}

	private fun roomType(color: Int): RoomType = when (color) {
		COLOR_GREEN -> RoomType.ENTRANCE
		COLOR_BROWN -> RoomType.NORMAL
		COLOR_ORANGE -> RoomType.TRAP
		COLOR_PURPLE -> RoomType.PUZZLE
		COLOR_YELLOW -> RoomType.YELLOW
		COLOR_PINK -> RoomType.FAIRY
		COLOR_RED -> RoomType.BLOOD
		COLOR_GRAY -> RoomType.UNKNOWN
		else -> RoomType.EMPTY
	}

	private fun detectCheckmark(colors: ByteArray, x0: Int, y0: Int, size: Int, type: RoomType): Checkmark {
		if (type == RoomType.UNKNOWN) return Checkmark.UNOPENED
		var hasWhite = false
		var hasGreen = false
		var hasRed = false
		val pad = (size / 4).coerceAtLeast(3)
		for (y in (y0 + pad) until (y0 + size - pad)) {
			for (x in (x0 + pad) until (x0 + size - pad)) {
				when (colorAt(colors, x, y)) {
					COLOR_WHITE -> hasWhite = true
					COLOR_GREEN -> if (type != RoomType.ENTRANCE) hasGreen = true
					COLOR_RED -> if (type != RoomType.BLOOD) hasRed = true
				}
			}
		}
		return when {
			hasGreen -> Checkmark.GREEN
			hasWhite -> Checkmark.WHITE
			hasRed -> Checkmark.FAILED
			else -> Checkmark.OPENED
		}
	}

	private fun classifyHorizontalSeam(
		colors: ByteArray,
		seamX: Int,
		y0: Int,
		roomSize: Int,
		leftType: RoomType,
		rightType: RoomType,
	): Pair<DoorType, Boolean>? {
		val topColor = colorAt(colors, seamX + 1, y0 + 1)
		val botColor = colorAt(colors, seamX + 1, y0 + roomSize - 2)
		val midColor = colorAt(colors, seamX + 1, y0 + roomSize / 2)
		if (leftType == rightType && leftType != RoomType.UNKNOWN && isRoomBaseColor(topColor) && topColor == botColor && topColor == midColor) {
			return DoorType.MERGED to true
		}
		return doorFromColor(midColor, leftType, rightType)
	}

	private fun classifyVerticalSeam(
		colors: ByteArray,
		x0: Int,
		seamY: Int,
		roomSize: Int,
		topType: RoomType,
		botType: RoomType,
	): Pair<DoorType, Boolean>? {
		val leftColor = colorAt(colors, x0 + 1, seamY + 1)
		val rightColor = colorAt(colors, x0 + roomSize - 2, seamY + 1)
		val midColor = colorAt(colors, x0 + roomSize / 2, seamY + 1)
		if (topType == botType && topType != RoomType.UNKNOWN && isRoomBaseColor(leftColor) && leftColor == rightColor && leftColor == midColor) {
			return DoorType.MERGED to true
		}
		return doorFromColor(midColor, topType, botType)
	}

	private fun doorFromColor(color: Int, a: RoomType, b: RoomType): Pair<DoorType, Boolean>? {
		val bothExplored = a != RoomType.UNKNOWN && a != RoomType.EMPTY && b != RoomType.UNKNOWN && b != RoomType.EMPTY
		return when (color) {
			COLOR_BLACK -> DoorType.WITHER to false
			COLOR_RED -> DoorType.BLOOD to false
			COLOR_GREEN -> DoorType.ENTRANCE to bothExplored
			COLOR_BROWN, COLOR_GRAY, COLOR_ORANGE, COLOR_PURPLE, COLOR_YELLOW, COLOR_PINK ->
				DoorType.NORMAL to bothExplored
			else -> null
		}
	}

	internal fun assignGroups(
		cells: Map<Pair<Int, Int>, RoomCell>,
		mergeAdj: Map<Pair<Int, Int>, List<Pair<Int, Int>>>,
	): Map<Pair<Int, Int>, RoomCell> {
		val visited = mutableSetOf<Pair<Int, Int>>()
		val out = mutableMapOf<Pair<Int, Int>, RoomCell>()
		var nextGroup = 1
		for (pos in cells.keys.sortedWith(compareBy({ it.second }, { it.first }))) {
			if (pos in visited) continue
			val groupId = nextGroup++
			val component = mutableListOf<Pair<Int, Int>>()
			val queue = ArrayDeque<Pair<Int, Int>>()
			queue.add(pos)
			visited.add(pos)
			while (queue.isNotEmpty()) {
				val cur = queue.removeFirst()
				component.add(cur)
				for (n in mergeAdj[cur].orEmpty()) {
					if (n in cells && n !in visited) {
						visited.add(n)
						queue.add(n)
					}
				}
			}
			val bestCheck = component.mapNotNull { cells[it]?.checkmark }.maxByOrNull { checkmarkPriority(it) } ?: Checkmark.NONE
			val bestExplored = component.any { cells[it]?.explored == true }
			val bestType = component.mapNotNull { cells[it]?.type }.firstOrNull { it != RoomType.UNKNOWN } ?: RoomType.UNKNOWN
			val bestName = component.mapNotNull { cells[it]?.name?.takeIf(String::isNotEmpty) }.firstOrNull().orEmpty()
			val bestSecretsFound = component.mapNotNull { cells[it]?.secretsFound?.takeIf { s -> s >= 0 } }.maxOrNull() ?: -1
			val bestSecretsTotal = component.mapNotNull { cells[it]?.secretsTotal?.takeIf { s -> s >= 0 } }.maxOrNull() ?: -1
			val anyMimic = component.any { cells[it]?.hasMimic == true }
			for (member in component) {
				val base = cells.getValue(member)
				out[member] = base.copy(
					type = if (bestExplored) bestType else base.type,
					checkmark = bestCheck,
					explored = bestExplored,
					groupId = groupId,
					name = bestName.ifEmpty { base.name },
					secretsFound = bestSecretsFound,
					secretsTotal = bestSecretsTotal,
					hasMimic = anyMimic,
				)
			}
		}
		return out
	}

	private fun checkmarkPriority(c: Checkmark): Int = when (c) {
		Checkmark.GREEN -> 5
		Checkmark.FAILED -> 4
		Checkmark.WHITE -> 3
		Checkmark.OPENED -> 2
		Checkmark.UNOPENED -> 1
		Checkmark.NONE -> 0
	}

	internal fun defaultRoomName(type: RoomType): String = when (type) {
		RoomType.ENTRANCE -> "Entrance"
		RoomType.BLOOD -> "Blood"
		RoomType.FAIRY -> "Fairy"
		RoomType.TRAP -> "Trap"
		RoomType.YELLOW -> "Miniboss"
		RoomType.PUZZLE -> "Puzzle"
		else -> ""
	}
}
