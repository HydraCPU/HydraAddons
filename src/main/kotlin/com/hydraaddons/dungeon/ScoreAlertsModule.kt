package com.hydraaddons.dungeon

import com.hydraaddons.gui.HudAlert
import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec

object ScoreAlertsModule {
	const val ID = "score_alerts"
	const val SCORE_270 = "score_270"
	const val SCORE_300 = "score_300"
	const val PARTY_MESSAGE = "party_message"
	const val PLAY_SOUND = "play_sound"
	const val MIMIC_MESSAGE = "mimic_message"
	const val PRINCE_MESSAGE = "prince_message"

	fun build() = GenericModule(
		id = ID,
		name = "Score Alerts",
		description = "Alert on 270 and 300 dungeon score and announce Mimic/Prince kills.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(SCORE_270, "270 Score Alert", true),
			SettingSpec.Toggle(SCORE_300, "300 Score Alert", true),
			SettingSpec.Toggle(PARTY_MESSAGE, "Send Party Message", false),
			SettingSpec.Toggle(PLAY_SOUND, "Play Sound", true),
			SettingSpec.Toggle(MIMIC_MESSAGE, "Mimic Killed Message", false),
			SettingSpec.Toggle(PRINCE_MESSAGE, "Prince Killed Message", false),
		),
	)
}

enum class ScoreMilestone(val threshold: Int, val alertText: String, val partyText: String) {
	SCORE_270(270, "270 SCORE!", "270 Score!"),
	SCORE_300(300, "300 SCORE!", "300 Score!"),
}

data class ScoreAlert(val milestone: ScoreMilestone, val expiresAt: Long) : HudAlert {
	override val text: String get() = milestone.alertText
	override fun opacity(now: Long): Float = ((expiresAt - now) / FADE_MS).coerceIn(0f, 1f)

	companion object {
		const val DURATION_MS = 2000L
		const val FADE_MS = 300f
	}
}

class ScoreAlertsTracker {
	private var alerted270 = false
	private var alerted300 = false
	private var announcedMimic = false
	private var announcedPrince = false
	@Volatile private var alert: ScoreAlert? = null

	fun current(now: Long): ScoreAlert? = alert?.takeIf { now < it.expiresAt }

	fun reset() {
		alerted270 = false
		alerted300 = false
		announcedMimic = false
		announcedPrince = false
		alert = null
	}

	fun evaluateScore(score: Int, alert270: Boolean, alert300: Boolean, nowMs: Long = 0L): ScoreMilestone? {
		if (score >= 300 && !alerted300) {
			alerted300 = true
			alerted270 = true
			if (alert300) {
				if (nowMs > 0L) alert = ScoreAlert(ScoreMilestone.SCORE_300, nowMs + ScoreAlert.DURATION_MS)
				return ScoreMilestone.SCORE_300
			}
			return null
		}
		if (score >= 270 && !alerted270) {
			alerted270 = true
			if (alert270) {
				if (nowMs > 0L) alert = ScoreAlert(ScoreMilestone.SCORE_270, nowMs + ScoreAlert.DURATION_MS)
				return ScoreMilestone.SCORE_270
			}
		}
		return null
	}

	fun consumeMimicAnnouncement(mimicKilled: Boolean): Boolean {
		if (!mimicKilled || announcedMimic) return false
		announcedMimic = true
		return true
	}

	fun consumePrinceAnnouncement(princeKilled: Boolean): Boolean {
		if (!princeKilled || announcedPrince) return false
		announcedPrince = true
		return true
	}
}
