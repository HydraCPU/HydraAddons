package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.gui.HudAlertSource
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents

object ScoreAlertsService : HudAlertSource {
	private val state = requireNotNull(ModuleRegistry.state(ScoreAlertsModule.ID))
	private val mapState = requireNotNull(ModuleRegistry.state(DungeonMapModule.ID))
	private val tracker = ScoreAlertsTracker()

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		tracker.reset()
	}

	fun tick(mc: Minecraft) {
		if (!state.enabled || !DungeonMapService.inDungeon) return
		val stats = DungeonMapService.stats ?: return
		val paul = DungeonMapService.isPaulActive || mapState.bool(DungeonMapModule.PAUL_EZPZ)
		val score = DungeonScoreCalculator.calculate(stats, paulEzpz = paul).total
		val milestone = tracker.evaluateScore(
			score = score,
			alert270 = state.bool(ScoreAlertsModule.SCORE_270),
			alert300 = state.bool(ScoreAlertsModule.SCORE_300),
			nowMs = monotonicMillis(),
		)
		if (milestone != null) {
			mc.player?.sendSystemMessage(Component.literal("§d§l[HydraAddons] §f${milestone.partyText}"))
			if (state.bool(ScoreAlertsModule.PARTY_MESSAGE)) {
				mc.connection?.sendCommand("pc ${milestone.partyText}")
			}
			if (state.bool(ScoreAlertsModule.PLAY_SOUND)) {
				mc.player?.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 1.0f, 1.5f)
			}
		}
		if (state.bool(ScoreAlertsModule.MIMIC_MESSAGE) && tracker.consumeMimicAnnouncement(stats.mimicKilled)) {
			mc.connection?.sendCommand("pc Mimic Killed!")
		}
		if (state.bool(ScoreAlertsModule.PRINCE_MESSAGE) && tracker.consumePrinceAnnouncement(stats.princeKilled)) {
			mc.connection?.sendCommand("pc Prince Killed!")
		}
	}

	override fun current(now: Long): ScoreAlert? {
		if (!state.enabled) {
			tracker.reset()
			return null
		}
		return tracker.current(now)
	}
}
