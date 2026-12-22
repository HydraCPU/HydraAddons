package com.hydraaddons.slayer.general

import com.hydraaddons.slayer.SlayerNames

class SlayerParty {
	private val members = mutableSetOf<String>()
	private val rank = Regex("""\[[^]\r\n]+]\s*""")
	private val username = Regex("""\w{1,16}""")
	private val joined = Regex("""You (?:have )?joined (\w{1,16})(?:'s|'|’s|’) party[.!]?""")
	private val roster = Regex("""(Party Leader|Party Moderators?|Party Members?|You'll be partying with):\s*(.*)""")
	private val transfer = Regex("""The party was transferred to (\w{1,16}) (by|because) (\w{1,16})( left)?[.!]?""")
	private val summon = Regex("""Party Leader, (\w{1,16}), summoned you to their server[.!]?""")
	private val finder = Regex("""Party Finder > (\w{1,16}) joined the (?:dungeon )?group![^\n]*""")
	private val join = Regex("""(\w{1,16}) (?:has )?joined the party[.!]?""")
	private val leave = Regex("""(\w{1,16}) (?:has )?left the party[.!]?""")
	private val removal = Regex("""(\w{1,16}) (?:has been|was) (?:removed|kicked) from (?:the|your) party(?: because they (?:disconnected|were offline)| by \w{1,16})?[.!]?""")
	private val disband = Regex("""\w{1,16} (?:has )?disbanded the party[.!]?""")
	private val exitMessages = listOf(
		"You left the party", "You have left the party", "You have been kicked from the party",
		"You were kicked from the party", "You have been removed from the party", "You are not in a party",
		"You are not currently in a party", "The party was disbanded", "The party has been disbanded",
	)

	fun clear() = members.clear()

	fun contains(name: String): Boolean = name.lowercase() in members

	fun receive(message: String) {
		if (!message.contains("part", ignoreCase = true)) return
		for (raw in message.lineSequence()) {
			val line = SlayerNames.stripFormatting(raw)
			if ('>' in line && !line.startsWith("Party Finder > ")) continue
			parse(rank.replace(line, "").trim())
		}
	}

	private fun parse(line: String) {
		if (exitMessages.any(line::startsWith) || disband.matches(line)) {
			clear()
			return
		}
		joined.matchEntire(line)?.let {
			clear()
			add(it.groupValues[1])
			return
		}
		roster.matchEntire(line)?.let {
			if (it.groupValues[1] == "Party Leader" || it.groupValues[1] == "You'll be partying with") clear()
			for (entry in it.groupValues[2].split('●', '○', ',')) add(entry.trim().trimEnd('.', '!'))
			return
		}
		transfer.matchEntire(line)?.let {
			val (leader, reason, previous) = it.destructured
			add(leader)
			if (reason == "by") add(previous) else members.remove(previous.lowercase())
			return
		}
		val arrival = join.matchEntire(line) ?: summon.matchEntire(line) ?: finder.matchEntire(line)
		if (arrival != null) {
			add(arrival.groupValues[1])
			return
		}
		val departure = leave.matchEntire(line) ?: removal.matchEntire(line) ?: return
		members.remove(departure.groupValues[1].lowercase())
	}

	private fun add(name: String) {
		if (members.size < 100 && username.matches(name)) members.add(name.lowercase())
	}
}
