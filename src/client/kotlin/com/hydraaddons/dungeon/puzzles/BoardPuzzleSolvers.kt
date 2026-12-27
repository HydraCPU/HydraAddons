package com.hydraaddons.dungeon.puzzles

import com.hydraaddons.dungeon.DungeonRoomGeometry
import com.hydraaddons.dungeon.GridVec
import com.hydraaddons.dungeon.ResolvedRoomFrame
import com.hydraaddons.module.ModuleState
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.tags.BlockTags
import net.minecraft.world.entity.monster.Silverfish
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.ButtonBlock
import net.minecraft.world.level.block.ChestBlock
import net.minecraft.world.level.block.LeverBlock
import net.minecraft.world.level.block.WallSignBlock
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.EnumMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

class IceFillClientSolver : ClientPuzzleSolver {
	companion object {
		private const val LINE_COLOR = 0x00FF00
		private val executor = Executors.newSingleThreadExecutor { r ->
			Thread(r, "hydra-icefill-solver").apply { isDaemon = true }
		}
	}

	private val lock = Any()
	@Volatile private var solvedPaths: List<List<BlockPos>> = emptyList()
	private var activeRoom: ResolvedRoomFrame? = null
	private var snapshot: Set<GridVec> = emptySet()
	private var scanCooldown = 0
	private val generation = AtomicInteger(0)

	override fun isEnabled(state: ModuleState): Boolean = state.bool(PuzzleSolversModule.ICE_FILL)

	override fun onRoomEnter(mc: Minecraft, room: ResolvedRoomFrame) {
		if (room.name != "Ice Fill" || mc.level == null) return
		reset()
		activeRoom = room
		refreshBoard(mc.level!!)
	}

	override fun onClientTick(mc: Minecraft, state: ModuleState) {
		val level = mc.level ?: return
		if (activeRoom == null) return
		if (--scanCooldown <= 0) refreshBoard(level)
	}

	private fun refreshBoard(level: ClientLevel) {
		scanCooldown = 6
		val room = activeRoom ?: return
		val clay = GridVec(room.clayPos.x, 0, room.clayPos.z)
		val rot = room.rotation
		val pos = BlockPos.MutableBlockPos()
		val spaces = IceFillPathfinder.scan { rel ->
			val real = DungeonRoomGeometry.realFromClay(rel, clay, rot)
			if (!level.hasChunk(real.x shr 4, real.z shr 4)) return@scan null
			val floorBlock = level.getBlockState(pos.set(real.x, real.y - 1, real.z)).block
			(floorBlock === Blocks.ICE || floorBlock === Blocks.PACKED_ICE) &&
				level.getBlockState(pos.set(real.x, real.y, real.z)).isAir
		} ?: return

		if (spaces == snapshot) return
		snapshot = spaces
		val gen = invalidatePath()
		if (spaces.isEmpty()) return

		executor.submit {
			val cancelled = { generation.get() != gen || Thread.currentThread().isInterrupted }
			val floors = IceFillPathfinder.solveFloors(spaces, cancelled) ?: return@submit
			if (cancelled()) return@submit
			val worldPaths = floors.map { floor ->
				floor.map { rel ->
					val w = DungeonRoomGeometry.realFromClay(rel, clay, rot)
					BlockPos(w.x, w.y, w.z)
				}
			}
			synchronized(lock) {
				if (!cancelled()) solvedPaths = worldPaths
			}
		}
	}

	private fun invalidatePath(): Int {
		synchronized(lock) {
			solvedPaths = emptyList()
			return generation.incrementAndGet()
		}
	}

	override fun render(mc: Minecraft, state: ModuleState, serverTick: Long, partialTick: Float) {
		val paths = solvedPaths
		if (paths.isEmpty()) return
		for (path in paths) {
			for (i in 1 until path.size) {
				val prev = path[i - 1]
				val curr = path[i]
				PuzzleRender.line(
					Vec3(prev.x + 0.5, prev.y + 0.01, prev.z + 0.5),
					Vec3(curr.x + 0.5, curr.y + 0.01, curr.z + 0.5),
					LINE_COLOR,
				)
			}
		}
	}

	override fun reset() {
		activeRoom = null
		snapshot = emptySet()
		scanCooldown = 0
		invalidatePath()
	}
}

class IcePathClientSolver : ClientPuzzleSolver {
	companion object {
		private const val FIRST_SEGMENT_COLOR = 0x00FF00
		private const val OTHER_SEGMENT_COLOR = 0xFF0000
	}

	private data class PathSegment(val start: Vec3, val end: Vec3)

	private var inPath = false
	private var roomCenter: GridVec? = null
	private var roomRotation = 0
	private var grid: Array<IntArray>? = null
	private var silverfish: Silverfish? = null
	private var lastGridPos: IcePathLogic.GridPos? = null
	private val currentSolution = ConcurrentLinkedQueue<PathSegment>()

	override fun isEnabled(state: ModuleState): Boolean = state.bool(PuzzleSolversModule.ICE_PATH)

	override fun onRoomEnter(mc: Minecraft, room: ResolvedRoomFrame) {
		val level = mc.level ?: return
		if (room.name != "Ice Path") return
		inPath = true
		roomCenter = GridVec(room.centerPos.x, 0, room.centerPos.z)
		roomRotation = 360 - room.rotation
		grid = buildGrid(level, roomCenter!!, roomRotation)
		silverfish = null
		lastGridPos = null
		currentSolution.clear()
	}

	override fun onClientTick(mc: Minecraft, state: ModuleState) {
		val center = roomCenter ?: return
		val level = mc.level ?: return
		if (!inPath) return
		if (silverfish == null || silverfish!!.isRemoved) {
			val area = AABB(
				center.x - 10.0, 67.0, center.z - 10.0,
				center.x + 10.0, 68.0, center.z + 10.0,
			)
			val found = level.getEntitiesOfClass(Silverfish::class.java, area)
			if (found.isEmpty()) return
			silverfish = found.first()
			lastGridPos = null
		}
		val fish = silverfish ?: return
		val fishGrid = worldToGrid(fish.blockPosition(), center, roomRotation)
		if (fishGrid != null && fishGrid != lastGridPos) {
			lastGridPos = fishGrid
			var handled = false
			val head = currentSolution.peek()
			if (head != null) {
				if (abs(fish.x - head.end.x) + abs(fish.z - head.end.z) <= 0.8) {
					currentSolution.poll()
					handled = true
				} else if (isOnSegment(fish.x, fish.z, head)) {
					handled = true
				}
			}
			if (!handled) recalculatePath(level, fishGrid, center)
		}
	}

	override fun render(mc: Minecraft, state: ModuleState, serverTick: Long, partialTick: Float) {
		if (!inPath || currentSolution.isEmpty() || (silverfish != null && silverfish!!.isRemoved)) return
		var index = 0
		for (seg in currentSolution) {
			PuzzleRender.line(seg.start, seg.end, if (index == 0) FIRST_SEGMENT_COLOR else OTHER_SEGMENT_COLOR)
			index++
		}
	}

	override fun reset() {
		inPath = false
		roomCenter = null
		grid = null
		silverfish = null
		lastGridPos = null
		currentSolution.clear()
	}

	private fun isOnSegment(x: Double, z: Double, seg: PathSegment): Boolean {
		val pad = 0.8
		return x in (minOf(seg.start.x, seg.end.x) - pad)..(maxOf(seg.start.x, seg.end.x) + pad) &&
			z in (minOf(seg.start.z, seg.end.z) - pad)..(maxOf(seg.start.z, seg.end.z) + pad)
	}

	private fun recalculatePath(level: ClientLevel, fishPos: IcePathLogic.GridPos, center: GridVec) {
		val g = grid ?: buildGrid(level, center, roomRotation).also { grid = it }
		val path = IcePathLogic.solveBfs(g, fishPos)
		if (path.size < 2) return
		currentSolution.clear()
		for (i in 0 until path.size - 1) {
			currentSolution.add(PathSegment(gridToWorld(path[i], center, roomRotation), gridToWorld(path[i + 1], center, roomRotation)))
		}
	}

	private fun buildGrid(level: ClientLevel, center: GridVec, rotation: Int): Array<IntArray> {
		val g = Array(IcePathLogic.GRID_SIZE) { IntArray(IcePathLogic.GRID_SIZE) }
		val pos = BlockPos.MutableBlockPos()
		for (z in 0 until IcePathLogic.GRID_SIZE) {
			for (x in 0 until IcePathLogic.GRID_SIZE) {
				val w = DungeonRoomGeometry.realFromCenter(GridVec(IcePathLogic.MIN_OFFSET + x, 67, IcePathLogic.MIN_OFFSET + z), center, rotation)
				g[z][x] = if (level.getBlockState(pos.set(w.x, w.y, w.z)).isAir) 0 else 1
			}
		}
		return g
	}

	private fun worldToGrid(pos: BlockPos, center: GridVec, rotation: Int): IcePathLogic.GridPos? {
		val rel = DungeonRoomGeometry.rotate(GridVec(pos.x - center.x, 0, pos.z - center.z), -rotation)
		val gx = rel.x - IcePathLogic.MIN_OFFSET
		val gz = rel.z - IcePathLogic.MIN_OFFSET
		if (gx !in 0 until IcePathLogic.GRID_SIZE || gz !in 0 until IcePathLogic.GRID_SIZE) return null
		return IcePathLogic.GridPos(gx, gz)
	}

	private fun gridToWorld(point: IcePathLogic.GridPos, center: GridVec, rotation: Int): Vec3 {
		val w = DungeonRoomGeometry.realFromCenter(GridVec(IcePathLogic.MIN_OFFSET + point.x, 66, IcePathLogic.MIN_OFFSET + point.z), center, rotation)
		return Vec3(w.x + 0.5, 67.5, w.z + 0.5)
	}
}

class BoulderClientSolver : ClientPuzzleSolver {
	companion object {
		private const val BOX_COLOR = 0x0000FF
		private const val CLICK_COLOR = 0xFF0000
	}

	private data class BoulderMove(val box: BlockPos, val click: BlockPos)

	private val currentSolution = mutableListOf<BoulderMove>()
	private var inBoulder = false
	private var roomCenter = GridVec(0, 0, 0)
	private var rotation = 0

	override fun isEnabled(state: ModuleState): Boolean = state.bool(PuzzleSolversModule.BOULDER)

	override fun onRoomEnter(mc: Minecraft, room: ResolvedRoomFrame) {
		if (room.name != "Boulder") return
		inBoulder = true
		rotation = 360 - room.rotation + 180
		roomCenter = GridVec(room.centerPos.x, 0, room.centerPos.z)
		solve(mc.level)
	}

	override fun onRightClickBlock(mc: Minecraft, state: ModuleState, pos: BlockPos, inBoss: Boolean, serverTick: Long): Boolean {
		if (!inBoulder || mc.level == null) return false
		val block = mc.level!!.getBlockState(pos).block
		if (block is ButtonBlock || block is LeverBlock || block is WallSignBlock) {
			currentSolution.removeIf { it.click == pos }
		} else if (block is ChestBlock) {
			reset()
		}
		return false
	}

	override fun render(mc: Minecraft, state: ModuleState, serverTick: Long, partialTick: Float) {
		if (!inBoulder || currentSolution.isEmpty()) return
		if (state.bool(PuzzleSolversModule.BOULDER_SHOW_ALL)) {
			for (move in currentSolution) renderMove(mc, move)
		} else {
			renderMove(mc, currentSolution.first())
		}
	}

	private fun renderMove(mc: Minecraft, move: BoulderMove) {
		val b = move.box
		PuzzleRender.box(
			AABB(b.x - 1.0, b.y - 1.0, b.z - 1.0, b.x + 2.0, b.y + 2.0, b.z + 2.0),
			BOX_COLOR,
			100,
			null,
		)
		PuzzleRender.block(mc, move.click, CLICK_COLOR, 100, "Click")
	}

	private fun solve(level: ClientLevel?) {
		currentSolution.clear()
		if (level == null) return
		val sy = 65
		val sb = StringBuilder(42)
		val mpos = BlockPos.MutableBlockPos()
		for (z in 0..5) {
			for (x in 0..6) {
				val w = DungeonRoomGeometry.realFromCenter(GridVec(-9 + x * 3, sy, -9 + z * 3), roomCenter, rotation)
				sb.append(if (level.getBlockState(mpos.set(w.x, w.y, w.z)).isAir) '0' else '1')
			}
		}
		val solutions = PuzzleData.boulderSolutions[sb.toString()] ?: return
		for (sol in solutions) {
			if (sol.size < 4) continue
			val bw = DungeonRoomGeometry.realFromCenter(GridVec(sol[0].toInt(), sy, sol[1].toInt()), roomCenter, rotation)
			val cw = DungeonRoomGeometry.realFromCenter(GridVec(sol[2].toInt(), sy, sol[3].toInt()), roomCenter, rotation)
			currentSolution.add(BoulderMove(BlockPos(bw.x, bw.y, bw.z), BlockPos(cw.x, cw.y, cw.z)))
		}
	}

	override fun reset() {
		inBoulder = false
		roomCenter = GridVec(0, 0, 0)
		rotation = 0
		currentSolution.clear()
	}
}

class CreeperBeamClientSolver : ClientPuzzleSolver {
	companion object {
		private val colorPool = intArrayOf(
			0xFF4B5C, 0x55E07A, 0x528CFF, 0xFFE45C,
			0x63DFFF, 0xFFA928, 0xFFFFFF, 0xFF5CD5,
		)
	}

	private data class BeamPair(val start: BlockPos, val end: BlockPos, val rgb: Int)

	private val currentSolve = mutableListOf<BeamPair>()
	private var inCreeper = false
	private var roomCenter = GridVec(0, 0, 0)
	private var rotation = 0

	override fun isEnabled(state: ModuleState): Boolean = state.bool(PuzzleSolversModule.CREEPER_BEAMS)

	override fun onRoomEnter(mc: Minecraft, room: ResolvedRoomFrame) {
		if (room.name != "Creeper Beams") return
		inCreeper = true
		rotation = 360 - room.rotation + 180
		roomCenter = GridVec(room.centerPos.x, 0, room.centerPos.z)
		solve(mc.level)
	}

	override fun render(mc: Minecraft, state: ModuleState, serverTick: Long, partialTick: Float) {
		val level = mc.level ?: return
		if (!inCreeper) return
		val lines = state.bool(PuzzleSolversModule.CREEPER_LINES)
		for (pair in currentSolve) {
			val startBlock = level.getBlockState(pair.start).block
			val endBlock = level.getBlockState(pair.end).block
			if (startBlock !== Blocks.SEA_LANTERN && endBlock !== Blocks.SEA_LANTERN) continue
			PuzzleRender.block(mc, pair.start, pair.rgb)
			PuzzleRender.block(mc, pair.end, pair.rgb)
			if (lines) PuzzleRender.line(Vec3.atCenterOf(pair.start), Vec3.atCenterOf(pair.end), pair.rgb)
		}
	}

	private fun solve(level: ClientLevel?) {
		currentSolve.clear()
		if (level == null) return
		var colorIdx = 0
		for (beam in PuzzleData.creeperBeamSolutions) {
			if (beam.size < 2 || beam[0].size < 3 || beam[1].size < 3) continue
			val sw = DungeonRoomGeometry.realFromCenter(GridVec(beam[0][0], beam[0][1], beam[0][2]), roomCenter, rotation)
			val ew = DungeonRoomGeometry.realFromCenter(GridVec(beam[1][0], beam[1][1], beam[1][2]), roomCenter, rotation)
			val sp = BlockPos(sw.x, sw.y, sw.z)
			val ep = BlockPos(ew.x, ew.y, ew.z)
			if (!isBeamBlock(level.getBlockState(sp).block) || !isBeamBlock(level.getBlockState(ep).block)) continue
			currentSolve.add(BeamPair(sp, ep, colorPool[colorIdx % colorPool.size]))
			colorIdx++
		}
	}

	private fun isBeamBlock(block: Block): Boolean = block === Blocks.PRISMARINE || block === Blocks.SEA_LANTERN

	override fun reset() {
		inCreeper = false
		currentSolve.clear()
		roomCenter = GridVec(0, 0, 0)
		rotation = 0
	}
}

class WaterBoardClientSolver : ClientPuzzleSolver {
	companion object {
		private const val CURRENT_CLICK_COLOR = 0x00FF00
		private const val NEXT_CLICK_COLOR = 0xFFFF00
	}

	private enum class Gate(val clayOffset: GridVec) {
		PURPLE(GridVec(15, 56, 19)),
		ORANGE(GridVec(15, 56, 18)),
		BLUE(GridVec(15, 56, 17)),
		GREEN(GridVec(15, 56, 16)),
		RED(GridVec(15, 56, 15));

		fun realPos(clay: GridVec, rotation: Int): BlockPos {
			val w = DungeonRoomGeometry.realFromClay(clayOffset, clay, rotation)
			return BlockPos(w.x, w.y, w.z)
		}
	}

	private enum class Lever(val clayOffset: GridVec) {
		COAL(GridVec(20, 61, 10)),
		GOLD(GridVec(20, 61, 15)),
		QUARTZ(GridVec(20, 61, 20)),
		DIAMOND(GridVec(10, 61, 20)),
		EMERALD(GridVec(10, 61, 15)),
		CLAY(GridVec(10, 61, 10)),
		WATER(GridVec(15, 60, 5));

		fun realPos(clay: GridVec, rotation: Int): BlockPos {
			val w = DungeonRoomGeometry.realFromClay(clayOffset, clay, rotation)
			return BlockPos(w.x, w.y, w.z)
		}

		companion object {
			fun fromKey(key: String): Lever? = when (key) {
				"diamond_block" -> DIAMOND
				"emerald_block" -> EMERALD
				"hardened_clay" -> CLAY
				"quartz_block" -> QUARTZ
				"gold_block" -> GOLD
				"coal_block" -> COAL
				"water" -> WATER
				else -> null
			}
		}
	}

	private data class LeverClick(val lever: Lever, val time: Double)

	private val solution = EnumMap<Lever, List<Double>>(Lever::class.java)
	private val clickCounts = EnumMap<Lever, Int>(Lever::class.java)
	private var patternId = -1
	private var solvedOptimised: Boolean? = null
	private var waterLeverTick = -1L
	private var clayPos: GridVec? = null
	private var rotation: Int? = null
	private var scanCooldown = 0

	override fun isEnabled(state: ModuleState): Boolean = state.bool(PuzzleSolversModule.WATER_BOARD)

	override fun onRoomEnter(mc: Minecraft, room: ResolvedRoomFrame) {
		if (room.name != "Water Board") return
		reset()
		clayPos = GridVec(room.clayPos.x, 0, room.clayPos.z)
		rotation = room.rotation
		scanCooldown = 0
	}

	override fun onClientTick(mc: Minecraft, state: ModuleState) {
		val level = mc.level ?: return
		if (clayPos == null || rotation == null) return
		val optimised = state.bool(PuzzleSolversModule.WATER_BOARD_FAST)
		if (patternId == -1 || (waterLeverTick < 0L && solvedOptimised != optimised)) {
			if (patternId == -1 && scanCooldown > 0) {
				scanCooldown--
				return
			}
			scanCooldown = 10
			solve(level, optimised)
		}
	}

	override fun onRightClickBlock(mc: Minecraft, state: ModuleState, pos: BlockPos, inBoss: Boolean, serverTick: Long): Boolean {
		val level = mc.level ?: return false
		val clay = clayPos ?: return false
		val rot = rotation ?: return false
		if (patternId == -1 || solution.isEmpty()) return false
		if (level.getBlockState(pos).block is ChestBlock && allOpen(level, clay, rot)) {
			reset()
			return false
		}
		for (lever in Lever.entries) {
			if (lever.realPos(clay, rot) == pos) {
				if (lever == Lever.WATER && waterLeverTick < 0L) waterLeverTick = serverTick
				clickCounts.merge(lever, 1, Int::plus)
				break
			}
		}
		return false
	}

	override fun render(mc: Minecraft, state: ModuleState, serverTick: Long, partialTick: Float) {
		val clay = clayPos ?: return
		val rot = rotation ?: return
		if (patternId == -1 || solution.isEmpty()) return
		val clicks = pendingClicks()
		if (clicks.isEmpty()) return
		val first = clicks.first().lever
		val second = if (clicks.size > 1) clicks[1].lever else null
		val firstPos = first.realPos(clay, rot)
		PuzzleRender.block(mc, firstPos, CURRENT_CLICK_COLOR)
		PuzzleRender.tracer(mc, Vec3.atCenterOf(firstPos), CURRENT_CLICK_COLOR)
		if (second != null && second != first) {
			PuzzleRender.line(Vec3.atCenterOf(firstPos), Vec3.atCenterOf(second.realPos(clay, rot)), NEXT_CLICK_COLOR)
		}
		for ((lever, times) in solution) {
			val clicked = clickCounts.getOrDefault(lever, 0)
			val leverPos = lever.realPos(clay, rot)
			var stackIndex = 0
			for (i in clicked until times.size) {
				val timer = WaterBoardTimerLabel.next(times, i, waterLeverTick, serverTick) ?: continue
				PuzzleRender.label(Vec3.atCenterOf(leverPos).add(0.0, 1.0 + stackIndex * 0.45, 0.0), timer.text, timer.rgb, 0.42f)
				stackIndex++
			}
		}
	}

	private fun pendingClicks(): List<LeverClick> {
		val clicks = mutableListOf<LeverClick>()
		for ((lever, times) in solution) {
			val clicked = clickCounts.getOrDefault(lever, 0)
			for (i in clicked until times.size) clicks.add(LeverClick(lever, times[i]))
		}
		clicks.sortWith(
			compareBy(
				{ it.time != 0.0 },
				{ if (it.time == 0.0) it.lever.ordinal else Int.MAX_VALUE },
				{ if (it.time != 0.0) it.time else 0.0 },
			)
		)
		return clicks
	}

	private fun gateKey(level: ClientLevel, clay: GridVec, rot: Int): String {
		val sb = StringBuilder(3)
		for (gate in Gate.entries) {
			val pos = gate.realPos(clay, rot)
			if (!level.isLoaded(pos)) return ""
			if (!level.getBlockState(pos).isAir) sb.append(gate.ordinal)
		}
		return sb.toString()
	}

	private fun allOpen(level: ClientLevel, clay: GridVec, rot: Int): Boolean {
		for (gate in Gate.entries) {
			val pos = gate.realPos(clay, rot)
			if (!level.isLoaded(pos) || level.getBlockState(pos).`is`(BlockTags.WOOL)) return false
		}
		return true
	}

	private fun solve(level: ClientLevel, optimised: Boolean) {
		val clay = clayPos ?: return
		val rot = rotation ?: return
		val gates = gateKey(level, clay, rot)
		if (gates.length != 3) return
		val detected = variant(level, clay, rot)
		if (detected < 0) return

		patternId = detected
		solvedOptimised = optimised
		solution.clear()
		clickCounts.clear()

		val patternMap = PuzzleData.waterSolutions(optimised)[patternId.toString()] ?: return
		val gateMap = patternMap[gates] ?: return
		for ((key, times) in gateMap) {
			val lever = Lever.fromKey(key) ?: continue
			solution[lever] = times.toList()
		}
	}

	private fun variant(level: ClientLevel, clay: GridVec, rot: Int): Int = when {
		checkClayBlock(level, clay, rot, GridVec(14, 77, 27), Blocks.TERRACOTTA) -> 0
		checkClayBlock(level, clay, rot, GridVec(16, 78, 27), Blocks.EMERALD_BLOCK) -> 1
		checkClayBlock(level, clay, rot, GridVec(14, 78, 27), Blocks.DIAMOND_BLOCK) -> 2
		checkClayBlock(level, clay, rot, GridVec(14, 78, 27), Blocks.QUARTZ_BLOCK) -> 3
		else -> -1
	}

	private fun checkClayBlock(level: ClientLevel, clay: GridVec, rot: Int, rel: GridVec, expected: Block): Boolean {
		val w = DungeonRoomGeometry.realFromClay(rel, clay, rot)
		val pos = BlockPos(w.x, w.y, w.z)
		return level.isLoaded(pos) && level.getBlockState(pos).`is`(expected)
	}

	override fun reset() {
		patternId = -1
		solvedOptimised = null
		solution.clear()
		clickCounts.clear()
		waterLeverTick = -1L
		clayPos = null
		rotation = null
		scanCooldown = 0
	}
}
