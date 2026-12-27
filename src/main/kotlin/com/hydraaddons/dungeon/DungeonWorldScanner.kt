package com.hydraaddons.dungeon

class DungeonWorldScanner(
	private val coreComputer: (DungeonBlockSampler, Int, Int) -> Pair<Int, Int> = Companion::computeRoomCore,
) {
	companion object {
		const val START_X = -185
		const val START_Z = -185
		const val ROOM_STEP = 32
		const val HALF_ROOM = 16
		const val EMPTY_CORE_HASH = -318865360
		private const val MIN_ROOF_Y = 66
		private const val MAX_ROOF_Y = 140
		private const val MERGE_ROOF_Y = 85

		fun worldToGrid(x: Double, z: Double): Pair<Float, Float> {
			val gx = ((x - (START_X - HALF_ROOM)) / ROOM_STEP.toDouble()).toFloat()
			val gz = ((z - (START_Z - HALF_ROOM)) / ROOM_STEP.toDouble()).toFloat()
			return gx.coerceIn(0f, 6f) to gz.coerceIn(0f, 6f)
		}

		fun worldToCellIndex(x: Double, z: Double, cols: Int, rows: Int): Int {
			val (gx, gz) = worldToGrid(x, z)
			val col = gx.toInt().coerceIn(0, cols - 1)
			val row = gz.toInt().coerceIn(0, rows - 1)
			return row * cols + col
		}

		fun computeRoomCore(sampler: DungeonBlockSampler, cx: Int, cz: Int): Pair<Int, Int> {
			val sb = StringBuilder(1024)
			var foundHighest = false
			var highestBlock = 0
			var bedrock = 0

			for (y in MAX_ROOF_Y downTo 12) {
				val kind = sampler.sample(cx, y, cz)
				if (!foundHighest) {
					if (kind != ScanBlock.AIR && kind != ScanBlock.GOLD_BLOCK) {
						foundHighest = true
						highestBlock = y
					} else {
						sb.append('0')
					}
				}
				if (foundHighest) {
					if (kind == ScanBlock.AIR && bedrock >= 2 && y < 69) {
						repeat(y - 11) { sb.append('0') }
						break
					}
					if (kind == ScanBlock.BEDROCK) {
						bedrock++
					} else {
						bedrock = 0
						if (kind == ScanBlock.SKIPPED_CORE || kind == ScanBlock.TRAPPED_CHEST) continue
					}
					sb.append(sampler.blockString(cx, y, cz))
				}
			}
			return sb.toString().hashCode() to highestBlock
		}
	}

	private val cachedRooms = mutableMapOf<Pair<Int, Int>, ScannedRoom>()
	private val cachedDoors = mutableMapOf<Triple<Int, Int, Boolean>, DoorEdge>()

	fun clear() {
		cachedRooms.clear()
		cachedDoors.clear()
	}

	fun scan(sampler: DungeonBlockSampler, floor: DungeonFloor): ScannedDungeonLayout {
		for (row in 0 until floor.rows) {
			for (col in 0 until floor.cols) {
				val key = col to row
				val existing = cachedRooms[key]
				if (existing != null && existing.roomData != null) continue
				val cx = START_X + col * ROOM_STEP
				val cz = START_Z + row * ROOM_STEP
				if (!sampler.isChunkLoaded(cx shr 4, cz shr 4)) continue
				val (coreHash, roofY) = coreComputer(sampler, cx, cz)
				if (roofY < MIN_ROOF_Y || coreHash == EMPTY_CORE_HASH) continue
				val data = DungeonRoomDatabase.findByCore(coreHash)
				val mimic = if (floor.hasMimic) scanMimic(sampler, cx, cz) else false
				val type = data?.type ?: existing?.type ?: RoomType.NORMAL
				val name = data?.name ?: existing?.name.orEmpty()
				val secrets = data?.maxSecrets ?: existing?.secrets ?: -1
				cachedRooms[key] = ScannedRoom(
					col = col,
					row = row,
					type = type,
					name = name,
					secrets = secrets,
					hasMimic = mimic || (existing?.hasMimic == true),
					coreHash = coreHash,
					roomData = data,
				)
			}
		}

		for (row in 0 until floor.rows) {
			for (col in 0 until floor.cols) {
				if ((col to row) !in cachedRooms) continue
				if (col + 1 < floor.cols && ((col + 1) to row) in cachedRooms) {
					scanSeam(sampler, col, row, horizontal = true)
				}
				if (row + 1 < floor.rows && (col to (row + 1)) in cachedRooms) {
					scanSeam(sampler, col, row, horizontal = false)
				}
			}
		}

		return ScannedDungeonLayout(
			cells = cachedRooms.toMap(),
			doors = cachedDoors.values.toList(),
		)
	}

	private fun scanMimic(sampler: DungeonBlockSampler, cx: Int, cz: Int): Boolean {
		for (dx in -12..12 step 4) {
			for (dz in -12..12 step 4) {
				val wx = cx + dx
				val wz = cz + dz
				if (!sampler.isChunkLoaded(wx shr 4, wz shr 4)) continue
				for (y in 67..84 step 3) {
					if (sampler.sample(wx, y, wz) == ScanBlock.TRAPPED_CHEST) return true
				}
			}
		}
		return false
	}

	private fun highestSolidY(sampler: DungeonBlockSampler, x: Int, z: Int): Int {
		for (y in MAX_ROOF_Y downTo MIN_ROOF_Y) {
			if (sampler.sample(x, y, z) != ScanBlock.AIR) return y
		}
		return 0
	}

	private fun scanSeam(sampler: DungeonBlockSampler, col: Int, row: Int, horizontal: Boolean) {
		val key = Triple(col, row, horizontal)
		val a = cachedRooms[col to row] ?: return
		val b = cachedRooms[if (horizontal) (col + 1) to row else col to (row + 1)] ?: return

		if (a.roomData != null && b.roomData != null && a.roomData.name == b.roomData.name) {
			cachedDoors[key] = DoorEdge(col, row, horizontal, DoorType.MERGED, opened = true)
			return
		}

		val dx = START_X + col * ROOM_STEP + if (horizontal) HALF_ROOM else 0
		val dz = START_Z + row * ROOM_STEP + if (horizontal) 0 else HALF_ROOM
		if (!sampler.isChunkLoaded(dx shr 4, dz shr 4)) return

		val roofY = highestSolidY(sampler, dx, dz)
		if (roofY < MIN_ROOF_Y) return

		val knownDifferentRooms = a.roomData != null && b.roomData != null && a.roomData.name != b.roomData.name
		if (!knownDifferentRooms && roofY >= MERGE_ROOF_Y) {
			cachedDoors[key] = DoorEdge(col, row, horizontal, DoorType.MERGED, opened = true)
			return
		}

		if (knownDifferentRooms && roofY > 82) {
			val hasArch = sampler.sample(dx, 73, dz) != ScanBlock.AIR || sampler.sample(dx, 74, dz) != ScanBlock.AIR
			val centerBlock = sampler.sample(dx, 69, dz)
			val hasDoorBlock = centerBlock == ScanBlock.COAL_BLOCK ||
				centerBlock == ScanBlock.RED_TERRACOTTA ||
				centerBlock == ScanBlock.ENTRANCE_DOOR ||
				centerBlock == ScanBlock.GLASS ||
				centerBlock == ScanBlock.AIR
			if (!hasArch || !hasDoorBlock) return
		}

		val existing = cachedDoors[key]
		var doorType = DoorType.NORMAL
		var locked = false
		var sawGlass = false
		for (y in 69..72) {
			when (sampler.sample(dx, y, dz)) {
				ScanBlock.COAL_BLOCK -> {
					doorType = DoorType.WITHER
					locked = true
					break
				}
				ScanBlock.RED_TERRACOTTA -> {
					doorType = DoorType.BLOOD
					locked = true
					break
				}
				ScanBlock.ENTRANCE_DOOR -> {
					doorType = DoorType.ENTRANCE
					locked = true
					break
				}
				ScanBlock.GLASS -> sawGlass = true
				else -> Unit
			}
		}

		if (doorType == DoorType.NORMAL && sawGlass) {
			locked = true
			doorType = when {
				existing != null && (existing.type == DoorType.WITHER || existing.type == DoorType.BLOOD || existing.type == DoorType.ENTRANCE) -> existing.type
				a.type == RoomType.BLOOD || b.type == RoomType.BLOOD -> DoorType.BLOOD
				a.type == RoomType.ENTRANCE || b.type == RoomType.ENTRANCE -> DoorType.ENTRANCE
				else -> DoorType.WITHER
			}
		}

		if (doorType == DoorType.NORMAL) {
			if (a.type == RoomType.BLOOD || b.type == RoomType.BLOOD) {
				doorType = DoorType.BLOOD
			} else if (a.type == RoomType.ENTRANCE || b.type == RoomType.ENTRANCE) {
				doorType = DoorType.ENTRANCE
			}
		}

		val centerAir = sampler.sample(dx, 69, dz) == ScanBlock.AIR
		if (existing != null && (existing.type == DoorType.WITHER || existing.type == DoorType.BLOOD || existing.type == DoorType.ENTRANCE)) {
			cachedDoors[key] = when {
				locked -> DoorEdge(col, row, horizontal, doorType, opened = false)
				centerAir -> existing.copy(opened = true)
				else -> existing
			}
		} else {
			cachedDoors[key] = DoorEdge(col, row, horizontal, doorType, opened = !locked)
		}
	}
}

object DungeonMapMerger {
	fun merge(
		vanilla: ParsedVanillaMap,
		scanned: ScannedDungeonLayout,
		cheat: Boolean,
		livePlayers: List<PlayerMarker>,
		playerClasses: Map<String, DungeonClass> = emptyMap(),
		deadPlayers: Set<String> = emptySet(),
		knownWitherDoors: Set<Triple<Int, Int, Boolean>> = emptySet(),
	): MergedDungeonMap {
		val rawCells = mutableMapOf<Pair<Int, Int>, RoomCell>()
		rawCells.putAll(vanilla.cells)

		val doorMap = linkedMapOf<Triple<Int, Int, Boolean>, DoorEdge>()
		for (door in vanilla.doors) {
			doorMap[Triple(door.col, door.row, door.horizontal)] = door
		}

		for ((pos, scannedRoom) in scanned.cells) {
			val existing = rawCells[pos]
			if (existing != null && existing.explored && existing.type != RoomType.UNKNOWN) {
				val resolvedType = if (scannedRoom.roomData != null) scannedRoom.type else existing.type
				rawCells[pos] = existing.copy(
					type = resolvedType,
					name = scannedRoom.name.ifEmpty { existing.name },
					secretsTotal = if (scannedRoom.secrets >= 0) scannedRoom.secrets else existing.secretsTotal,
					hasMimic = existing.hasMimic || (cheat && scannedRoom.hasMimic),
				)
			} else if (cheat) {
				if (existing == null) {
					rawCells[pos] = RoomCell(
						col = pos.first,
						row = pos.second,
						type = scannedRoom.type,
						checkmark = Checkmark.UNOPENED,
						explored = false,
						name = scannedRoom.name,
						secretsTotal = scannedRoom.secrets,
						hasMimic = scannedRoom.hasMimic,
					)
				} else {
					rawCells[pos] = existing.copy(
						type = if (scannedRoom.type != RoomType.EMPTY) scannedRoom.type else existing.type,
						explored = false,
						name = scannedRoom.name.ifEmpty { existing.name },
						secretsTotal = if (scannedRoom.secrets >= 0) scannedRoom.secrets else existing.secretsTotal,
						hasMimic = existing.hasMimic || scannedRoom.hasMimic,
					)
				}
			}
		}

		if (cheat) {
			for (door in scanned.doors) {
				val key = Triple(door.col, door.row, door.horizontal)
				val existing = doorMap[key]
				if (existing == null) {
					doorMap[key] = door
				} else if (existing.type == DoorType.NORMAL && door.type == DoorType.MERGED) {
					doorMap[key] = door
				} else if (existing.type == DoorType.NORMAL && (door.type == DoorType.WITHER || door.type == DoorType.BLOOD)) {
					doorMap[key] = if (existing.opened) door.copy(opened = true) else door
				}
			}
		}

		for (key in knownWitherDoors) {
			val existing = doorMap[key] ?: continue
			if (existing.type == DoorType.NORMAL) {
				doorMap[key] = existing.copy(type = DoorType.WITHER, opened = true)
			}
		}

		val mergeAdj = mutableMapOf<Pair<Int, Int>, MutableList<Pair<Int, Int>>>()
		for (door in doorMap.values) {
			if (door.type != DoorType.MERGED) continue
			val a = door.col to door.row
			val b = if (door.horizontal) (door.col + 1) to door.row else door.col to (door.row + 1)
			if (a in rawCells && b in rawCells) {
				mergeAdj.getOrPut(a) { mutableListOf() }.add(b)
				mergeAdj.getOrPut(b) { mutableListOf() }.add(a)
			}
		}

		val groupedCells = DungeonMapParser.assignGroups(rawCells, mergeAdj)
		val mergedPlayers = mergePlayers(vanilla.markers, livePlayers, playerClasses, deadPlayers)
		return MergedDungeonMap(groupedCells, doorMap.values.toList(), mergedPlayers)
	}

	private fun mergePlayers(
		mapMarkers: List<PlayerMarker>,
		livePlayers: List<PlayerMarker>,
		classes: Map<String, DungeonClass>,
		dead: Set<String>,
	): List<PlayerMarker> {
		val result = mutableListOf<PlayerMarker>()
		val seenNames = mutableSetOf<String>()
		var hasLiveSelf = false
		for (live in livePlayers) {
			if (live.self) hasLiveSelf = true
			if (live.name.isNotEmpty()) seenNames.add(live.name.lowercase())
			result.add(
				live.copy(
					dungeonClass = classes[live.name] ?: live.dungeonClass,
					dead = live.dead || live.name in dead,
				)
			)
		}
		for (marker in mapMarkers) {
			if (marker.self && hasLiveSelf) continue
			if (marker.name.isNotEmpty() && marker.name.lowercase() in seenNames) continue
			result.add(
				marker.copy(
					dungeonClass = classes[marker.name] ?: marker.dungeonClass,
					dead = marker.dead || marker.name in dead,
				)
			)
		}
		return result
	}
}
