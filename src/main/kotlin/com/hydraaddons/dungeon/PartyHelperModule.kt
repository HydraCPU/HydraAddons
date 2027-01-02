package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec

object PartyHelperModule {
	const val ID = "party_helper"
	const val PARTY_COMMANDS = "party_commands"
	const val LEADER_ONLY = "leader_only"
	const val CMD_WARP = "cmd_warp"
	const val CMD_FLOORS = "cmd_floors"
	const val CMD_TRANSFER = "cmd_transfer"
	const val CMD_ALLINVITE = "cmd_allinvite"
	const val CMD_INVITE = "cmd_invite"
	const val CMD_KICK = "cmd_kick"
	const val CMD_REINVITE = "cmd_reinvite"
	const val CMD_DOWNTIME = "cmd_downtime"
	const val CMD_UTILS = "cmd_utils"
	const val PREFIX = "prefix"

	const val PREFIX_EXCLAMATION = 0
	const val PREFIX_DOT = 1
	const val PREFIX_QUESTION = 2

	fun build() = GenericModule(
		id = ID,
		name = "Party Helper",
		description = "Tracks Hypixel party leader, members, downtime, and executes party chat commands.",
		category = Category.GENERAL,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(PARTY_COMMANDS, "Enable Party Commands", true),
			SettingSpec.Dropdown(PREFIX, "Command Prefix", listOf("!", ".", "?"), PREFIX_EXCLAMATION),
			SettingSpec.Toggle(LEADER_ONLY, "Leader Commands Only When Leader", true),
			SettingSpec.Toggle(CMD_WARP, "!w / !warp", true),
			SettingSpec.Toggle(CMD_FLOORS, "!f0-7 / !m1-7", true),
			SettingSpec.Toggle(CMD_TRANSFER, "!pt / !ptme", true),
			SettingSpec.Toggle(CMD_ALLINVITE, "!ai / !allinv", true),
			SettingSpec.Toggle(CMD_INVITE, "!inv <player>", true),
			SettingSpec.Toggle(CMD_KICK, "!kick <player>", false),
			SettingSpec.Toggle(CMD_REINVITE, "!reinv <player>", false),
			SettingSpec.Toggle(CMD_DOWNTIME, "!dt (Downtime)", true),
			SettingSpec.Toggle(CMD_UTILS, "!coords / !ping / !fps / !tps", true),
		),
	)

	fun prefixChar(mode: Int): Char = when (mode) {
		PREFIX_DOT -> '.'
		PREFIX_QUESTION -> '?'
		else -> '!'
	}
}

data class PartyCommand(
	val sender: String,
	val command: String,
	val args: String,
)

class PartyState {
	private val members = LinkedHashSet<String>()
	private val downtime = LinkedHashMap<String, String>()
	var isInParty: Boolean = false
		private set
	var leader: String? = null
		private set
	var membersKnown: Boolean = false
		private set

	val partySize: Int get() = if (!isInParty) 0 else members.size

	fun reset() {
		isInParty = false
		leader = null
		membersKnown = false
		members.clear()
		downtime.clear()
	}

	fun isMember(name: String): Boolean = members.any { it.equals(name, ignoreCase = true) }

	fun isLeader(name: String): Boolean = leader?.equals(name, ignoreCase = true) == true

	fun recordDowntime(name: String, reason: String = "") {
		downtime[name] = reason.trim()
	}

	fun hasDowntime(): Boolean = downtime.isNotEmpty()

	fun peekDowntime(): Map<String, String> = LinkedHashMap(downtime)

	fun consumeDowntimeNames(): List<String> {
		val names = downtime.keys.toList()
		downtime.clear()
		return names
	}

	fun onChat(rawMessage: String, selfName: String) {
		for (rawLine in rawMessage.split('\n')) {
			val clean = DungeonRunState.stripFormatting(rawLine).trim()
			if (clean.isEmpty() || SEPARATOR_REGEX.matches(clean)) continue
			handleLine(clean, selfName)
		}
	}

	private fun handleLine(clean: String, selfName: String) {
		if (clean in SELF_LEFT_MESSAGES ||
			clean.startsWith("The party was disbanded because") ||
			DISBANDED_REGEX.matches(clean) ||
			KICKED_SELF_REGEX.matches(clean)
		) {
			reset()
			return
		}

		if (isInParty) {
			FLOOR_ENTERED.matchEntire(clean)?.let { match ->
				val enteredBy = match.groupValues[1]
				leader = enteredBy
				addMember(enteredBy)
				addMember(selfName)
				return
			}
		}

		JOINED_OTHER_PARTY.matchEntire(clean)?.let { match ->
			val owner = match.groupValues[1]
			reset()
			isInParty = true
			leader = owner
			membersKnown = true
			addMember(owner)
			addMember(selfName)
			return
		}

		PARTYING_WITH.matchEntire(clean)?.let { match ->
			isInParty = true
			membersKnown = true
			addMember(selfName)
			for (token in match.groupValues[1].split(',')) {
				val name = extractPlayerName(token)
				if (name != null) addMember(name)
			}
			return
		}

		if (clean == "Queueing your party..." || clean == "Party Finder > Your party has been queued in the dungeon finder!") {
			if (!isInParty && selfName.isNotBlank()) {
				isInParty = true
				leader = selfName
				membersKnown = true
				addMember(selfName)
			}
			return
		}

		MEMBER_JOINED.matchEntire(clean)?.let { match ->
			val player = match.groupValues[1]
			if (!isInParty) {
				isInParty = true
				membersKnown = true
				if (leader == null && selfName.isNotBlank()) {
					leader = selfName
					addMember(selfName)
				}
			}
			addMember(selfName)
			addMember(player)
			return
		}

		PARTY_FINDER_JOINED.matchEntire(clean)?.let { match ->
			val player = match.groupValues[1]
			if (selfName.isNotBlank() && player.equals(selfName, ignoreCase = true)) {
				reset()
				isInParty = true
				membersKnown = false
				addMember(selfName)
				return
			}
			if (!isInParty) {
				isInParty = true
				membersKnown = true
				if (leader == null && selfName.isNotBlank()) {
					leader = selfName
				}
			}
			addMember(selfName)
			addMember(player)
			return
		}

		MEMBER_LEFT.matchEntire(clean)?.let { match ->
			removeMember(match.groupValues[1])
			return
		}

		KICKED_OFFLINE.matchEntire(clean)?.let { match ->
			for (token in match.groupValues[1].split(',')) {
				val name = extractPlayerName(token)
				if (name != null) removeMember(name)
			}
			return
		}

		TRANSFERRED_TO.matchEntire(clean)?.let { match ->
			val newLeader = match.groupValues[1]
			val reason = match.groupValues[2]
			val other = match.groupValues[3]
			if (reason.equals("because", ignoreCase = true) && selfName.isNotBlank() && other.equals(selfName, ignoreCase = true)) {
				reset()
				return
			}
			isInParty = true
			leader = newLeader
			addMember(newLeader)
			addMember(selfName)
			if (reason.equals("because", ignoreCase = true)) {
				removeMember(other)
			} else if (other.isNotBlank()) {
				addMember(other)
			}
			return
		}

		ROLE_CHANGED.matchEntire(clean)?.let { match ->
			val actor = match.groupValues[1]
			val target = match.groupValues[2]
			val role = match.groupValues[3]
			isInParty = true
			addMember(actor)
			addMember(target)
			addMember(selfName)
			if (role.equals("Leader", ignoreCase = true)) {
				leader = target
			}
			return
		}

		PROMOTED_LEADER.matchEntire(clean)?.let { match ->
			val newLeader = match.groupValues[1]
			isInParty = true
			leader = newLeader
			addMember(newLeader)
			addMember(selfName)
			return
		}

		WARPED_BY_LEADER.matchEntire(clean)?.let { match ->
			val warpLeader = match.groupValues[1]
			isInParty = true
			leader = warpLeader
			addMember(warpLeader)
			addMember(selfName)
			return
		}

		INVITED_PLAYER.matchEntire(clean)?.let { match ->
			val inviter = match.groupValues[1]
			if (!isInParty) {
				isInParty = true
				membersKnown = true
				leader = inviter
			} else if (leader == null) {
				leader = inviter
			}
			addMember(inviter)
			addMember(selfName)
			return
		}

		PARTY_LIST_HEADER.matchEntire(clean)?.let {
			isInParty = true
			membersKnown = true
			leader = null
			members.clear()
			return
		}

		PARTY_LEADER_LIST.matchEntire(clean)?.let { match ->
			val owner = extractPlayerName(match.groupValues[1].substringBefore('●')) ?: return
			isInParty = true
			leader = owner
			addMember(owner)
			return
		}

		if (clean.startsWith("Party Moderators:") || clean.startsWith("Party Members:")) {
			isInParty = true
			val body = clean.substringAfter(':')
			for (token in body.split('●')) {
				val name = extractPlayerName(token)
				if (name != null) addMember(name)
			}
			return
		}

		PARTY_CHAT_LINE.matchEntire(clean)?.let { match ->
			if (!isInParty) {
				isInParty = true
				membersKnown = false
			}
			addMember(match.groupValues[1])
			addMember(selfName)
			return
		}
	}

	private fun addMember(name: String) {
		if (name.isBlank()) return
		if (members.none { it.equals(name, ignoreCase = true) }) {
			members.add(name)
		}
	}

	private fun removeMember(name: String) {
		if (name.isBlank()) return
		members.removeIf { it.equals(name, ignoreCase = true) }
		if (membersKnown && members.size <= 1) {
			isInParty = false
			leader = null
			membersKnown = false
			members.clear()
		}
	}

	private fun extractPlayerName(raw: String): String? {
		val cleaned = raw.trim().replace(RANK_REGEX, "").trim()
		return PLAYER_WORD_REGEX.matchEntire(cleaned)?.groupValues?.get(1)
	}

	companion object {
		private val SELF_LEFT_MESSAGES = setOf(
			"You left the party.",
			"You are not in a party right now.",
			"You are not currently in a party.",
			"You are not in a party.",
		)
		private val SEPARATOR_REGEX = Regex("""^[-▬=\s]+$""")
		private val RANK_REGEX = Regex("""\[[^\]]+]\s*""")
		private val PLAYER_WORD_REGEX = Regex("""(\w{1,16})""")
		private val DISBANDED_REGEX = Regex("""^(?:\[[^\]]+]\s+)?(\w{1,16}) has disbanded the party!$""")
		private val KICKED_SELF_REGEX = Regex("""^You have been kicked from the party by (?:\[[^\]]+]\s+)?(\w{1,16})$""")
		private val FLOOR_ENTERED = Regex("""^[^\w\s]*\s*(?:\[[^\]]+]\s+)?(\w{1,16}) entered (?:MM )?The Catacombs, (?:Floor [IVX]+|Entrance)!$""")
		private val JOINED_OTHER_PARTY = Regex("""^You have joined (?:\[[^\]]+]\s+)?(\w{1,16})'?s? party!$""")
		private val PARTYING_WITH = Regex("""^You'll be partying with:\s*(.+)$""")
		private val MEMBER_JOINED = Regex("""^(?:\[[^\]]+]\s+)?(\w{1,16}) joined the party\.$""")
		private val PARTY_FINDER_JOINED = Regex("""^Party Finder > (?:\[[^\]]+]\s+)?(\w{1,16}) joined the (?:dungeon )?group!.*$""")
		private val MEMBER_LEFT = Regex("""^(?:\[[^\]]+]\s+)?(\w{1,16}) (?:has left the party|has been removed from the party|was removed from (?:the|your) party because they disconnected)\.$""")
		private val KICKED_OFFLINE = Regex("""^Kicked (.+) because they were offline\.$""")
		private val TRANSFERRED_TO = Regex("""^The party was transferred to (?:\[[^\]]+]\s+)?(\w{1,16}) (by|because) (?:\[[^\]]+]\s+)?(\w{1,16})(?:\s+.*)?$""")
		private val ROLE_CHANGED = Regex("""^(?:\[[^\]]+]\s+)?(\w{1,16}) has (?:promoted|demoted) (?:\[[^\]]+]\s+)?(\w{1,16}) to Party (Leader|Moderator|Member)$""")
		private val PROMOTED_LEADER = Regex("""^(?:\[[^\]]+]\s+)?(\w{1,16}) has been promoted to Party Leader$""")
		private val WARPED_BY_LEADER = Regex("""^Party Leader, (?:\[[^\]]+]\s+)?(\w{1,16}), summoned you to their server\.$""")
		private val INVITED_PLAYER = Regex("""^(?:\[[^\]]+]\s+)?(\w{1,16}) invited (?:\[[^\]]+]\s+)?(\w{1,16}) to the party! They have \d+ seconds to accept\.$""")
		private val PARTY_LIST_HEADER = Regex("""^Party Members \((\d+)\)$""")
		private val PARTY_LEADER_LIST = Regex("""^Party Leader:\s*(.+)$""")
		private val PARTY_CHAT_LINE = Regex("""^Party > (?:\[[^\]]+]\s+)?(\w{1,16}):.*$""")
	}
}

object PartyCommandLogic {
	private val PARTY_CHAT_REGEX = Regex("""^Party > (?:\[[^\]]+]\s+)?(\w{1,16}):\s*(.+)$""")
	private val FLOOR_NAMES = arrayOf(
		"ENTRANCE",
		"FLOOR_ONE",
		"FLOOR_TWO",
		"FLOOR_THREE",
		"FLOOR_FOUR",
		"FLOOR_FIVE",
		"FLOOR_SIX",
		"FLOOR_SEVEN",
	)

	fun parsePartyChat(rawMessage: String, prefix: Char = '!'): PartyCommand? {
		val clean = DungeonRunState.stripFormatting(rawMessage).trim()
		val match = PARTY_CHAT_REGEX.matchEntire(clean) ?: return null
		val sender = match.groupValues[1]
		val body = match.groupValues[2].trim()
		if (body.length < 2 || body[0] != prefix) return null
		val afterPrefix = body.substring(1).trim()
		if (afterPrefix.isEmpty()) return null
		val space = afterPrefix.indexOf(' ')
		val cmd = (if (space < 0) afterPrefix else afterPrefix.substring(0, space)).lowercase()
		val args = if (space < 0) "" else afterPrefix.substring(space + 1).trim()
		return PartyCommand(sender, cmd, args)
	}

	fun floorJoinCommand(master: Boolean, floor: Int): String? {
		if (master) {
			if (floor !in 1..7) return null
			return "joininstance MASTER_CATACOMBS_${FLOOR_NAMES[floor]}"
		}
		if (floor !in 0..7) return null
		return "joininstance CATACOMBS_${FLOOR_NAMES[floor]}"
	}

	fun parseFloorShorthand(command: String): Pair<Boolean, Int>? {
		if (command.length != 2) return null
		val first = command[0].lowercaseChar()
		val digit = command[1] - '0'
		return when (first) {
			'f' -> if (digit in 0..7) false to digit else null
			'm' -> if (digit in 1..7) true to digit else null
			else -> null
		}
	}
}

class PartyCommandQueue {
	private data class Pending(val command: String, val readyAtMs: Long)

	private val queue = ArrayDeque<Pending>()
	private var lastSentMs = Long.MIN_VALUE / 4

	fun clear() {
		queue.clear()
		lastSentMs = Long.MIN_VALUE / 4
	}

	fun enqueue(command: String, nowMs: Long, isSelf: Boolean) {
		if (queue.size >= 4) return
		val delay = if (isSelf) SELF_DELAY_MS else OTHER_DELAY_MS
		val minSpacing = lastSentMs + MIN_INTERVAL_MS
		val prevReady = queue.lastOrNull()?.readyAtMs?.plus(MIN_INTERVAL_MS) ?: Long.MIN_VALUE
		val readyAt = maxOf(nowMs + delay, minSpacing, prevReady)
		queue.addLast(Pending(command, readyAt))
	}

	fun pollDue(nowMs: Long): String? {
		val head = queue.firstOrNull() ?: return null
		if (nowMs < head.readyAtMs || nowMs - lastSentMs < MIN_INTERVAL_MS) return null
		queue.removeFirst()
		lastSentMs = nowMs
		return head.command
	}

	companion object {
		const val SELF_DELAY_MS = 550L
		const val OTHER_DELAY_MS = 250L
		const val MIN_INTERVAL_MS = 650L
	}
}
