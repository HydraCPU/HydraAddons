package com.hydraaddons.dungeon

import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Blocks
import kotlin.math.roundToInt

data class ResolvedRoomFrame(
	val name: String,
	val type: RoomType,
	val shape: String,
	val centerPos: BlockPos,
	val clayPos: BlockPos,
	val rotation: Int,
	val gridX: Int,
	val gridZ: Int,
	val tiles: List<Pair<Int, Int>>,
)

object DungeonRoomFrameResolver {
	private val cardinals = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)

	fun highestSolidY(level: ClientLevel, pos: BlockPos.MutableBlockPos, x: Int, z: Int): Int {
		if (!level.hasChunk(x shr 4, z shr 4)) return 0
		for (y in 140 downTo 66) {
			val state = level.getBlockState(pos.set(x, y, z))
			if (!state.isAir && state.block !== Blocks.GOLD_BLOCK) return y
		}
		return 0
	}

	fun resolveAtPlayer(level: ClientLevel, x: Double, z: Double): ResolvedRoomFrame? {
		val rx = ((x - DungeonRoomGeometry.START_X) / DungeonRoomGeometry.ROOM_SIZE.toDouble()).roundToInt().coerceIn(0, 5)
		val rz = ((z - DungeonRoomGeometry.START_Z) / DungeonRoomGeometry.ROOM_SIZE.toDouble()).roundToInt().coerceIn(0, 5)
		return resolveTile(level, rx, rz)
	}

	fun resolveTile(level: ClientLevel, rx: Int, rz: Int): ResolvedRoomFrame? {
		val info = DungeonMapService.scannedRoom(rz * 6 + rx) ?: return null
		val roomData = info.roomData
		val name = info.name
		if (name.isEmpty()) return null

		val shape = roomData?.shape ?: "1x1"
		val expectedTiles = when (shape) {
			"1x2" -> 2
			"1x3", "L" -> 3
			"1x4", "2x2" -> 4
			else -> 1
		}

		val pos = BlockPos.MutableBlockPos()
		val tiles = mutableListOf<Pair<Int, Int>>()
		if (expectedTiles <= 1) {
			tiles.add(rx to rz)
		} else {
			val visited = BooleanArray(36)
			val queue = ArrayDeque<Pair<Int, Int>>()
			visited[rz * 6 + rx] = true
			queue.add(rx to rz)
			while (queue.isNotEmpty()) {
				val (tx, tz) = queue.removeFirst()
				tiles.add(tx to tz)
				val cx = DungeonRoomGeometry.START_X + tx * DungeonRoomGeometry.ROOM_SIZE
				val cz = DungeonRoomGeometry.START_Z + tz * DungeonRoomGeometry.ROOM_SIZE
				for ((dx, dz) in cardinals) {
					val nx = tx + dx
					val nz = tz + dz
					if (nx !in 0..5 || nz !in 0..5) continue
					val nIdx = nz * 6 + nx
					if (visited[nIdx]) continue
					val ncx = DungeonRoomGeometry.START_X + nx * DungeonRoomGeometry.ROOM_SIZE
					val ncz = DungeonRoomGeometry.START_Z + nz * DungeonRoomGeometry.ROOM_SIZE
					val midRoof = highestSolidY(level, pos, (cx + ncx) / 2, (cz + ncz) / 2)
					if (midRoof <= 0 || DoorEspState.isDoorRoof(midRoof)) continue
					val neighbor = DungeonMapService.scannedRoom(nIdx) ?: continue
					if (neighbor.name != name) continue
					visited[nIdx] = true
					queue.add(nx to nz)
				}
			}
			if (tiles.size < expectedTiles) return null
		}

		val mainTile = tiles.minWith(compareBy({ it.first }, { it.second }))
		val mainX = DungeonRoomGeometry.START_X + mainTile.first * DungeonRoomGeometry.ROOM_SIZE
		val mainZ = DungeonRoomGeometry.START_Z + mainTile.second * DungeonRoomGeometry.ROOM_SIZE
		val roofY = highestSolidY(level, pos, mainX, mainZ)
		if (roofY <= 0) return null

		var clayPos: BlockPos? = null
		var rotation = -1
		val blueTerracotta = Blocks.DYED_TERRACOTTA.blue()

		if (name.equals("Fairy", ignoreCase = true)) {
			clayPos = BlockPos(mainX - DungeonRoomGeometry.HALF_ROOM, 0, mainZ - DungeonRoomGeometry.HALF_ROOM)
			rotation = 0
		} else if (shape != "L") {
			var minX = Int.MAX_VALUE
			var maxX = Int.MIN_VALUE
			var minZ = Int.MAX_VALUE
			var maxZ = Int.MIN_VALUE
			for ((tx, tz) in tiles) {
				val wx = DungeonRoomGeometry.START_X + tx * DungeonRoomGeometry.ROOM_SIZE
				val wz = DungeonRoomGeometry.START_Z + tz * DungeonRoomGeometry.ROOM_SIZE
				if (wx < minX) minX = wx
				if (wx > maxX) maxX = wx
				if (wz < minZ) minZ = wz
				if (wz > maxZ) maxZ = wz
			}
			val h = DungeonRoomGeometry.HALF_ROOM
			val cornersX = intArrayOf(minX - h, maxX + h, maxX + h, minX - h)
			val cornersZ = intArrayOf(minZ - h, minZ - h, maxZ + h, maxZ + h)
			for (i in 0..3) {
				if (!level.hasChunk(cornersX[i] shr 4, cornersZ[i] shr 4)) continue
				if (level.getBlockState(pos.set(cornersX[i], roofY, cornersZ[i])).`is`(blueTerracotta)) {
					clayPos = BlockPos(cornersX[i], 0, cornersZ[i])
					rotation = i * 90
					break
				}
			}
		} else {
			outer@ for ((tx, tz) in tiles) {
				val wx = DungeonRoomGeometry.START_X + tx * DungeonRoomGeometry.ROOM_SIZE
				val wz = DungeonRoomGeometry.START_Z + tz * DungeonRoomGeometry.ROOM_SIZE
				for (i in DungeonRoomGeometry.CORNER_OFFSETS.indices) {
					val cx = wx + DungeonRoomGeometry.CORNER_OFFSETS[i].first
					val cz = wz + DungeonRoomGeometry.CORNER_OFFSETS[i].second
					if (!level.hasChunk(cx shr 4, cz shr 4)) return null
					if (level.getBlockState(pos.set(cx, roofY, cz)).`is`(blueTerracotta)) {
						clayPos = BlockPos(cx, 0, cz)
						rotation = i * 90
						break@outer
					}
				}
			}
		}

		val resolvedClay = clayPos ?: return null
		if (rotation < 0) return null

		val centerPos = BlockPos(
			DungeonRoomGeometry.START_X + rx * DungeonRoomGeometry.ROOM_SIZE,
			0,
			DungeonRoomGeometry.START_Z + rz * DungeonRoomGeometry.ROOM_SIZE,
		)
		return ResolvedRoomFrame(
			name = name,
			type = info.type,
			shape = shape,
			centerPos = centerPos,
			clayPos = resolvedClay,
			rotation = rotation,
			gridX = rx,
			gridZ = rz,
			tiles = tiles,
		)
	}
}
