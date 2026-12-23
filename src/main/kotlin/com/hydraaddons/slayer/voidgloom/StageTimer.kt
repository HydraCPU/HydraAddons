package com.hydraaddons.slayer.voidgloom

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.ModuleState
import java.util.Locale
import java.util.UUID

class StageTimer(private val durationMs: Long = LASER_DURATION_MS) {
	private var trackedBoss: UUID? = null
	private var laserStartedAt: Long? = null

	fun update(boss: UUID?, laserActive: Boolean, nowMs: Long): Long? {
		if (boss == null) {
			clear()
			return null
		}
		if (boss != trackedBoss) {
			trackedBoss = boss
			laserStartedAt = null
		}
		if (!laserActive) {
			laserStartedAt = null
			return null
		}
		val started = laserStartedAt ?: nowMs.also { laserStartedAt = it }
		return (durationMs - (nowMs - started)).coerceAtLeast(0L)
	}

	fun clear() {
		trackedBoss = null
		laserStartedAt = null
	}

	companion object {
		const val LASER_DURATION_MS = 6500L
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
