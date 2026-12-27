package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.gui.GuiController
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents

object RoomAlertsService {
	private val state = requireNotNull(ModuleRegistry.state(RoomAlertsModule.ID))
	private val tracker = RoomAlertsTracker()

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		tracker.clear()
	}

	fun tick(mc: Minecraft) {
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) {
			tracker.clear()
			return
		}
		val snap = DungeonMapService.snapshot ?: return
		val cell = snap.currentCell
		if (cell !in 0 until (snap.gridCols * snap.gridRows)) return
		val col = cell % snap.gridCols
		val row = cell / snap.gridCols
		val room = snap.cells[col to row] ?: return
		val roomKey = canonicalRoomKey(snap.cells, col, row, snap.gridCols)
		val fired = tracker.update(
			roomKey = roomKey,
			roomType = room.type,
			roomName = room.name,
			secrets = room.secretsTotal,
			checkmark = room.checkmark,
			nowMs = monotonicMillis(),
			clearedEnabled = state.bool(RoomAlertsModule.CLEARED_ALERT),
			secretsDoneEnabled = state.bool(RoomAlertsModule.SECRETS_DONE_ALERT),
			durationSeconds = state.number(RoomAlertsModule.DURATION),
		)
		if (fired != null && state.bool(RoomAlertsModule.PLAY_SOUND)) {
			mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 1.0f, 0.5f))
		}
	}

	fun render(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		val alert = tracker.current(monotonicMillis()) ?: return
		val enabledForKind = if (alert.kind == RoomAlertKind.SECRETS_DONE) {
			state.bool(RoomAlertsModule.SECRETS_DONE_ALERT)
		} else {
			state.bool(RoomAlertsModule.CLEARED_ALERT)
		}
		if (!enabledForKind) return
		val scale = state.number(RoomAlertsModule.SCALE).toFloat().coerceIn(1.0f, 4.0f)
		graphics.pose().pushMatrix()
		try {
			graphics.pose().translate(graphics.guiWidth() * 0.5f, graphics.guiHeight() * 0.444f)
			graphics.pose().scale(scale, scale)
			graphics.centeredText(mc.font, alert.text, 0, 0, alert.color)
		} finally {
			graphics.pose().popMatrix()
		}
	}

	private fun canonicalRoomKey(cells: Map<Pair<Int, Int>, RoomCell>, col: Int, row: Int, cols: Int): Int {
		val target = cells[col to row] ?: return -1
		if (target.name.isBlank()) return row * cols + col
		var best = row * cols + col
		for ((coord, cell) in cells) {
			if (cell.name == target.name && cell.type == target.type) {
				val idx = coord.second * cols + coord.first
				if (idx < best) best = idx
			}
		}
		return best
	}
}
