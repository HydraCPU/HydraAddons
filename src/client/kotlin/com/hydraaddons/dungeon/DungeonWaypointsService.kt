package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.slayer.general.toGizmoStyle
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.Gizmos
import net.minecraft.gizmos.TextGizmo
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.EnumMap
import kotlin.math.roundToInt

object DungeonWaypointsService {
	private data class CachedRoom(
		val frame: ResolvedRoomFrame,
		val secrets: Map<SecretKind, List<GridVec>>,
	)

	private val state = requireNotNull(ModuleRegistry.state(DungeonWaypointsModule.ID))
	private val tracker = DungeonWaypointsState()
	private val cacheByTile = arrayOfNulls<CachedRoom>(36)
	private var currentRoom: CachedRoom? = null
	private var lastLevel: ClientLevel? = null

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		cacheByTile.fill(null)
		tracker.reset()
		currentRoom = null
		lastLevel = null
	}

	fun tick(mc: Minecraft) {
		val level = mc.level
		val player = mc.player
		if (!state.enabled || !DungeonMapService.inDungeon || level == null || player == null) {
			currentRoom = null
			return
		}
		if (lastLevel !== level) {
			reset()
			lastLevel = level
		}
		if (DungeonMapService.inBoss) {
			currentRoom = null
			return
		}
		val rx = ((player.x - DungeonRoomGeometry.START_X) / DungeonRoomGeometry.ROOM_SIZE.toDouble()).roundToInt().coerceIn(0, 5)
		val rz = ((player.z - DungeonRoomGeometry.START_Z) / DungeonRoomGeometry.ROOM_SIZE.toDouble()).roundToInt().coerceIn(0, 5)
		val idx = rz * 6 + rx
		val cached = cacheByTile[idx]
		if (cached != null) {
			currentRoom = cached
			return
		}
		val frame = DungeonRoomFrameResolver.resolveTile(level, rx, rz)
		if (frame == null) {
			currentRoom = null
			return
		}
		val clay = GridVec(frame.clayPos.x, 0, frame.clayPos.z)
		val rawSecrets = DungeonSecretDatabase.findByRoomName(frame.name)
		val mapped = EnumMap<SecretKind, List<GridVec>>(SecretKind::class.java)
		if (rawSecrets != null) {
			putTransformed(mapped, SecretKind.CHEST, rawSecrets.chest, clay, frame.rotation)
			putTransformed(mapped, SecretKind.WITHER_ESSENCE, rawSecrets.wither, clay, frame.rotation)
			putTransformed(mapped, SecretKind.REDSTONE_KEY, rawSecrets.redstoneKey, clay, frame.rotation)
			putTransformed(mapped, SecretKind.LEVER, rawSecrets.lever, clay, frame.rotation)
			putTransformed(mapped, SecretKind.BAT, rawSecrets.bat, clay, frame.rotation)
			putTransformed(mapped, SecretKind.ITEM, rawSecrets.item, clay, frame.rotation)
		}
		val resolved = CachedRoom(frame, mapped)
		for ((tx, tz) in frame.tiles) {
			cacheByTile[tz * 6 + tx] = resolved
		}
		currentRoom = resolved
	}

	fun onRightClickBlock(mc: Minecraft, pos: BlockPos) {
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		if (!state.bool(DungeonWaypointsModule.HIDE_COMPLETED)) return
		val room = currentRoom ?: return
		val vec = GridVec(pos.x, pos.y, pos.z)
		tracker.markClicked(vec, room.secrets)
		if (DungeonWaypointsModule.allowsPuzzleChestHighlight(room.frame.type, room.frame.name) &&
			mc.level?.getBlockEntity(pos) is ChestBlockEntity) {
			tracker.markDone(vec)
		}
	}

	fun onSoundPacket(packet: ClientboundSoundPacket) {
		if (!state.enabled || !state.bool(DungeonWaypointsModule.SECRETS) || !state.bool(DungeonWaypointsModule.HIDE_COMPLETED)) return
		if (!DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		val room = currentRoom ?: return
		val sound = packet.sound.value()
		if (sound != SoundEvents.BAT_DEATH && sound != SoundEvents.BAT_HURT) return
		tracker.markNearestBat(packet.x, packet.y, packet.z, room.secrets)
	}

	fun onTakeItemEntity(mc: Minecraft, packet: ClientboundTakeItemEntityPacket) {
		if (!state.enabled || !state.bool(DungeonWaypointsModule.SECRETS) || !state.bool(DungeonWaypointsModule.HIDE_COMPLETED)) return
		if (!DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		val level = mc.level ?: return
		val room = currentRoom ?: return
		val item = level.getEntity(packet.itemId) as? ItemEntity ?: return
		val name = DungeonRunState.stripFormatting(item.item.hoverName.string)
		val bp = item.blockPosition()
		tracker.markNearestItem(GridVec(bp.x, bp.y, bp.z), name, room.secrets)
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		val level = mc.level ?: return
		val room = currentRoom ?: return
		val hideCompleted = state.bool(DungeonWaypointsModule.HIDE_COMPLETED)

		val drawn = HashSet<GridVec>()
		if (state.bool(DungeonWaypointsModule.SECRETS) && room.secrets.isNotEmpty()) {
			for ((kind, positions) in room.secrets) {
				if (!DungeonWaypointsModule.isSecretEnabled(state, kind)) continue
				val rgb = DungeonWaypointsModule.secretColor(state, kind)
				val label = DungeonWaypointsModule.resolvedLabel(state, kind.label)
				for (vec in positions) {
					if (hideCompleted && tracker.isDone(vec)) continue
					val pos = BlockPos(vec.x, vec.y, vec.z)
					if (kind == SecretKind.REDSTONE_KEY) {
						val blockState = level.getBlockState(pos)
						if (!blockState.`is`(Blocks.PLAYER_HEAD) && !blockState.`is`(Blocks.PLAYER_WALL_HEAD)) continue
					}
					drawn.add(vec)
					drawBlock(level, pos, rgb, label)
				}
			}
		}

		if (state.bool(DungeonWaypointsModule.SHOW_PUZZLE_CHESTS) &&
			DungeonWaypointsModule.allowsPuzzleChestHighlight(room.frame.type, room.frame.name)) {
			emitPuzzleChests(level, room.frame, hideCompleted, drawn)
		}

		if (state.bool(DungeonWaypointsModule.ETHERWARP)) {
			val etherwarps = tracker.etherwarpWaypoints(room.frame.name)
			if (etherwarps.isNotEmpty()) {
				val rgb = state.int(DungeonWaypointsModule.ETHERWARP_COLOR)
				val clay = GridVec(room.frame.clayPos.x, 0, room.frame.clayPos.z)
				for (wp in etherwarps) {
					val world = DungeonRoomGeometry.realFromClay(wp.relativePos, clay, room.frame.rotation)
					val label = DungeonWaypointsModule.resolvedLabel(state, wp.label.ifEmpty { "Etherwarp" })
					drawBlock(level, BlockPos(world.x, world.y, world.z), rgb, label)
				}
			}
		}
	}

	private fun emitPuzzleChests(
		level: ClientLevel,
		frame: ResolvedRoomFrame,
		hideCompleted: Boolean,
		alreadyDrawn: MutableSet<GridVec>,
	) {
		val center = GridVec(frame.centerPos.x, 0, frame.centerPos.z)
		val minCx = (center.x - DungeonRoomGeometry.HALF_ROOM) shr 4
		val maxCx = (center.x + DungeonRoomGeometry.HALF_ROOM) shr 4
		val minCz = (center.z - DungeonRoomGeometry.HALF_ROOM) shr 4
		val maxCz = (center.z + DungeonRoomGeometry.HALF_ROOM) shr 4
		val rgb = state.int(DungeonWaypointsModule.CHEST_COLOR)
		val label = DungeonWaypointsModule.resolvedLabel(state, SecretKind.CHEST.label)

		for (cx in minCx..maxCx) {
			for (cz in minCz..maxCz) {
				val chunk = level.chunkSource.getChunk(cx, cz, false) ?: continue
				for ((pos, be) in chunk.blockEntities) {
					if (be !is ChestBlockEntity) continue
					val vec = GridVec(pos.x, pos.y, pos.z)
					if (!DungeonRoomGeometry.isInsideRoomTile(vec, center)) continue
					if (hideCompleted && tracker.isDone(vec)) continue
					if (!alreadyDrawn.add(vec)) continue
					drawBlock(level, pos, rgb, label)
				}
			}
		}
	}

	private fun drawBlock(level: ClientLevel, pos: BlockPos, rgb: Int, label: String?) {
		val style = DungeonWaypointsModule.appearance(state, rgb)?.toGizmoStyle() ?: return
		val blockState = level.getBlockState(pos)
		val shape = if (blockState.isAir) null else blockState.getShape(level, pos)
		var labelTop: Vec3? = null
		if (shape != null && !shape.isEmpty) {
			val parts = shape.toAabbs()
			if (parts.isNotEmpty()) {
				for (part in parts) {
					val box = part.move(pos).inflate(0.002)
					Gizmos.cuboid(box, style).setAlwaysOnTop()
					if (labelTop == null) labelTop = Vec3((box.minX + box.maxX) * 0.5, box.maxY + 0.2, (box.minZ + box.maxZ) * 0.5)
				}
			}
		}
		if (labelTop == null) {
			val box = AABB(pos).inflate(0.002)
			Gizmos.cuboid(box, style).setAlwaysOnTop()
			labelTop = Vec3((box.minX + box.maxX) * 0.5, box.maxY + 0.2, (box.minZ + box.maxZ) * 0.5)
		}
		if (!label.isNullOrEmpty()) {
			val argb = (0xFF shl 24) or (rgb and 0xFFFFFF)
			Gizmos.billboardText(label, labelTop, TextGizmo.Style.forColorAndCentered(argb).withScale(0.28f)).setAlwaysOnTop()
		}
	}

	private fun putTransformed(
		out: MutableMap<SecretKind, List<GridVec>>,
		kind: SecretKind,
		relList: List<GridVec>,
		clay: GridVec,
		rotation: Int,
	) {
		if (relList.isEmpty()) return
		out[kind] = relList.map { DungeonRoomGeometry.realFromClay(it, clay, rotation) }
	}
}
