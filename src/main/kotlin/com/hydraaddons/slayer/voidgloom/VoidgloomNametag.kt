package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.slayer.SlayerNames
import com.hydraaddons.slayer.SlayerRole
import com.hydraaddons.slayer.SlayerTarget
import java.util.UUID

enum class VoidgloomPhase { HITS, DAMAGE }

object VoidgloomNametag {
	const val BOSS_NAME = "voidgloom seraph"

	private const val badge = """[\p{So}\p{Sm}\p{Co}\p{Lo}※&&[^❤♥+−]][\uFE0E\uFE0F]?"""
	private val title = """(?:\[Lv\s*\d+\]\s*)?(?:$badge\s*){0,3}Voidgloom Seraph(?:\s+(?:IV|III|II|I|V))?\s+(?:$badge\s+){0,3}"""
	private val tierRegex = Regex("""Voidgloom Seraph\s+(IV|III|II|I)\b""", RegexOption.IGNORE_CASE)
	private val number = """\d+(?:,\d{3})*(?:\.\d+)?[kmbt]?"""
	private val hitShield = Regex("""$title(\d+\s+Hits?)""", RegexOption.IGNORE_CASE)
	private val hitCount = Regex("""^(\d+)\s+Hits?$""", RegexOption.IGNORE_CASE)
	private val health = Regex("""$title(($number)(?:\s*/\s*$number)?\s*[❤♥]\uFE0F?)""", RegexOption.IGNORE_CASE)

	fun phase(rawLabel: String): VoidgloomPhase? {
		val label = SlayerNames.stripFormatting(rawLabel).replace('\u00a0', ' ')
		val hitText = hitShield.matchEntire(label)?.groupValues?.get(1)
		if (hitText != null) {
			val hits = hitCount.matchEntire(hitText)?.groupValues?.get(1)?.toIntOrNull()
			return if (hits != null && hits > 0) VoidgloomPhase.HITS else null
		}
		val amount = health.matchEntire(label)?.groupValues?.get(2) ?: return null
		val value = amount.trimEnd { it.isLetter() }.replace(",", "").toDoubleOrNull()
		return if (value != null && value.isFinite() && value > 0.0) VoidgloomPhase.DAMAGE else null
	}

	fun statusText(rawLabel: String): String? {
		val label = SlayerNames.stripFormatting(rawLabel).replace('\u00a0', ' ')
		val hitText = hitShield.matchEntire(label)?.groupValues?.get(1)
		if (hitText != null) {
			val hits = hitCount.matchEntire(hitText)?.groupValues?.get(1)?.toIntOrNull()
			return if (hits != null && hits > 0) hitText.replace(Regex("""\s+"""), " ") else null
		}
		val healthMatch = health.matchEntire(label) ?: return null
		val amount = healthMatch.groupValues[2]
		val value = amount.trimEnd { it.isLetter() }.replace(",", "").toDoubleOrNull()
		return if (value != null && value.isFinite() && value > 0.0) healthMatch.groupValues[1] else null
	}

	fun tier(rawLabel: String): Int? {
		val label = SlayerNames.stripFormatting(rawLabel).replace('\u00a0', ' ')
		return when (tierRegex.find(label)?.groupValues?.get(1)?.uppercase()) {
			"I" -> 1
			"II" -> 2
			"III" -> 3
			"IV" -> 4
			else -> null
		}
	}

	fun hitCount(statusText: String?): Int? {
		if (statusText.isNullOrBlank()) return null
		val clean = SlayerNames.stripFormatting(statusText).replace('\u00a0', ' ').trim()
		val hits = hitCount.matchEntire(clean)?.groupValues?.get(1)?.toIntOrNull()
		return if (hits != null && hits > 0) hits else null
	}

	fun formatForLog(raw: String): String = buildString {
		for (ch in raw.take(160)) {
			if (ch.code in 0x20..0x7E) append(ch)
			else append("\\u%04X".format(ch.code))
		}
	}
}

data class VoidgloomObservation(
	val uuid: UUID,
	val phase: VoidgloomPhase?,
	val phasesConflict: Boolean = false,
	val unrecognizedLabel: String? = null,
	val owned: Boolean = true,
	val statusText: String? = null,
	val tier: Int? = null,
) {
	companion object {
		fun owned(uuid: UUID, target: SlayerTarget, playerName: String): VoidgloomObservation? {
			if (target.role != SlayerRole.BOSS || target.bossName != VoidgloomNametag.BOSS_NAME ||
				target.ownershipAmbiguous || !playerName.equals(target.owner, ignoreCase = true)) return null
			val label = if (target.voidgloomPhase == null && !target.voidgloomPhasesConflict) target.voidgloomLabel else null
			return VoidgloomObservation(
				uuid, target.voidgloomPhase, target.voidgloomPhasesConflict, label,
				owned = true, statusText = target.voidgloomStatus, tier = target.voidgloomTier,
			)
		}

		fun any(uuid: UUID, target: SlayerTarget, playerName: String): VoidgloomObservation? {
			if (target.role != SlayerRole.BOSS || target.bossName != VoidgloomNametag.BOSS_NAME ||
				target.ownershipAmbiguous || target.owner == null) return null
			val isOwned = playerName.equals(target.owner, ignoreCase = true)
			val label = if (target.voidgloomPhase == null && !target.voidgloomPhasesConflict) target.voidgloomLabel else null
			return VoidgloomObservation(
				uuid, target.voidgloomPhase, target.voidgloomPhasesConflict, label,
				owned = isOwned, statusText = target.voidgloomStatus, tier = target.voidgloomTier,
			)
		}
	}
}
