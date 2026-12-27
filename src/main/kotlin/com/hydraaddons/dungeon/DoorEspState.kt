package com.hydraaddons.dungeon

import java.util.Arrays
import kotlin.math.min
import kotlin.math.roundToInt

class DoorEspState {
	companion object {
		const val START_X = -185
		const val START_Z = -185
		const val STEP = 16
		const val GRID_SIDE = 11
		const val EDGE_COUNT = GRID_SIDE * GRID_SIDE
		const val ROOM_SIDE = 6
		const val ROOM_COUNT = ROOM_SIDE * ROOM_SIDE
		const val DOOR_NONE = 0
		const val DOOR_WITHER = 1
		const val DOOR_BLOOD = 2
		const val DOOR_ENTRANCE = 3

		fun isDoorRoof(roofY: Int): Boolean = roofY == 73 || roofY == 74 || roofY == 81 || roofY == 82

		fun playerCell(x: Double, z: Double): Int {
			val rx = ((x - START_X) / 32.0).roundToInt()
			val rz = ((z - START_Z) / 32.0).roundToInt()
			return if (rx !in 0 until ROOM_SIDE || rz !in 0 until ROOM_SIDE) -1 else rz * ROOM_SIDE + rx
		}

		fun firstCell(edgeIndex: Int): Int {
			if (edgeIndex !in 0 until EDGE_COUNT) return -1
			val row = edgeIndex / GRID_SIDE
			val col = edgeIndex % GRID_SIDE
			if ((row and 1) == (col and 1)) return -1
			return (row / 2) * ROOM_SIDE + col / 2
		}

		fun secondCell(edgeIndex: Int): Int {
			val first = firstCell(edgeIndex)
			if (first < 0) return -1
			return first + if (((edgeIndex / GRID_SIDE) and 1) == 0) 1 else ROOM_SIDE
		}

		fun destination(edgeIndex: Int, roomCells: Set<Int>): Int {
			val first = firstCell(edgeIndex)
			val second = secondCell(edgeIndex)
			if (first < 0) return -1
			val inFirst = first in roomCells
			val inSecond = second in roomCells
			return when {
				inFirst == inSecond -> -1
				inFirst -> second
				else -> first
			}
		}

		fun next(candidates: List<Candidate>, currentRoom: Set<Int>, openPassages: BooleanArray): Candidate? {
			val distance = IntArray(ROOM_COUNT) { -1 }
			val queue = IntArray(ROOM_COUNT)
			var head = 0
			var tail = 0
			for (cell in currentRoom) {
				if (cell in 0 until ROOM_COUNT && distance[cell] < 0) {
					distance[cell] = 0
					queue[tail++] = cell
				}
			}
			while (head < tail) {
				val cell = queue[head++]
				val x = cell % ROOM_SIDE
				val z = cell / ROOM_SIDE
				for (dir in 0 until 4) {
					val nx = x + when (dir) {
						0 -> -1
						1 -> 1
						else -> 0
					}
					val nz = z + when (dir) {
						2 -> -1
						3 -> 1
						else -> 0
					}
					if (nx !in 0 until ROOM_SIDE || nz !in 0 until ROOM_SIDE) continue
					val nextCell = nz * ROOM_SIDE + nx
					val edge = (z + nz) * GRID_SIDE + x + nx
					if (edge !in openPassages.indices || !openPassages[edge] || distance[nextCell] >= 0) continue
					distance[nextCell] = distance[cell] + 1
					queue[tail++] = nextCell
				}
			}
			var best: Candidate? = null
			var bestSteps = Int.MAX_VALUE
			for (candidate in candidates) {
				val first = firstCell(candidate.index)
				val second = secondCell(candidate.index)
				if (first < 0) continue
				val steps = when {
					distance[first] < 0 -> distance[second]
					distance[second] < 0 -> distance[first]
					else -> min(distance[first], distance[second])
				}
				if (steps < 0) continue
				if (steps < bestSteps || (steps == bestSteps && (best == null || candidate.distanceSquared < best.distanceSquared))) {
					best = candidate
					bestSteps = steps
				}
			}
			return best
		}

		fun outgoingLockedDoor(roomCell: Int, lockedDoors: List<Candidate>): Candidate? {
			if (roomCell !in 0 until ROOM_COUNT) return null
			var best: Candidate? = null
			for (door in lockedDoors) {
				if (firstCell(door.index) != roomCell && secondCell(door.index) != roomCell) continue
				if (best == null || (!door.blood && best.blood) || (door.blood == best.blood && door.distanceSquared < best.distanceSquared)) {
					best = door
				}
			}
			return best
		}

		fun doorColor(
			blood: Boolean,
			hasWitherKey: Boolean,
			hasBloodKey: Boolean,
			lockedWitherColor: Int = DoorEspModule.DEFAULT_LOCKED_COLOR,
			lockedBloodColor: Int = DoorEspModule.DEFAULT_BLOOD_COLOR,
			keyReadyColor: Int = DoorEspModule.DEFAULT_READY_COLOR,
		): Int = if (blood) {
			if (hasBloodKey) keyReadyColor else lockedBloodColor
		} else {
			if (hasWitherKey) keyReadyColor else lockedWitherColor
		}

		fun exitColor(
			isFairyDestination: Boolean,
			outgoingLocked: Candidate?,
			hasWitherKey: Boolean,
			hasBloodKey: Boolean,
			lockedWitherColor: Int = DoorEspModule.DEFAULT_LOCKED_COLOR,
			lockedBloodColor: Int = DoorEspModule.DEFAULT_BLOOD_COLOR,
			keyReadyColor: Int = DoorEspModule.DEFAULT_READY_COLOR,
			normalColor: Int = DoorEspModule.DEFAULT_NORMAL_COLOR,
		): Int {
			if (!isFairyDestination || outgoingLocked == null) return normalColor
			return doorColor(
				blood = outgoingLocked.blood,
				hasWitherKey = hasWitherKey,
				hasBloodKey = hasBloodKey,
				lockedWitherColor = lockedWitherColor,
				lockedBloodColor = lockedBloodColor,
				keyReadyColor = keyReadyColor,
			)
		}
	}

	data class Candidate(val index: Int, val blood: Boolean, val distanceSquared: Double)

	private val visited = BooleanArray(ROOM_COUNT)
	private val seenKind = IntArray(EDGE_COUNT)

	fun reset() {
		Arrays.fill(visited, false)
		Arrays.fill(seenKind, DOOR_NONE)
	}

	fun visit(cell: Int) {
		if (cell in 0 until ROOM_COUNT) visited[cell] = true
	}

	fun isVisited(cell: Int): Boolean = cell in 0 until ROOM_COUNT && visited[cell]

	fun recordLockedWitherDoor(edgeIndex: Int) {
		if (edgeIndex in 0 until EDGE_COUNT) seenKind[edgeIndex] = DOOR_WITHER
	}

	fun recordLockedBloodDoor(edgeIndex: Int) {
		if (edgeIndex in 0 until EDGE_COUNT) seenKind[edgeIndex] = DOOR_BLOOD
	}

	fun recordLockedEntranceDoor(edgeIndex: Int) {
		if (edgeIndex in 0 until EDGE_COUNT) seenKind[edgeIndex] = DOOR_ENTRANCE
	}

	fun recordOpenPassage(edgeIndex: Int) {
		if (edgeIndex in 0 until EDGE_COUNT) seenKind[edgeIndex] = DOOR_NONE
	}

	fun classifyReplacedLockedDoor(
		edgeIndex: Int,
		isGlass: Boolean,
		mapDoorType: DoorType?,
		touchesBlood: Boolean,
		touchesEntrance: Boolean,
	): Int {
		if (edgeIndex !in 0 until EDGE_COUNT) return DOOR_NONE
		val remembered = seenKind[edgeIndex]
		if (remembered != DOOR_NONE) return remembered
		if (!isGlass) return DOOR_NONE
		return when {
			mapDoorType == DoorType.BLOOD || touchesBlood -> DOOR_BLOOD
			mapDoorType == DoorType.ENTRANCE || touchesEntrance -> DOOR_ENTRANCE
			else -> DOOR_WITHER
		}
	}
}
