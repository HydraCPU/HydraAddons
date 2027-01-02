package com.hydraaddons.slayer.voidgloom

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.ModuleState
import java.util.Locale
import java.util.UUID

class StageTimer(
	private val durationMs: Long = LASER_DURATION_MS,
	private val displayGraceMs: Long = LASER_DISPLAY_GRACE_MS,
	private val offGraceMs: Long = LASER_OFF_GRACE_MS,
) {
	private var trackedBoss: UUID? = null
	private var laserStartedAt: Long? = null
	private var lastLaserAt: Long? = null

	fun update(boss: UUID?, laserActive: Boolean, nowMs: Long): Long? {
		if (boss == null) {
			clear()
			return null
		}
		if (boss != trackedBoss) {
			trackedBoss = boss
			laserStartedAt = null
			lastLaserAt = null
		}
		if (laserActive) {
			val started = laserStartedAt ?: nowMs.also { laserStartedAt = it }
			lastLaserAt = nowMs
			return (durationMs - (nowMs - started)).coerceAtLeast(0L)
		}
		val started = laserStartedAt ?: return null
		val remaining = (durationMs - (nowMs - started)).coerceAtLeast(0L)
		val lastActive = lastLaserAt
		val gap = if (lastActive != null) nowMs - lastActive else Long.MAX_VALUE
		if (remaining <= 0L || gap !in 0L..offGraceMs) {
			laserStartedAt = null
			lastLaserAt = null
			return null
		}
		return if (gap <= displayGraceMs) remaining else null
	}

	fun clear() {
		trackedBoss = null
		laserStartedAt = null
		lastLaserAt = null
	}

	companion object {
		const val LASER_DURATION_MS = 6500L
		const val LASER_DISPLAY_GRACE_MS = 350L
		const val LASER_OFF_GRACE_MS = 1200L
	}
}

object StageInfoText {
	fun lines(status: String?, laserRemainingMs: Long?, showStatus: Boolean, showLaser: Boolean): List<String> = buildList {
		if (showStatus && !status.isNullOrBlank()) add(status)
		if (showLaser && laserRemainingMs != null) {
			add(String.format(Locale.ROOT, "Laser: %.1fs", laserRemainingMs / 1000.0))
		}
	}
}

object StageInfoPanel {
	fun build(state: ModuleState, lines: List<String>): HudPanel {
		val position = state.value(StageInfoModule.POSITION) as HudPosition
		val visible = state.enabled && lines.isNotEmpty()
		val json = JsonObject().apply {
			addProperty("id", StageInfoModule.ID)
			addProperty("style", "compact")
			addProperty("visible", visible)
			addProperty("background", state.bool(StageInfoModule.BACKGROUND))
			addProperty("x", position.x)
			addProperty("y", position.y)
			add("lines", JsonArray().apply { lines.forEach(::add) })
		}
		return HudPanel(visible, json.toString())
	}
}
