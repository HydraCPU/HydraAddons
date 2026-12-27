package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import kotlin.math.abs
import kotlin.math.roundToInt

object RagnarockModule {
	const val ID = "ragnarock_alerts"
	const val CANCEL_ALERT = "cancel_alert"
	const val STRENGTH_GAINED = "strength_gained"
	const val PLAY_SOUND = "play_sound"

	fun build() = GenericModule(
		id = ID,
		name = "Ragnarock Alerts",
		description = "Alerts when Ragnarock Axe cast is cancelled or completes with strength gained.",
		category = Category.DUNGEONS,
		section = DungeonSection.GENERAL.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(CANCEL_ALERT, "Cancelled Alert", true),
			SettingSpec.Toggle(STRENGTH_GAINED, "Strength Gained Alert", true),
			SettingSpec.Toggle(PLAY_SOUND, "Play Alert Sound", true),
		),
	)
}

enum class RagnarockActionBar {
	NONE,
	CHANNELING,
	CASTING,
	CANCELLED,
}

sealed interface RagnarockEvent {
	data class CastCompleted(val strengthGain: Int) : RagnarockEvent
	data object Cancelled : RagnarockEvent
}

object RagnarockLogic {
	private val STRENGTH_REGEX = Regex("""Strength:\s*(?:[^\d+\-\n]{0,4})?\+([\d,]+(?:\.\d+)?)""")
	private val CANCELLED_REGEX = Regex("""Ragnarock was cancelled due to (?:being hit|taking damage)!""", RegexOption.IGNORE_CASE)
	private val CHANNELING_BAR_REGEX = Regex("""\bCASTING\s+IN\b""", RegexOption.IGNORE_CASE)
	private val CASTING_BAR_REGEX = Regex("""\bCASTING\b""", RegexOption.IGNORE_CASE)
	private val CANCELLED_BAR_REGEX = Regex("""\bCANCELLED\b""", RegexOption.IGNORE_CASE)

	fun isCancelledMessage(rawMessage: String): Boolean =
		CANCELLED_REGEX.containsMatchIn(DungeonRunState.stripFormatting(rawMessage).trim())

	fun parseActionBar(rawActionBar: String): RagnarockActionBar {
		val clean = DungeonRunState.stripFormatting(rawActionBar)
		return when {
			CHANNELING_BAR_REGEX.containsMatchIn(clean) -> RagnarockActionBar.CHANNELING
			CASTING_BAR_REGEX.containsMatchIn(clean) -> RagnarockActionBar.CASTING
			CANCELLED_BAR_REGEX.containsMatchIn(clean) -> RagnarockActionBar.CANCELLED
			else -> RagnarockActionBar.NONE
		}
	}

	fun isWolfCastSound(soundPath: String, pitch: Float): Boolean {
		val lower = soundPath.lowercase()
		val wolfSound = lower.contains("wolf") && (lower.contains("death") || lower.contains("howl"))
		return wolfSound && abs(pitch - 1.4920635f) < 0.05f
	}

	fun parseStrengthGain(lore: List<String>): Int {
		for (line in lore) {
			val clean = DungeonRunState.stripFormatting(line)
			val match = STRENGTH_REGEX.find(clean) ?: continue
			val base = match.groupValues[1].replace(",", "").toDoubleOrNull() ?: continue
			return (base * 1.5).roundToInt()
		}
		return 0
	}
}

class RagnarockTracker {
	private enum class Phase {
		IDLE,
		CHANNELING,
		ACTIVE_CAST,
		CANCELLED_COOLDOWN,
	}

	private var phase = Phase.IDLE
	private var lastChannelMs = 0L
	private var lastCastMs = 0L
	private var lastCancelMs = 0L
	private var cachedStrengthGain = 0

	fun reset() {
		phase = Phase.IDLE
		lastChannelMs = 0L
		lastCastMs = 0L
		lastCancelMs = 0L
		cachedStrengthGain = 0
	}

	fun onActionBar(
		rawActionBar: String,
		holdingRagnarock: Boolean,
		hotbarStrengthGain: Int,
		nowMs: Long,
	): RagnarockEvent? {
		val state = RagnarockLogic.parseActionBar(rawActionBar)
		if (hotbarStrengthGain > 0 && (holdingRagnarock || state == RagnarockActionBar.CHANNELING)) {
			cachedStrengthGain = hotbarStrengthGain
		}
		return when (state) {
			RagnarockActionBar.CHANNELING -> {
				phase = Phase.CHANNELING
				lastChannelMs = nowMs
				null
			}
			RagnarockActionBar.CASTING -> {
				val fromChannel = phase == Phase.CHANNELING || (lastChannelMs > 0L && nowMs - lastChannelMs <= 6_000L)
				val cooldownOk = if (fromChannel) {
					lastCastMs == 0L || nowMs - lastCastMs >= 2_500L
				} else {
					lastCastMs == 0L || nowMs - lastCastMs >= 10_500L
				}
				val owned = fromChannel || holdingRagnarock || hotbarStrengthGain > 0
				val shouldFire = phase != Phase.ACTIVE_CAST && cooldownOk && owned
				phase = Phase.ACTIVE_CAST
				if (!shouldFire) return null
				lastCastMs = nowMs
				val gain = if (hotbarStrengthGain > 0) hotbarStrengthGain else cachedStrengthGain
				RagnarockEvent.CastCompleted(gain)
			}
			RagnarockActionBar.CANCELLED -> {
				val fromChannel = phase == Phase.CHANNELING || (lastChannelMs > 0L && nowMs - lastChannelMs <= 6_000L)
				val owned = fromChannel || holdingRagnarock
				val cooldownOk = lastCancelMs == 0L || nowMs - lastCancelMs >= 2_500L
				if (!owned || !cooldownOk || phase == Phase.CANCELLED_COOLDOWN) return null
				phase = Phase.CANCELLED_COOLDOWN
				lastCancelMs = nowMs
				RagnarockEvent.Cancelled
			}
			RagnarockActionBar.NONE -> {
				if (phase == Phase.ACTIVE_CAST && lastCastMs > 0L && nowMs - lastCastMs >= 10_500L) {
					phase = Phase.IDLE
				} else if (phase == Phase.CANCELLED_COOLDOWN && lastCancelMs > 0L && nowMs - lastCancelMs >= 2_500L) {
					phase = Phase.IDLE
				} else if (phase == Phase.CHANNELING && lastChannelMs > 0L && nowMs - lastChannelMs >= 5_000L) {
					phase = Phase.IDLE
				}
				null
			}
		}
	}

	fun onSound(
		soundPath: String,
		pitch: Float,
		holdingRagnarock: Boolean,
		nearPlayer: Boolean,
		strengthGain: Int,
		nowMs: Long,
	): RagnarockEvent? {
		if (!RagnarockLogic.isWolfCastSound(soundPath, pitch)) return null
		if (lastCastMs > 0L && nowMs - lastCastMs < 3_000L) return null
		val fromChannel = phase == Phase.CHANNELING && lastChannelMs > 0L && nowMs - lastChannelMs <= 6_000L
		val owned = holdingRagnarock || fromChannel || (nearPlayer && strengthGain > 0)
		if (!owned) return null
		phase = Phase.ACTIVE_CAST
		lastCastMs = nowMs
		val gain = if (strengthGain > 0) strengthGain else cachedStrengthGain
		return RagnarockEvent.CastCompleted(gain)
	}

	fun onChat(rawMessage: String, nowMs: Long): RagnarockEvent? {
		if (!RagnarockLogic.isCancelledMessage(rawMessage)) return null
		if (lastCancelMs > 0L && nowMs - lastCancelMs < 2_500L) return null
		phase = Phase.CANCELLED_COOLDOWN
		lastCancelMs = nowMs
		return RagnarockEvent.Cancelled
	}
}
