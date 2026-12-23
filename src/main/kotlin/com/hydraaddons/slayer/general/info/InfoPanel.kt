package com.hydraaddons.slayer.general.info

import com.google.gson.JsonObject
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.ModuleState
import java.util.Locale

object InfoPanel {
	private fun time(ms: Long?) = ms?.let { String.format(Locale.ROOT, "%.2fs", it / 1000.0) } ?: "--"

	fun build(state: ModuleState, stats: SlayerStats?, active: Boolean, count: String): HudPanel {
		val position = state.value("position") as HudPosition
		val rows = JsonObject()
		if (state.bool("kills")) rows.addProperty("Session kills", (stats?.kills ?: 0).toString())
		if (state.bool("last")) rows.addProperty("Last kill", time(stats?.lastKill))
		if (state.bool("hourly")) rows.addProperty("Bosses / hour", stats?.hourly?.let { String.format(Locale.ROOT, "%.1f", it) } ?: "--")
		if (state.bool("avg_kill")) rows.addProperty("Avg. kill", time(stats?.averageKill))
		if (state.bool("avg_spawn")) rows.addProperty("Avg. spawn", time(stats?.averageSpawn))
		if (state.bool(SlayerInfoModule.SHOW_COUNT)) rows.addProperty("Boss count", count)
		val visible = state.enabled && rows.size() > 0 && (active || !state.bool("hide_idle"))
		val json = JsonObject().apply {
			addProperty("id", SlayerInfoModule.ID)
			addProperty("style", "card")
			addProperty("visible", visible)
			addProperty("title", "Slayer Info")
			addProperty("status", if (active) "Active" else "Idle")
			addProperty("background", state.bool("background"))
			addProperty("x", position.x)
			addProperty("y", position.y)
			add("rows", rows)
		}
		return HudPanel(visible, json.toString())
	}
}
