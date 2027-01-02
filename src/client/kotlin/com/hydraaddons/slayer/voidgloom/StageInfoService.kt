package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.gui.HudPanelSource
import com.hydraaddons.slayer.SlayerBossScope
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import java.util.UUID

object StageInfoService : HudPanelSource {
	private val state = requireNotNull(ModuleRegistry.state(StageInfoModule.ID))
	private val timer = StageTimer()
	private var version = -1L
	private var lastLines: List<String> = emptyList()
	private var lastEnabled = false
	private var lastOwned = false
	private var lastTier: Int? = null
	private var lastStatus: String? = null
	private var lastBoss: UUID? = null
	private var lastSeenAt = Long.MIN_VALUE

	private const val BOSS_GAP_GRACE_MS = 1000L

	@Volatile override var panel: HudPanel = StageInfoPanel.build(state, emptyList())
		private set

	val trackedBoss: UUID? get() = lastBoss

	fun isEnabled(): Boolean = state.enabled

	fun allowsOtherBosses(): Boolean = state.enabled && state.bool(StageInfoModule.OTHER_BOSSES)

	fun clear() {
		timer.clear()
		lastOwned = false
		lastTier = null
		lastStatus = null
		lastBoss = null
		lastSeenAt = Long.MIN_VALUE
		publish(emptyList())
	}

	fun tick(
		mc: Minecraft,
		observation: VoidgloomObservation?,
		missingOwner: UUID?,
		laserActive: Boolean,
		playerActive: Boolean = false,
	) {
		val player = mc.player
		val level = mc.level
		if (!state.enabled || player == null || level == null || !player.isAlive || player.isSpectator) {
			if (lastBoss != null || lastLines.isNotEmpty() || lastEnabled != state.enabled || version != ModuleRegistry.version) {
				clear()
			}
			return
		}
		val now = monotonicMillis()
		val candidateId = observation?.uuid ?: missingOwner
		val activeId = candidateId ?: lastBoss?.takeIf {
			now - lastSeenAt in 0L..BOSS_GAP_GRACE_MS && level.getEntity(it)?.isAlive == true
		}
		if (activeId == null) {
			if (lastBoss != null || lastLines.isNotEmpty() || lastEnabled != state.enabled || version != ModuleRegistry.version) {
				clear()
			}
			return
		}
		if (candidateId != null) {
			lastSeenAt = now
		}
		if (activeId != lastBoss) {
			lastBoss = activeId
			lastStatus = null
			lastTier = null
			lastOwned = observation?.owned == true
		}
		if (observation != null) {
			lastOwned = observation.owned
			if (observation.tier != null) lastTier = observation.tier
			if (!observation.statusText.isNullOrBlank()) lastStatus = observation.statusText
		}
		val allowedOwner = lastOwned || state.bool(StageInfoModule.OTHER_BOSSES)
		val allowedTier = StageInfoModule.allowsTier(state, lastTier)
		val entity = level.getEntity(activeId)
		val distanceSq = entity?.distanceToSqr(player) ?: Double.POSITIVE_INFINITY
		val remaining = timer.update(activeId, laserActive, now)
		if (!allowedOwner || !allowedTier || !SlayerBossScope.allows(lastOwned, distanceSq, playerActive)) {
			publish(emptyList())
			return
		}
		val lines = StageInfoText.lines(
			status = lastStatus,
			laserRemainingMs = remaining,
			showStatus = state.bool(StageInfoModule.SHOW_STATUS),
			showLaser = state.bool(StageInfoModule.LASER_TIMER),
		)
		publish(lines)
	}

	private fun publish(lines: List<String>) {
		val currentVersion = ModuleRegistry.version
		if (lastEnabled == state.enabled && version == currentVersion && lastLines == lines) return
		lastEnabled = state.enabled
		version = currentVersion
		lastLines = lines
		panel = StageInfoPanel.build(state, lines)
	}
}
