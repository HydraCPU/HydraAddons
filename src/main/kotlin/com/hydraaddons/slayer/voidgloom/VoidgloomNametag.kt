package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.slayer.SlayerNames
import com.hydraaddons.slayer.SlayerRole
import com.hydraaddons.slayer.SlayerTarget
import java.util.UUID

enum class VoidgloomPhase { HITS, DAMAGE }

object VoidgloomNametag {
	const val BOSS_NAME = "voidgloom seraph"

	private const val badge = """[\p{So}\p{Sm}\p{Co}※&&[^❤♥+−]][\uFE0E\uFE0F]?"""
	private val title = """(?:\[Lv\s*\d+\]\s*)?(?:$badge\s*){0,2}Voidgloom Seraph(?:\s+(?:IV|III|II|I|V))?\s+(?:$badge\s+){0,2}"""
	private val number = """\d+(?:,\d{3})*(?:\.\d+)?[kmbt]?"""
	private val hitShield = Regex("""$title(\d+)\s+Hits?""", RegexOption.IGNORE_CASE)
	private val health = Regex("""$title($number)(?:\s*/\s*$number)?\s*[❤♥]\uFE0F?""", RegexOption.IGNORE_CASE)

	fun phase(rawLabel: String): VoidgloomPhase? {
		val label = SlayerNames.stripFormatting(rawLabel).replace('\u00a0', ' ')
		val hits = hitShield.matchEntire(label)?.groupValues?.get(1)?.toIntOrNull()
		if (hits != null && hits > 0) return VoidgloomPhase.HITS
		val amount = health.matchEntire(label)?.groupValues?.get(1) ?: return null
		val value = amount.trimEnd { it.isLetter() }.replace(",", "").toDoubleOrNull()
		return if (value != null && value.isFinite() && value > 0.0) VoidgloomPhase.DAMAGE else null
	}
}

data class VoidgloomObservation(
	val uuid: UUID,
	val phase: VoidgloomPhase?,
	val phasesConflict: Boolean = false,
) {
	companion object {
		fun owned(uuid: UUID, target: SlayerTarget, playerName: String): VoidgloomObservation? {
			if (target.role != SlayerRole.BOSS || target.bossName != VoidgloomNametag.BOSS_NAME ||
				target.ownershipAmbiguous || !playerName.equals(target.owner, ignoreCase = true)) return null
			return VoidgloomObservation(uuid, target.voidgloomPhase, target.voidgloomPhasesConflict)
		}
	}
}
