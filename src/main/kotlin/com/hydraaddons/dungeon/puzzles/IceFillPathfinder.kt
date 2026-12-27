package com.hydraaddons.dungeon.puzzles

import com.hydraaddons.dungeon.GridVec

object IceFillPathfinder {
	private val entrances = listOf(GridVec(15, 70, 7), GridVec(15, 71, 12), GridVec(15, 72, 19))
	private val exits = listOf(GridVec(15, 70, 10), GridVec(15, 71, 17), GridVec(15, 72, 26))
	private val directions = arrayOf(
		0 to -1,
		0 to 1,
		-1 to 0,
		1 to 0,
	)

	fun scan(isWalkableIce: (GridVec) -> Boolean?): Set<GridVec>? {
		val spaces = HashSet<GridVec>()
		for (x in 0..30) {
			for (z in 0..30) {
				for (y in 70..72) {
					val pos = GridVec(x, y, z)
					val ok = isWalkableIce(pos) ?: return null
					if (ok) spaces.add(pos)
				}
			}
		}
		return spaces
	}

	fun solveFloors(spaces: Set<GridVec>, cancelled: () -> Boolean = { false }): List<List<GridVec>>? {
		val floors = ArrayList<List<GridVec>>(3)
		for ((index, start) in entrances.withIndex()) {
			if (cancelled() || start !in spaces) return null
			val floor = mutableSetOf(start)
			val queue = ArrayDeque<GridVec>().apply { add(start) }
			while (queue.isNotEmpty()) {
				val current = queue.removeFirst()
				for ((dx, dz) in directions) {
					val next = GridVec(current.x + dx, current.y, current.z + dz)
					if (next in spaces && floor.add(next)) queue.add(next)
				}
			}
			val exit = exits[index]
			val end = floor.minBy { it.distSq(exit) }
			val solution = Puzzle(floor, start, end, cancelled).solve() ?: return null
			val full = ArrayList<GridVec>(solution.size + 1)
			full.addAll(solution)
			if (end != exit) full.add(exit)
			floors.add(full)
		}
		return floors
	}

	private class Puzzle(
		private val spaces: Set<GridVec>,
		private val start: GridVec,
		private val end: GridVec,
		private val cancelled: () -> Boolean,
	) {
		private val graph: Map<GridVec, List<Pair<Int, GridVec>>> = spaces.associateWith { pos ->
			directions.mapIndexedNotNull { dirIdx, (dx, dz) ->
				val next = GridVec(pos.x + dx, pos.y, pos.z + dz)
				if (next in spaces) dirIdx to next else null
			}
		}
		private val seen = HashSet<GridVec>(spaces.size * 2)
		private val stack = ArrayDeque<GridVec>(spaces.size)

		private fun remainingConnected(current: GridVec, visited: Set<GridVec>): Boolean {
			val remaining = spaces.size - visited.size + 1
			seen.clear()
			stack.clear()
			seen.add(current)
			stack.add(current)
			while (stack.isNotEmpty()) {
				val pos = stack.removeLast()
				var degree = 0
				for ((_, next) in graph.getValue(pos)) {
					if (next == current || next !in visited) {
						degree++
						if (seen.add(next)) stack.add(next)
					}
				}
				if (pos != current && pos != end && degree < 2) return false
			}
			return seen.size == remaining
		}

		fun solve(): List<GridVec>? {
			fun search(stopAtFirst: Boolean, costBound: Int): Pair<List<GridVec>, Int>? {
				var bestCost = costBound
				var bestPath: List<GridVec>? = null
				val visited = mutableSetOf(start)
				val path = ArrayList<GridVec>(spaces.size).apply { add(start) }

				fun dfs(current: GridVec, lastDir: Int, lastWasTurn: Boolean, cost: Int): Boolean {
					if (cancelled()) return true
					if (cost >= bestCost) return false
					if (visited.size == spaces.size) {
						if (current != end) return false
						bestCost = cost
						bestPath = path.toList()
						return stopAtFirst
					}
					if (current == end) return false

					val candidates = graph.getValue(current)
						.filter { (_, pos) -> pos !in visited }
						.sortedWith(
							compareBy(
								{ (_, pos) -> graph.getValue(pos).count { (_, next) -> next !in visited } },
								{ (dir, _) -> if (dir == lastDir) 0 else 1 },
							)
						)

					for ((dir, next) in candidates) {
						val turned = lastDir >= 0 && dir != lastDir
						val stepCost = cost + if (turned) {
							val (ldx, ldz) = directions[lastDir]
							val straight = GridVec(current.x + ldx, current.y, current.z + ldz)
							1 + (if (straight in spaces) 5 else 0) + (if (lastWasTurn) 2 else 0)
						} else 0
						if (stepCost >= bestCost) continue

						visited.add(next)
						path.add(next)
						val stop = remainingConnected(next, visited) && dfs(next, dir, turned, stepCost)
						path.removeAt(path.lastIndex)
						visited.remove(next)
						if (stop) return true
					}
					return false
				}

				dfs(start, -1, false, 0)
				if (cancelled()) return null
				return bestPath?.let { it to bestCost }
			}

			val fallback = search(stopAtFirst = true, costBound = Int.MAX_VALUE) ?: return null
			return search(stopAtFirst = false, costBound = fallback.second)?.first ?: fallback.first
		}
	}
}
