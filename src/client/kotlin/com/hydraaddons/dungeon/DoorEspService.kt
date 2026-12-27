package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.slayer.general.toGizmoStyle
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.StainedGlassBlock
import net.minecraft.world.level.block.StainedGlassPaneBlock
import net.minecraft.world.phys.AABB
import kotlin.math.abs

object DoorEspService {
	private data class NormalExit(val wx: Int, val wz: Int, val destination: Int, val isFairy: Boolean)

	private val state = requireNotNull(ModuleRegistry.state(DoorEspModule.ID))
	private val tracker = DoorEspState()
	private val neighbours = arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		tracker.reset()
	}

	fun tick(mc: Minecraft) {
		if (!DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		val player = mc.player ?: return
		val cell = DoorEspState.playerCell(player.x, player.z)
		if (cell < 0) return
		val cx = DoorEspState.START_X + (cell % 6) * 32.0
		val cz = DoorEspState.START_Z + (cell / 6) * 32.0
		if (abs(player.x - cx) <= 14.5 && abs(player.z - cz) <= 14.5) {
			tracker.visit(cell)
		}
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		val bloodRush = state.bool(DoorEspModule.BLOOD_RUSH)
		val normalDoors = state.bool(DoorEspModule.NORMAL_DOORS)
		if (!bloodRush && !normalDoors) return
		val level = mc.level ?: return
		val player = mc.player ?: return

		val px = player.x
		val pz = player.z
		val hasWitherKey = DungeonMapService.witherKeys > 0
		val hasBloodKey = DungeonMapService.hasBloodKey
		val lockedWitherColor = state.int(DoorEspModule.LOCKED_COLOR)
		val lockedBloodColor = state.int(DoorEspModule.BLOOD_COLOR)
		val readyColor = state.int(DoorEspModule.READY_COLOR)
		val normalColor = state.int(DoorEspModule.NORMAL_COLOR)

		val currentRoomCells = resolveCurrentRoomCells(level, px, pz)
		val lockedDoors = mutableListOf<DoorEspState.Candidate>()
		val normalExits = mutableListOf<NormalExit>()
		val openPassages = BooleanArray(DoorEspState.EDGE_COUNT)
		val pos = BlockPos.MutableBlockPos()

		for (row in 0 until DoorEspState.GRID_SIDE) {
			var col = 1 - (row and 1)
			while (col < DoorEspState.GRID_SIDE) {
				val index = row * DoorEspState.GRID_SIDE + col
				val wx = DoorEspState.START_X + col * DoorEspState.STEP
				val wz = DoorEspState.START_Z + row * DoorEspState.STEP
				if (level.hasChunk(wx shr 4, wz shr 4)) {
					val blockState = level.getBlockState(pos.set(wx, 69, wz))
					val doorBlock = blockState.block
					val firstRoom = DungeonMapService.scannedRoom(DoorEspState.firstCell(index))
					val secondRoom = DungeonMapService.scannedRoom(DoorEspState.secondCell(index))
					val roof = highestSolidY(level, pos, wx, wz)
					val doorway = DoorEspState.isDoorRoof(roof)
					val roomJoin = roof > 0 && !doorway && firstRoom != null && secondRoom != null &&
						firstRoom.name.isNotEmpty() && firstRoom.name == secondRoom.name
					if (roomJoin) openPassages[index] = true
					if (blockState.isAir || doorBlock === Blocks.BARRIER) {
						val isOpenAir = (doorway || roomJoin) && blockState.isAir && level.getBlockState(pos.set(wx, 70, wz)).isAir
						if (isOpenAir) {
							openPassages[index] = true
							tracker.recordOpenPassage(index)
						}
						if (normalDoors && doorway) {
							val destination = DoorEspState.destination(index, currentRoomCells)
							if (destination >= 0) {
								val other = DungeonMapService.scannedRoom(destination)
								if (other?.type != RoomType.ENTRANCE) {
									normalExits.add(NormalExit(wx, wz, destination, other?.type == RoomType.FAIRY))
								}
							}
						}
					} else {
						val kind = when {
							doorBlock === Blocks.COAL_BLOCK -> {
								tracker.recordLockedWitherDoor(index)
								DoorEspState.DOOR_WITHER
							}
							doorBlock === Blocks.DYED_TERRACOTTA.red() -> {
								tracker.recordLockedBloodDoor(index)
								DoorEspState.DOOR_BLOOD
							}
							doorBlock === Blocks.INFESTED_CHISELED_STONE_BRICKS -> {
								tracker.recordLockedEntranceDoor(index)
								DoorEspState.DOOR_ENTRANCE
							}
							doorway -> {
								val isGlass = doorBlock === Blocks.GLASS || doorBlock === Blocks.GLASS_PANE ||
									doorBlock is StainedGlassBlock || doorBlock is StainedGlassPaneBlock
								val touchesBlood = firstRoom?.type == RoomType.BLOOD || secondRoom?.type == RoomType.BLOOD
								val touchesEntrance = firstRoom?.type == RoomType.ENTRANCE || secondRoom?.type == RoomType.ENTRANCE
								tracker.classifyReplacedLockedDoor(
									edgeIndex = index,
									isGlass = isGlass,
									mapDoorType = DungeonMapService.doorTypeAt(index),
									touchesBlood = touchesBlood,
									touchesEntrance = touchesEntrance,
								)
							}
							else -> DoorEspState.DOOR_NONE
						}
						val isWither = kind == DoorEspState.DOOR_WITHER
						val isBlood = kind == DoorEspState.DOOR_BLOOD
						if (isWither || isBlood) {
							val dx = wx + 0.5 - px
							val dz = wz + 0.5 - pz
							lockedDoors.add(DoorEspState.Candidate(index, isBlood, dx * dx + dz * dz))
						}
					}
				}
				col += 2
			}
		}

		if (normalDoors) {
			for (exit in normalExits) {
				val outgoing = if (exit.isFairy) DoorEspState.outgoingLockedDoor(exit.destination, lockedDoors) else null
				val rgb = DoorEspState.exitColor(
					isFairyDestination = exit.isFairy,
					outgoingLocked = outgoing,
					hasWitherKey = hasWitherKey,
					hasBloodKey = hasBloodKey,
					lockedWitherColor = lockedWitherColor,
					lockedBloodColor = lockedBloodColor,
					keyReadyColor = readyColor,
					normalColor = normalColor,
				)
				drawBox(exit.wx, exit.wz, rgb, normalDoor = outgoing == null)
			}
		}

		if (bloodRush) {
			if (state.bool(DoorEspModule.NEXT_ONLY)) {
				DoorEspState.next(lockedDoors, currentRoomCells, openPassages)?.let { door ->
					drawLockedDoor(door, hasWitherKey, hasBloodKey, lockedWitherColor, lockedBloodColor, readyColor)
				}
			} else {
				for (door in lockedDoors) {
					drawLockedDoor(door, hasWitherKey, hasBloodKey, lockedWitherColor, lockedBloodColor, readyColor)
				}
			}
		}
	}

	private fun drawLockedDoor(
		door: DoorEspState.Candidate,
		hasWitherKey: Boolean,
		hasBloodKey: Boolean,
		lockedWitherColor: Int,
		lockedBloodColor: Int,
		readyColor: Int,
	) {
		val rgb = DoorEspState.doorColor(
			blood = door.blood,
			hasWitherKey = hasWitherKey,
			hasBloodKey = hasBloodKey,
			lockedWitherColor = lockedWitherColor,
			lockedBloodColor = lockedBloodColor,
			keyReadyColor = readyColor,
		)
		val wx = DoorEspState.START_X + (door.index % DoorEspState.GRID_SIDE) * DoorEspState.STEP
		val wz = DoorEspState.START_Z + (door.index / DoorEspState.GRID_SIDE) * DoorEspState.STEP
		drawBox(wx, wz, rgb, normalDoor = false)
	}

	private fun drawBox(wx: Int, wz: Int, rgb: Int, normalDoor: Boolean) {
		val style = DoorEspModule.appearance(state, rgb, normalDoor)?.toGizmoStyle() ?: return
		val box = AABB(wx - 1.0, 69.0, wz - 1.0, wx + 2.0, 73.0, wz + 2.0)
		Gizmos.cuboid(box, style).setAlwaysOnTop()
	}

	private fun highestSolidY(level: ClientLevel, pos: BlockPos.MutableBlockPos, x: Int, z: Int): Int {
		for (y in 140 downTo 66) {
			val blockState = level.getBlockState(pos.set(x, y, z))
			if (!blockState.isAir && blockState.block !== Blocks.GOLD_BLOCK) return y
		}
		return 0
	}

	private fun resolveCurrentRoomCells(level: ClientLevel, px: Double, pz: Double): Set<Int> {
		val currentCell = DoorEspState.playerCell(px, pz)
		if (currentCell < 0) return emptySet()
		val cells = mutableSetOf(currentCell)
		val current = DungeonMapService.scannedRoom(currentCell) ?: return cells
		if (current.name.isEmpty()) return cells
		val pos = BlockPos.MutableBlockPos()
		val queue = IntArray(DoorEspState.ROOM_COUNT)
		var head = 0
		var tail = 1
		queue[0] = currentCell
		while (head < tail) {
			val cell = queue[head++]
			val x = cell % DoorEspState.ROOM_SIDE
			val z = cell / DoorEspState.ROOM_SIDE
			for ((dx, dz) in neighbours) {
				val nx = x + dx
				val nz = z + dz
				if (nx !in 0 until DoorEspState.ROOM_SIDE || nz !in 0 until DoorEspState.ROOM_SIDE) continue
				val next = nz * DoorEspState.ROOM_SIDE + nx
				if (next in cells) continue
				val info = DungeonMapService.scannedRoom(next) ?: continue
				if (info.name != current.name) continue
				val seamX = DoorEspState.START_X + (x + nx) * DoorEspState.STEP
				val seamZ = DoorEspState.START_Z + (z + nz) * DoorEspState.STEP
				val roof = highestSolidY(level, pos, seamX, seamZ)
				if (roof <= 0 || DoorEspState.isDoorRoof(roof)) continue
				cells.add(next)
				queue[tail++] = next
			}
		}
		return cells
	}
}
