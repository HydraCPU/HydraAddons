package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.StainedGlassBlock
import net.minecraft.world.level.block.state.BlockState

object IHateDoorsService {
	private val state = requireNotNull(ModuleRegistry.state(IHateDoorsModule.ID))
	private val replacedDoors = HashSet<Long>()
	private var tickCounter = 0
	private var lastColorIndex = -1

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		replacedDoors.clear()
		tickCounter = 0
		lastColorIndex = -1
	}

	fun onBlockUpdate(mc: Minecraft, packet: ClientboundBlockUpdatePacket) {
		val level = mc.level ?: return
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		replaceIfRestoredDoorBlock(level, packet.pos, packet.blockState)
	}

	fun onSectionBlocksUpdate(mc: Minecraft, packet: ClientboundSectionBlocksUpdatePacket) {
		val level = mc.level ?: return
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		packet.runUpdates { pos, blockState ->
			replaceIfRestoredDoorBlock(level, pos, blockState)
		}
	}

	fun onBlockChangedAck(mc: Minecraft) {
		val level = mc.level ?: return
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss || replacedDoors.isEmpty()) return
		refreshTrackedDoors(level, currentGlassState(), colorChanged = false)
	}

	fun tick(mc: Minecraft) {
		val level = mc.level
		if (!state.enabled || level == null || !DungeonMapService.inDungeon || DungeonMapService.inBoss) {
			if (replacedDoors.isNotEmpty()) replacedDoors.clear()
			return
		}
		tickCounter++
		val colorIndex = state.int(IHateDoorsModule.GLASS_COLOR)
		val colorChanged = colorIndex != lastColorIndex
		lastColorIndex = colorIndex
		val glassState = glassBlock(colorIndex).defaultBlockState()

		if (replacedDoors.isNotEmpty()) {
			refreshTrackedDoors(level, glassState, colorChanged)
		}

		if (!colorChanged && tickCounter % 10 != 0) return
		val floor = DungeonMapService.stats?.floor ?: DungeonFloor.F7
		val pos = BlockPos.MutableBlockPos()

		for (row in 0 until floor.rows) {
			for (col in 0 until floor.cols) {
				if (col + 1 < floor.cols) {
					val x = DungeonWorldScanner.START_X + col * DungeonWorldScanner.ROOM_STEP + 16
					val z = DungeonWorldScanner.START_Z + row * DungeonWorldScanner.ROOM_STEP
					scanDoor(level, pos, x, z, glassState, colorChanged)
				}
				if (row + 1 < floor.rows) {
					val x = DungeonWorldScanner.START_X + col * DungeonWorldScanner.ROOM_STEP
					val z = DungeonWorldScanner.START_Z + row * DungeonWorldScanner.ROOM_STEP + 16
					scanDoor(level, pos, x, z, glassState, colorChanged)
				}
			}
		}
	}

	private fun replaceIfRestoredDoorBlock(level: ClientLevel, pos: BlockPos, blockState: BlockState) {
		if (!isDoorBlock(blockState.block)) return
		val floor = DungeonMapService.stats?.floor ?: DungeonFloor.F7
		val center = IHateDoorsLogic.doorCenterForBlock(pos.x, pos.y, pos.z, floor.cols, floor.rows) ?: return
		val key = BlockPos.asLong(center.first, IHateDoorsLogic.MIN_DOOR_Y, center.second)
		if (key !in replacedDoors) return
		val glassState = currentGlassState()
		if (level.getBlockState(pos) != glassState) {
			level.setBlock(pos, glassState, 3)
		}
	}

	private fun refreshTrackedDoors(level: ClientLevel, glassState: BlockState, colorChanged: Boolean) {
		val pos = BlockPos.MutableBlockPos()
		val toRemove = mutableListOf<Long>()
		for (key in replacedDoors) {
			val cx = BlockPos.getX(key)
			val cz = BlockPos.getZ(key)
			if (!level.hasChunk(cx shr 4, cz shr 4)) continue
			var nonAir = 0
			for (dx in -1..1) {
				for (dz in -1..1) {
					for (y in IHateDoorsLogic.MIN_DOOR_Y..IHateDoorsLogic.MAX_DOOR_Y) {
						val current = level.getBlockState(pos.set(cx + dx, y, cz + dz))
						if (!current.isAir) nonAir++
						val block = current.block
						if (IHateDoorsLogic.shouldReplaceBlock(isDoorBlock(block), isGlassBlock(block), true, colorChanged) &&
							current != glassState) {
							level.setBlock(pos.immutable(), glassState, 3)
						}
					}
				}
			}
			if (nonAir == 0) toRemove.add(key)
		}
		if (toRemove.isNotEmpty()) replacedDoors.removeAll(toRemove.toSet())
	}

	private fun scanDoor(
		level: ClientLevel,
		pos: BlockPos.MutableBlockPos,
		cx: Int,
		cz: Int,
		glassState: BlockState,
		colorChanged: Boolean,
	) {
		if (!level.hasChunk(cx shr 4, cz shr 4)) return
		val key = BlockPos.asLong(cx, IHateDoorsLogic.MIN_DOOR_Y, cz)
		val tracked = key in replacedDoors
		if (tracked) return

		var doorBlocks = 0
		for (dx in -1..1) {
			for (dz in -1..1) {
				for (y in IHateDoorsLogic.MIN_DOOR_Y..IHateDoorsLogic.MAX_DOOR_Y) {
					if (isDoorBlock(level.getBlockState(pos.set(cx + dx, y, cz + dz)).block)) {
						doorBlocks++
					}
				}
			}
		}
		if (doorBlocks < IHateDoorsLogic.MIN_INITIAL_DOOR_BLOCKS) return
		replacedDoors.add(key)
		for (dx in -1..1) {
			for (dz in -1..1) {
				for (y in IHateDoorsLogic.MIN_DOOR_Y..IHateDoorsLogic.MAX_DOOR_Y) {
					val current = level.getBlockState(pos.set(cx + dx, y, cz + dz))
					val block = current.block
					if (IHateDoorsLogic.shouldReplaceBlock(isDoorBlock(block), isGlassBlock(block), true, colorChanged) &&
						current != glassState) {
						level.setBlock(pos.immutable(), glassState, 3)
					}
				}
			}
		}
	}

	private fun isDoorBlock(block: Block): Boolean =
		block === Blocks.COAL_BLOCK ||
			block === Blocks.DYED_TERRACOTTA.red() ||
			block === Blocks.INFESTED_CHISELED_STONE_BRICKS

	private fun isGlassBlock(block: Block): Boolean =
		block === Blocks.GLASS || block is StainedGlassBlock

	private fun currentGlassState(): BlockState =
		glassBlock(state.int(IHateDoorsModule.GLASS_COLOR)).defaultBlockState()

	private fun glassBlock(index: Int): Block = when (index) {
		1 -> Blocks.STAINED_GLASS.white()
		2 -> Blocks.STAINED_GLASS.orange()
		3 -> Blocks.STAINED_GLASS.magenta()
		4 -> Blocks.STAINED_GLASS.lightBlue()
		5 -> Blocks.STAINED_GLASS.yellow()
		6 -> Blocks.STAINED_GLASS.lime()
		7 -> Blocks.STAINED_GLASS.pink()
		8 -> Blocks.STAINED_GLASS.gray()
		9 -> Blocks.STAINED_GLASS.lightGray()
		10 -> Blocks.STAINED_GLASS.cyan()
		11 -> Blocks.STAINED_GLASS.purple()
		12 -> Blocks.STAINED_GLASS.blue()
		13 -> Blocks.STAINED_GLASS.brown()
		14 -> Blocks.STAINED_GLASS.green()
		15 -> Blocks.STAINED_GLASS.red()
		16 -> Blocks.STAINED_GLASS.black()
		else -> Blocks.GLASS
	}
}
