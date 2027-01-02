package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec

object AutoRequeueModule {
	const val ID = "auto_requeue"
	const val DELAY = "delay"
	const val USE_INSTANCE_REQUEUE = "use_instance_requeue"
	const val CHECK_PARTY = "check_party"
	const val MIN_PARTY_SIZE = "min_party_size"

	fun build() = GenericModule(
		id = ID,
		name = "Auto Requeue",
		description = "Automatically requeues the Catacombs floor on run end with party and downtime checks.",
		category = Category.DUNGEONS,
		section = DungeonSection.GENERAL.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Slider(DELAY, "Requeue Delay", 0.5, 10.0, 0.5, 0.5, "s"),
			SettingSpec.Toggle(USE_INSTANCE_REQUEUE, "Use /instancerequeue", true),
			SettingSpec.Toggle(CHECK_PARTY, "Check Party Leader & Size", true),
			SettingSpec.Slider(MIN_PARTY_SIZE, "Min Party Size", 1.0, 5.0, 1.0, 5.0),
		),
	)
}

object AutoRequeueLogic {
	private val DEFEATED_REGEX = Regex("""^\s*(?:☠\s+)?Defeated .+ in \d+m \d+s.*$""")
	private val EXTRA_STATS_REGEX = Regex("""^\s*> EXTRA STATS <\s*$""")

	fun isRunEndMessage(rawMessage: String): Boolean {
		val clean = DungeonRunState.stripFormatting(rawMessage).trim()
		return DEFEATED_REGEX.matches(clean) || EXTRA_STATS_REGEX.matches(clean)
	}

	fun buildCommand(floor: DungeonFloor?, useInstanceRequeue: Boolean): String? {
		if (useInstanceRequeue) return "instancerequeue"
		if (floor == null) return null
		return PartyCommandLogic.floorJoinCommand(floor.isMaster, floor.number)
	}

	fun effectivePartySize(trackedSize: Int, membersKnown: Boolean, dungeonTabSize: Int): Int =
		if (membersKnown) trackedSize else maxOf(trackedSize, dungeonTabSize)

	fun blockReason(
		checkParty: Boolean,
		inParty: Boolean,
		isLeader: Boolean,
		partySize: Int,
		minPartySize: Int,
		hasDowntime: Boolean,
	): String? {
		if (checkParty) {
			if (!inParty) return "Not in a party."
			if (!isLeader) return "You are not the party leader."
			if (partySize < minPartySize) return "Not enough players in party! ($partySize/$minPartySize)"
		}
		if (hasDowntime) return "There are players in downtime!"
		return null
	}
}
