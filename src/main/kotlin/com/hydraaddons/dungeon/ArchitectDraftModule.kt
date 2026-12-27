package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec

object ArchitectDraftModule {
	const val ID = "architect_draft"
	const val ANNOUNCE_DRAFT = "announce_draft"
	const val PUZZLE_FAIL_ALERT = "puzzle_fail_alert"
	const val AUTO_DRAFT = "auto_draft"

	fun build() = GenericModule(
		id = ID,
		name = "Architect Draft",
		description = "Announce Architect's First Draft usage and fetch a draft on puzzle fail.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(ANNOUNCE_DRAFT, "Announce Draft", true),
			SettingSpec.Toggle(PUZZLE_FAIL_ALERT, "Clickable Fetch Button", true),
			SettingSpec.Toggle(AUTO_DRAFT, "Auto Draft", false),
		),
	)
}

object ArchitectDraftLogic {
	private val RESET_REGEX = Regex("""^You used the Architect's First Draft to reset (.+)!$""")
	private val FAIL_REGEX_1 = Regex("""^PUZZLE FAIL! (\w{1,16}) .+$""")
	private val FAIL_REGEX_2 = Regex("""^\[STATUE] Oruo the Omniscient: (\w{1,16}) chose the wrong answer! I shall never forget this moment of misrememberance\.$""")

	fun resetPuzzleName(rawMessage: String): String? =
		RESET_REGEX.matchEntire(DungeonRunState.stripFormatting(rawMessage))?.groupValues?.get(1)

	fun failedPlayer(rawMessage: String): String? {
		val clean = DungeonRunState.stripFormatting(rawMessage)
		FAIL_REGEX_1.matchEntire(clean)?.let { return it.groupValues[1] }
		FAIL_REGEX_2.matchEntire(clean)?.let { return it.groupValues[1] }
		return null
	}
}
