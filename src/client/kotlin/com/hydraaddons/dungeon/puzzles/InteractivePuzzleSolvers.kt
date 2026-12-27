package com.hydraaddons.dungeon.puzzles

import com.hydraaddons.dungeon.DungeonRoomGeometry
import com.hydraaddons.dungeon.DungeonRunState
import com.hydraaddons.dungeon.GridVec
import com.hydraaddons.dungeon.ResolvedRoomFrame
import com.hydraaddons.module.ModuleState
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.decoration.ItemFrame
import net.minecraft.world.entity.monster.Blaze
import net.minecraft.world.item.MapItem
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.ButtonBlock
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.abs
import kotlin.math.floor

class BlazeClientSolver : ClientPuzzleSolver {
	companion object {
		private const val FIRST_COLOR = 0x00FF00
		private const val SECOND_COLOR = 0xFFFF00
		private const val OTHER_COLOR = 0xFF0000
		private const val LINE_COLOR = 0xFFFFFF
	}

	private val blazes = mutableListOf<Blaze>()
	private var center: GridVec? = null
	private var reversed = false

	override fun isEnabled(state: ModuleState): Boolean = state.bool(PuzzleSolversModule.BLAZE)

	override fun onRoomEnter(mc: Minecraft, room: ResolvedRoomFrame) {
		reset()
		if (room.name != "Higher Blaze" && room.name != "Lower Blaze") return
		center = GridVec(room.centerPos.x, 0, room.centerPos.z)
		reversed = room.name.equals("Lower Blaze", ignoreCase = true)
	}

	override fun onClientTick(mc: Minecraft, state: ModuleState) {
		val c = center ?: return
		val level = mc.level ?: return
		blazes.clear()
		for (dx in intArrayOf(-15, 15)) {
			for (dz in intArrayOf(-15, 15)) {
				if (!level.isLoaded(BlockPos(c.x + dx, 70, c.z + dz))) return
			}
		}
		val bodies = mutableListOf<Blaze>()
		val labels = mutableListOf<ArmorStand>()
		val hp = HashMap<Int, Int>()
		for (entity in level.entitiesForRendering()) {
			if (!entity.isAlive) continue
			val bp = entity.blockPosition()
			if (!BlazeLogic.inside(c, GridVec(bp.x, bp.y, bp.z))) continue
			when (entity) {
				is Blaze -> bodies.add(entity)
				is ArmorStand -> if (entity.customName != null) labels.add(entity)
			}
		}
		for (stand in labels) {
			val value = BlazeLogic.parseBlazeMaxHp(DungeonRunState.stripFormatting(stand.customName!!.string))
			if (value < 0) continue
			val below = stand.boundingBox.expandTowards(0.0, -2.0, 0.0)
			var closest: Blaze? = null
			var dist = Double.POSITIVE_INFINITY
			for (blaze in bodies) {
				val box = blaze.boundingBox
				if (!box.intersects(below)) continue
				val d = stand.distanceToSqr(blaze.x, box.maxY, blaze.z)
				if (d < dist) {
					closest = blaze
					dist = d
				}
			}
			if (closest != null && hp.putIfAbsent(closest.id, value) == null) blazes.add(closest)
		}
		val order = compareBy<Blaze> { hp[it.id] ?: Int.MAX_VALUE }
		blazes.sortWith(if (reversed) order.reversed() else order)
	}

	override fun render(mc: Minecraft, state: ModuleState, serverTick: Long, partialTick: Float) {
		if (center == null || blazes.isEmpty()) return
		val limit = state.int(PuzzleSolversModule.BLAZE_COUNT).coerceIn(1, 10)
		var rank = 0
		var prevCenter: Vec3? = null
		for (entity in blazes) {
			if (rank == limit) break
			if (!entity.isAlive || entity.isRemoved) continue
			rank++
			val interp = entity.getPosition(partialTick).subtract(entity.position())
			val box = entity.boundingBox.move(interp)
			val rgb = when (rank) {
				1 -> FIRST_COLOR
				2 -> SECOND_COLOR
				else -> OTHER_COLOR
			}
			val label = when (rank) {
				1 -> "#1"
				2 -> "#2"
				else -> null
			}
			PuzzleRender.box(box, rgb, 100, label)
			val entityCenter = entity.getPosition(partialTick).add(0.0, entity.bbHeight * 0.5, 0.0)
			if (prevCenter != null) PuzzleRender.line(prevCenter, entityCenter, LINE_COLOR)
			prevCenter = entityCenter
		}
	}

	override fun reset() {
		center = null
		reversed = false
		blazes.clear()
	}
}

class QuizClientSolver : ClientPuzzleSolver {
	companion object {
		private val relativeButtons = arrayOf(
			GridVec(5, 70, -9),
			GridVec(0, 70, -6),
			GridVec(-5, 70, -9),
		)
	}

	private val session = QuizSession()
	private val timerClock = QuizTimerClock()
	private var buttons: Array<BlockPos>? = null

	val hasSession: Boolean get() = session.inProgress

	override fun isEnabled(state: ModuleState): Boolean = state.bool(PuzzleSolversModule.QUIZ)

	override fun onRoomEnter(mc: Minecraft, room: ResolvedRoomFrame) {
		if (room.name != "Quiz") return
		val c = GridVec(room.centerPos.x, 0, room.centerPos.z)
		buttons = Array(relativeButtons.size) { i ->
			val w = DungeonRoomGeometry.realFromCenter(relativeButtons[i], c, -room.rotation)
			BlockPos(w.x, w.y, w.z)
		}
	}

	override fun onRoomExit(mc: Minecraft) {
	}

	override fun onServerTick(mc: Minecraft, state: ModuleState, serverTick: Long) {
		timerClock.observePing()
	}

	override fun onChat(mc: Minecraft, state: ModuleState, unformatted: String, currentRoom: ResolvedRoomFrame?, serverTick: Long) {
		val ans = session.observe(unformatted, currentRoom?.name == "Quiz", timerClock.tick(), System.currentTimeMillis())
		if (ans != null) {
			mc.gui.hud.chat.addClientSystemMessage(
				Component.literal("Quiz Solver: ").withStyle(ChatFormatting.LIGHT_PURPLE)
					.append(Component.literal(ans.displayText()).withStyle(ChatFormatting.AQUA))
			)
		}
	}

	override fun onRightClickBlock(mc: Minecraft, state: ModuleState, pos: BlockPos, inBoss: Boolean, serverTick: Long): Boolean {
		if (inBoss || !state.bool(PuzzleSolversModule.QUIZ_BLOCK_WRONG)) return false
		val player = mc.player ?: return false
		val level = mc.level ?: return false
		if (player.isCrouching) return false
		val btns = buttons ?: return false
		val ans = session.answer ?: return false
		var group = -1
		for (i in btns.indices) {
			val center = btns[i]
			if (center.y != pos.y || center.distManhattan(pos) > 1) continue
			if (group >= 0) return false
			group = i
		}
		return group >= 0 && group != ans.index && level.getBlockState(pos).block is ButtonBlock
	}

	override fun render(mc: Minecraft, state: ModuleState, serverTick: Long, partialTick: Float) {
		val btns = buttons ?: return
		val ans = session.answer ?: return
		val rgb = state.int(PuzzleSolversModule.QUIZ_ANSWER_COLOR)
		PuzzleRender.box(AABB(btns[ans.index]), rgb, 128, null)
	}

	override fun reset() {
		buttons = null
		session.reset()
		timerClock.reset()
	}
}

class TeleportMazeClientSolver : ClientPuzzleSolver {
	companion object {
		private const val CORRECT_COLOR = 0x00FF00
		private const val WRONG_COLOR = 0xFF0000
	}

	private class Cell(val xIndex: Int, val zIndex: Int) {
		val pads = mutableSetOf<TpPad>()
	}

	private class TpPad(val pos: BlockPos) {
		var cellX = 0
		var cellZ = 0
		var totalAngle = 0.0
		var blacklisted = false
	}

	private var minX: Int? = null
	private var minZ: Int? = null
	private var cells: List<Cell>? = null
	private var orderedPads: List<TpPad>? = null
	private var inTpMaze = false

	override fun isEnabled(state: ModuleState): Boolean = state.bool(PuzzleSolversModule.TELEPORT_MAZE)

	override fun onRoomEnter(mc: Minecraft, room: ResolvedRoomFrame) {
		val level = mc.level ?: return
		if (room.name != "Teleport Maze") return
		val c = GridVec(room.centerPos.x, 0, room.centerPos.z)
		val checkW = DungeonRoomGeometry.realFromCenter(GridVec(0, 69, -3), c, 360 - room.rotation)
		if (!level.getBlockState(BlockPos(checkW.x, checkW.y, checkW.z)).`is`(Blocks.END_PORTAL_FRAME)) return
		inTpMaze = true
		scan(level, room.centerPos)
	}

	override fun onPlayerPositionPacket(mc: Minecraft, packet: ClientboundPlayerPositionPacket) {
		if (!inTpMaze) return
		val player = mc.player ?: return
		val pos = packet.change().position()
		if (pos.x % 0.5 != 0.0 || pos.y != 69.5 || pos.z % 0.5 != 0.0) return
		val oldPad = getPadNear(player.x, player.z) ?: return
		val newPad = getPadNear(pos.x, pos.z) ?: return
		if (isStartOrEnd(newPad)) return
		newPad.blacklisted = true
		oldPad.blacklisted = true
		calcPadAngles(pos.x, pos.z, packet.change().yRot())
	}

	override fun render(mc: Minecraft, state: ModuleState, serverTick: Long, partialTick: Float) {
		val cellList = cells ?: return
		if (!inTpMaze) return
		val ordered = orderedPads
		if (ordered != null && ordered.size >= 2 && ordered[0].totalAngle != ordered[1].totalAngle) {
			PuzzleRender.block(mc, ordered[0].pos, CORRECT_COLOR, 100, "Correct")
		}
		for (cell in cellList) {
			for (pad in cell.pads) {
				if (pad.blacklisted) PuzzleRender.block(mc, pad.pos, WRONG_COLOR)
			}
		}
		if (state.bool(PuzzleSolversModule.TP_MAZE_TRACER)) {
			val player = mc.player ?: return
			val next = getNextPad(player.x, player.z, player.position())
			if (next != null) PuzzleRender.tracer(mc, Vec3.atCenterOf(next.pos).add(0.0, 0.3125, 0.0), CORRECT_COLOR)
		}
	}

	private fun scan(level: ClientLevel, center: BlockPos) {
		val pads = mutableListOf<TpPad>()
		for (dx in 0..31) {
			for (dz in 0..31) {
				val p = BlockPos(center.x + dx - 16, 69, center.z + dz - 16)
				if (level.getBlockState(p).`is`(Blocks.END_PORTAL_FRAME)) pads.add(TpPad(p))
			}
		}
		if (pads.isEmpty()) return
		val mx = pads.minOf { it.pos.x }
		val mz = pads.minOf { it.pos.z }
		minX = mx
		minZ = mz
		val created = List(9) { Cell(it / 3, it % 3) }
		for (pad in pads) {
			pad.cellX = (pad.pos.x - mx) / 8
			pad.cellZ = (pad.pos.z - mz) / 8
			created[(pad.cellX * 3 + pad.cellZ).coerceIn(0, 8)].pads.add(pad)
		}
		cells = created
	}

	private fun calcPadAngles(px: Double, pz: Double, yaw: Float) {
		val cellList = cells ?: return
		val current = mutableListOf<TpPad>()
		for (cell in cellList) {
			for (pad in cell.pads) {
				if (isStartOrEnd(pad) || pad.blacklisted) continue
				pad.totalAngle += TeleportMazeLogic.angleDiffDegrees(pad.pos.x + 0.5 - px, pad.pos.z + 0.5 - pz, yaw)
				current.add(pad)
			}
		}
		current.sortBy { it.totalAngle }
		orderedPads = current
	}

	private fun getCellAt(x: Double, z: Double): Cell? {
		val mx = minX ?: return null
		val mz = minZ ?: return null
		val cellList = cells ?: return null
		val xi = floor(x).toInt()
		val zi = floor(z).toInt()
		if (xi !in mx..(mx + 23) || zi !in mz..(mz + 23)) return null
		val cx = (xi - mx) / 8
		val cz = (zi - mz) / 8
		return cellList.firstOrNull { it.xIndex == cx && it.zIndex == cz }
	}

	private fun getPadNear(x: Double, z: Double): TpPad? {
		val cell = getCellAt(x, z) ?: return null
		return cell.pads.firstOrNull { abs(x - (it.pos.x + 0.5)) + abs(z - (it.pos.z + 0.5)) <= 3.0 }
	}

	private fun getNextPad(px: Double, pz: Double, playerPos: Vec3): TpPad? {
		val cell = getCellAt(px, pz) ?: return null
		if (cell.xIndex == 1 && cell.zIndex == 1) return null
		return cell.pads.filter { !it.blacklisted }
			.minWithOrNull(compareBy<TpPad> { it.totalAngle }.thenBy { playerPos.distanceToSqr(Vec3.atCenterOf(it.pos)) })
	}

	private fun isStartOrEnd(pad: TpPad): Boolean {
		val cellList = cells ?: return false
		if (cellList.size > 4 && pad in cellList[4].pads) return true
		for (i in cellList.indices) {
			if (i != 4 && cellList[i].pads.size == 1 && pad in cellList[i].pads) return true
		}
		return false
	}

	override fun reset() {
		inTpMaze = false
		minX = null
		minZ = null
		cells = null
		orderedPads = null
	}
}

class ThreeWeirdosClientSolver : ClientPuzzleSolver {
	companion object {
		private const val CORRECT_COLOR = 0x00FF00
		private const val WRONG_COLOR = 0xFF0000
	}

	private val wrongPositions = CopyOnWriteArraySet<BlockPos>()
	private val hiddenPositions = CopyOnWriteArraySet<BlockPos>()
	private var correctPos: BlockPos? = null
	private var activeLevel: ClientLevel? = null

	override fun isEnabled(state: ModuleState): Boolean = state.bool(PuzzleSolversModule.THREE_WEIRDOS)

	override fun onChat(mc: Minecraft, state: ModuleState, unformatted: String, currentRoom: ResolvedRoomFrame?, serverTick: Long) {
		val level = mc.level ?: return
		if (currentRoom == null || currentRoom.name != "Three Weirdos") return
		val match = ThreeWeirdosLogic.npcPattern.find(unformatted) ?: return
		val npcName = match.groupValues[1]
		val text = match.groupValues[2]
		val isSol = ThreeWeirdosLogic.isSolutionText(text)
		val isWrong = ThreeWeirdosLogic.isWrongText(text)
		if (!isSol && !isWrong) return

		val npc = level.entitiesForRendering()
			.filterIsInstance<ArmorStand>()
			.firstOrNull { DungeonRunState.stripFormatting(it.name.string).contains(npcName) }
			?: return

		val npcBlock = BlockPos(floor(npc.x).toInt(), 69, floor(npc.z).toInt())
		val offset = DungeonRoomGeometry.rotate(GridVec(1, 0, 0), 360 - currentRoom.rotation)
		val chestPos = npcBlock.offset(offset.x, offset.y, offset.z)
		activeLevel = level

		if (isSol) {
			mc.player?.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 2f, 1f)
			correctPos = chestPos
		} else {
			if (state.bool(PuzzleSolversModule.WEIRDOS_HIDE_WRONG)) {
				level.setBlock(chestPos, Blocks.AIR.defaultBlockState(), 3)
				hiddenPositions.add(chestPos)
			}
			wrongPositions.add(chestPos)
		}
	}

	override fun onRightClickBlock(mc: Minecraft, state: ModuleState, pos: BlockPos, inBoss: Boolean, serverTick: Long): Boolean {
		if (!inBoss && pos == correctPos) reset()
		return false
	}

	override fun render(mc: Minecraft, state: ModuleState, serverTick: Long, partialTick: Float) {
		if (correctPos == null && wrongPositions.isEmpty()) return
		correctPos?.let { PuzzleRender.block(mc, it, CORRECT_COLOR, 100, "Correct") }
		if (!state.bool(PuzzleSolversModule.WEIRDOS_HIDE_WRONG)) {
			for (pos in wrongPositions) PuzzleRender.block(mc, pos, WRONG_COLOR)
		}
	}

	override fun reset() {
		val level = activeLevel
		if (level != null && hiddenPositions.isNotEmpty()) {
			for (pos in hiddenPositions) {
				if (level.isLoaded(pos)) level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 3)
			}
		}
		hiddenPositions.clear()
		wrongPositions.clear()
		correctPos = null
		activeLevel = null
	}
}

class TicTacToeClientSolver : ClientPuzzleSolver {
	companion object {
		private const val BEST_COLOR = 0x00FF00
		private const val BAD_COLOR = 0xFF0000
		private const val PREDICTION_COLOR = 0xFFC800
	}

	private var inTtt = false
	private var roomCenter: BlockPos? = null
	private var rotation: Int? = null
	private var pendingSolveTicks = -1
	private val bestMoves = mutableListOf<BlockPos>()
	private val badMoves = mutableListOf<BlockPos>()
	private val prefireMoves = mutableListOf<BlockPos>()

	override fun isEnabled(state: ModuleState): Boolean = state.bool(PuzzleSolversModule.TIC_TAC_TOE)

	override fun onRoomEnter(mc: Minecraft, room: ResolvedRoomFrame) {
		if (room.name != "Tic Tac Toe") return
		inTtt = true
		roomCenter = room.centerPos
		rotation = room.rotation
		pendingSolveTicks = 3
	}

	override fun onAddEntity(mc: Minecraft, packet: ClientboundAddEntityPacket) {
		if (inTtt && packet.type == EntityTypes.ITEM_FRAME) pendingSolveTicks = 3
	}

	override fun onClientTick(mc: Minecraft, state: ModuleState) {
		if (!inTtt || mc.level == null) return
		if (pendingSolveTicks > 0) {
			pendingSolveTicks--
			return
		}
		if (pendingSolveTicks == 0) {
			pendingSolveTicks = -1
			solve(mc, state)
		}
	}

	override fun onRightClickBlock(mc: Minecraft, state: ModuleState, pos: BlockPos, inBoss: Boolean, serverTick: Long): Boolean {
		val level = mc.level ?: return false
		if (!inTtt || !state.bool(PuzzleSolversModule.TTT_PREVENT_MISSCLICK) || inBoss) return false
		if (!level.getBlockState(pos).`is`(Blocks.STONE_BUTTON)) return false
		return bestMoves.isNotEmpty() && pos !in bestMoves
	}

	override fun render(mc: Minecraft, state: ModuleState, serverTick: Long, partialTick: Float) {
		val level = mc.level ?: return
		if (!inTtt || rotation == null) return
		val boxes = LinkedHashMap<Long, Pair<BlockPos, Int>>()
		for (pos in bestMoves) boxes[pos.asLong()] = pos to BEST_COLOR
		if (state.bool(PuzzleSolversModule.TTT_PREDICTION)) {
			for (pos in badMoves) boxes[pos.asLong()] = pos to BAD_COLOR
			for (pos in prefireMoves) boxes[pos.asLong()] = pos to PREDICTION_COLOR
		}
		for ((pos, rgb) in boxes.values) {
			if (level.getBlockState(pos).`is`(Blocks.STONE_BUTTON)) PuzzleRender.block(mc, pos, rgb)
		}
	}

	private fun solve(mc: Minecraft, state: ModuleState) {
		val center = roomCenter ?: return
		val level = mc.level ?: return
		val area = AABB(
			center.x - 9.0, 65.0, center.z - 9.0,
			center.x + 9.0, 73.0, center.z + 9.0,
		)
		val frames = level.getEntitiesOfClass(ItemFrame::class.java, area) { frame ->
			frame.item.item is MapItem && frame.item.has(DataComponents.MAP_ID)
		}
		if (frames.size == 8) {
			reset()
			return
		}
		if (frames.size % 2 == 0) return

		val board = CharArray(9) { TicTacToeMinimax.UNPLAYED }
		var leftmostRow: BlockPos? = null
		var facing = 'X'
		var sign = 1

		for (frame in frames) {
			val mapId = frame.item.get(DataComponents.MAP_ID) ?: continue
			val mapData = MapItem.getSavedData(mapId, level) ?: return
			if (mapData.colors.size <= 8256) return
			val dir = frame.direction
			sign = if (dir == Direction.SOUTH || dir == Direction.WEST) -1 else 1
			val framePos = frame.blockPosition()
			var row = 0
			for (i in 2 downTo 0) {
				val realI = i * sign
				val checkPos = if (frame.x % 0.5 == 0.0) {
					framePos.offset(realI, 0, 0)
				} else {
					facing = 'Z'
					framePos.offset(0, 0, realI)
				}
				val block = level.getBlockState(checkPos).block
				if (block === Blocks.STONE_BUTTON || block === Blocks.AIR) {
					leftmostRow = checkPos
					row = i
					break
				}
			}
			val column = 72 - frame.y.toInt()
			if (column !in 0..2) continue
			val byteColor = mapData.colors[8256].toInt() and 0xFF
			val index = column * 3 + row
			when (byteColor) {
				114 -> board[index] = 'X'
				33 -> board[index] = 'O'
			}
		}

		var balance = 0
		var played = 0
		for (cell in board) {
			if (cell == 'X') { balance++; played++ }
			if (cell == 'O') { balance--; played++ }
		}
		val origin = leftmostRow ?: return
		if (balance != 1 || played != frames.size || TicTacToeMinimax.isWon(board)) return

		bestMoves.clear()
		badMoves.clear()
		prefireMoves.clear()

		val playerBest = TicTacToeMinimax.findBestMoves(board, 'O', 'X')
		for (idx in playerBest) bestMoves.add(indexToPos(idx, origin, facing, sign))

		if (state.bool(PuzzleSolversModule.TTT_PREDICTION) && playerBest.isNotEmpty()) {
			val sim = board.copyOf()
			sim[playerBest.first()] = 'O'
			for (aiIdx in TicTacToeMinimax.findBestMoves(sim, 'X', 'O')) {
				badMoves.add(indexToPos(aiIdx, origin, facing, sign))
				val pre = sim.copyOf()
				pre[aiIdx] = 'X'
				if (!TicTacToeMinimax.isWon(pre)) {
					for (preIdx in TicTacToeMinimax.findBestMoves(pre, 'O', 'X')) {
						val p = indexToPos(preIdx, origin, facing, sign)
						if (p !in prefireMoves) prefireMoves.add(p)
					}
				}
			}
		}
		if (prefireMoves.size == 7) prefireMoves.clear()
	}

	private fun indexToPos(index: Int, leftmostRow: BlockPos, facing: Char, sign: Int): BlockPos {
		val row = index % 3
		val col = index / 3
		val drawX = if (facing == 'X') leftmostRow.x - sign * row else leftmostRow.x
		val drawY = 72 - col
		val drawZ = if (facing == 'Z') leftmostRow.z - sign * row else leftmostRow.z
		return BlockPos(drawX, drawY, drawZ)
	}

	override fun reset() {
		inTtt = false
		roomCenter = null
		rotation = null
		pendingSolveTicks = -1
		bestMoves.clear()
		badMoves.clear()
		prefireMoves.clear()
	}
}
