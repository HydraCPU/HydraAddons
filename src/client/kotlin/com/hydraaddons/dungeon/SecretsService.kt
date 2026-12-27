package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.gui.GuiController
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.gui.HudPanelSource
import com.hydraaddons.module.HudPosition
import com.hydraaddons.slayer.general.toGizmoStyle
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gizmos.Gizmos
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.ButtonBlock
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.LeverBlock
import net.minecraft.world.level.block.SkullBlock
import net.minecraft.world.level.block.WallSkullBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.AttachFace
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import kotlin.math.max
import kotlin.math.roundToInt

object SecretsService : HudPanelSource {
	private data class ClickedSecret(val pos: BlockPos, val expiresAt: Long)

	private val state = requireNotNull(ModuleRegistry.state(SecretsModule.ID))
	private val clicked = LinkedHashMap<BlockPos, ClickedSecret>()
	private var lastVersion = -1L

	@Volatile override var panel: HudPanel = SecretsHudPanel.buildEditorStub(state)
		private set

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		clicked.clear()
		syncEditorStub()
	}

	fun tick(mc: Minecraft) {
		syncEditorStub()
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) {
			if (clicked.isNotEmpty()) clicked.clear()
			return
		}
		val now = monotonicMillis()
		val it = clicked.entries.iterator()
		while (it.hasNext()) {
			if (now >= it.next().value.expiresAt) it.remove()
		}
	}

	fun onRightClickBlock(mc: Minecraft, pos: BlockPos) {
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		val level = mc.level ?: return
		val block = level.getBlockState(pos).block
		val isSecretBlock = block === Blocks.CHEST ||
			block === Blocks.TRAPPED_CHEST ||
			block === Blocks.LEVER ||
			block is SkullBlock ||
			block is WallSkullBlock
		if (!isSecretBlock) return
		if (state.bool(SecretsModule.CLICKED_HIGHLIGHT)) {
			val durationMs = (state.number(SecretsModule.DISPLAY_TIME) * 1000.0).roundToInt().coerceIn(500, 5000).toLong()
			clicked[pos.immutable()] = ClickedSecret(pos.immutable(), monotonicMillis() + durationMs)
		}
		if (state.bool(SecretsModule.SECRET_SOUND)) {
			playSecretSound(mc)
		}
	}

	fun onSoundPacket(mc: Minecraft, packet: ClientboundSoundPacket) {
		if (!state.enabled || !state.bool(SecretsModule.SECRET_SOUND)) return
		if (!DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		val sound = packet.sound.value()
		if (sound == SoundEvents.BAT_DEATH) {
			playSecretSound(mc)
		}
	}

	private fun playSecretSound(mc: Minecraft) {
		mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f, 0.7f))
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || !state.bool(SecretsModule.CLICKED_HIGHLIGHT) || clicked.isEmpty()) return
		if (!DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		val appearance = SecretsModule.appearance(state) ?: return
		val throughWalls = state.bool(SecretsModule.THROUGH_WALLS)
		val style = appearance.toGizmoStyle()
		val now = monotonicMillis()
		for ((pos, entry) in clicked) {
			if (now >= entry.expiresAt) continue
			val box = AABB(pos)
			val gizmo = Gizmos.cuboid(box, style)
			if (throughWalls) gizmo.setAlwaysOnTop()
		}
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || !state.bool(SecretsModule.SECRET_HUD)) return
		if (!DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		if (mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		val found = DungeonMapService.lastRoomSecretsFound
		val total = DungeonMapService.lastRoomSecretsTotal
		if (total <= 0) return
		val colorCode = SecretsLogic.colorCodeByPercent(found, total)
		val text = "§7Secrets: $colorCode$found/$total"
		val font = mc.font
		val pos = state.value(SecretsModule.POSITION) as HudPosition
		val anchorX = (pos.x / 10000.0f).coerceIn(0f, 1f)
		val anchorY = (pos.y / 10000.0f).coerceIn(0f, 1f)
		val drawX = (max(0f, graphics.guiWidth() - font.width(text).toFloat()) * anchorX).roundToInt()
		val drawY = (max(0f, graphics.guiHeight() - 10f) * anchorY).roundToInt()
		graphics.text(font, text, drawX, drawY, 0xFFFFFFFF.toInt(), true)
	}

	fun leverShape(blockState: BlockState, pos: BlockPos): VoxelShape? {
		if (!state.enabled || !state.bool(SecretsModule.LEVER_HITBOX) || !DungeonMapService.inDungeon) return null
		val floorNum = DungeonMapService.stats?.floor?.number ?: 0
		if (SecretsLogic.isBlacklistedF7Lever(pos.x, pos.y, pos.z, floorNum)) return null
		val size = state.number(SecretsModule.LEVER_SIZE).coerceIn(0.5, 1.0)
		return attachedShape(blockState, size)
	}

	fun buttonShape(blockState: BlockState): VoxelShape? {
		if (!state.enabled || !state.bool(SecretsModule.BUTTON_HITBOX) || !DungeonMapService.inDungeon) return null
		val size = state.number(SecretsModule.BUTTON_SIZE).coerceIn(0.4, 1.0)
		return attachedShape(blockState, size)
	}

	fun skullShape(): VoxelShape? {
		if (!state.enabled || !state.bool(SecretsModule.SKULL_HITBOX) || !DungeonMapService.inDungeon) return null
		return Shapes.block()
	}

	fun mushroomShape(): VoxelShape? {
		if (!state.enabled || !state.bool(SecretsModule.MUSHROOM_HITBOX) || !DungeonMapService.inDungeon) return null
		return Shapes.block()
	}

	private fun attachedShape(blockState: BlockState, size: Double): VoxelShape {
		if (size >= 0.99) return Shapes.block()
		val pad = (1.0 - size) * 0.5
		val face = if (blockState.hasProperty(FaceAttachedHorizontalDirectionalBlock.FACE)) {
			blockState.getValue(FaceAttachedHorizontalDirectionalBlock.FACE)
		} else {
			return Shapes.block()
		}
		val facing = if (blockState.hasProperty(HorizontalDirectionalBlock.FACING)) {
			blockState.getValue(HorizontalDirectionalBlock.FACING)
		} else {
			Direction.NORTH
		}
		return when (face) {
			AttachFace.FLOOR -> Shapes.box(pad, 0.0, pad, 1.0 - pad, size, 1.0 - pad)
			AttachFace.CEILING -> Shapes.box(pad, 1.0 - size, pad, 1.0 - pad, 1.0, 1.0 - pad)
			AttachFace.WALL -> when (facing) {
				Direction.EAST -> Shapes.box(0.0, pad, pad, size, 1.0 - pad, 1.0 - pad)
				Direction.WEST -> Shapes.box(1.0 - size, pad, pad, 1.0, 1.0 - pad, 1.0 - pad)
				Direction.SOUTH -> Shapes.box(pad, pad, 0.0, 1.0 - pad, 1.0 - pad, size)
				else -> Shapes.box(pad, pad, 1.0 - size, 1.0 - pad, 1.0 - pad, 1.0)
			}
		}
	}

	private fun syncEditorStub() {
		val version = ModuleRegistry.version
		if (version == lastVersion) return
		lastVersion = version
		panel = SecretsHudPanel.buildEditorStub(state)
	}
}
