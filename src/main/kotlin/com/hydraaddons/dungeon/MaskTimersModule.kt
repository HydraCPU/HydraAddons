package com.hydraaddons.dungeon

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import java.util.Locale
import kotlin.math.roundToInt

enum class MaskTimerKind(
	val label: String,
	val suffix: String,
	val colorCode: String,
	val defaultCooldownTicks: Int,
	val invulnTicks: Int,
) {
	BONZO("Bonzo", "Mask", "§9", 180 * 20, 3 * 20),
	SPIRIT("Spirit", "Mask", "§f", 30 * 20, 3 * 20),
	PHOENIX("Phoenix", "Pet", "§c", 60 * 20, 4 * 20);

	val partyMessage: String get() = "Popped $label $suffix!"
	val procTitle: String get() = "$colorCode$label Procced!"
	val readyTitle: String get() = "$colorCode$label is Ready!"
	val procDurationMs: Long get() = invulnTicks * 50L
}

enum class EquippedMask {
	BONZO,
	SPIRIT,
	NONE,
}

object MaskTimersModule {
	const val ID = "mask_timers"
	const val POSITION = "position"
	const val STYLE = "style"
	const val DUNGEONS_ONLY = "dungeons_only"
	const val BOSS_ONLY = "boss_only"
	const val ALWAYS_SHOW = "always_show"
	const val CENTER_COOLDOWN = "center_cooldown"
	const val INVULN_TIMERS = "invuln_timers"
	const val PROC_NOTIFICATION = "proc_notification"
	const val READY_NOTIFICATION = "ready_notification"
	const val ANNOUNCE_PROC = "announce_proc"
	const val SCALE = "scale"

	const val STYLE_DEFAULT = 0
	const val STYLE_ZYRYON = 1

	fun build() = GenericModule(
		id = ID,
		name = "Mask Timers",
		description = "Noamm-style Bonzo, Spirit, and Phoenix cooldown and invulnerability timers.",
		category = Category.DUNGEONS,
		section = DungeonSection.GENERAL.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Position(POSITION, "Edit HUD Position", HudPosition(9971, 10)),
			SettingSpec.Dropdown(STYLE, "Style", listOf("Default", "Zyryon"), STYLE_DEFAULT),
			SettingSpec.Toggle(DUNGEONS_ONLY, "Dungeons Only", true),
			SettingSpec.Toggle(BOSS_ONLY, "Boss Only", false),
			SettingSpec.Toggle(ALWAYS_SHOW, "Always Show", false),
			SettingSpec.Toggle(CENTER_COOLDOWN, "Center Cooldown", true),
			SettingSpec.Toggle(INVULN_TIMERS, "Invulnerability Timers", false),
			SettingSpec.Toggle(PROC_NOTIFICATION, "Proc Notification", true),
			SettingSpec.Toggle(READY_NOTIFICATION, "Ready Notification", true),
			SettingSpec.Toggle(ANNOUNCE_PROC, "Proc Message", false),
			SettingSpec.Slider(SCALE, "Scale", 0.5, 3.0, 0.1, 1.0, "x"),
		),
	)
}

object MaskTimersLogic {
	private val BONZO_REGEX = Regex("""^Your (?:.+ )?Bonzo's Mask saved your life!$""")
	private val SPIRIT_REGEX = Regex("""^Second Wind Activated! Your Spirit Mask saved your life!$""")
	private val PHOENIX_REGEX = Regex("""^Your Phoenix Pet saved you from certain death!$""")
	private val COOLDOWN_REGEX = Regex("""Cooldown:\s*(\d+(?:\.\d+)?)s""", RegexOption.IGNORE_CASE)
	private val SUMMON_PET_REGEX = Regex("""^You summoned your (.+)!$""")
	private val DESPAWN_PET_REGEX = Regex("""^You despawned your (.+)!$""")
	private val AUTOPET_REGEX = Regex("""^Autopet equipped your \[Lvl \d+] (.+)!.*$""")

	fun matchProc(rawMessage: String): MaskTimerKind? {
		val clean = DungeonRunState.stripFormatting(rawMessage)
		return when {
			BONZO_REGEX.matches(clean) -> MaskTimerKind.BONZO
			SPIRIT_REGEX.matches(clean) -> MaskTimerKind.SPIRIT
			PHOENIX_REGEX.matches(clean) -> MaskTimerKind.PHOENIX
			else -> null
		}
	}

	fun parsePhoenixEquippedChange(rawMessage: String): Boolean? {
		val clean = DungeonRunState.stripFormatting(rawMessage)
		SUMMON_PET_REGEX.matchEntire(clean)?.let { match ->
			return match.groupValues[1].contains("Phoenix", ignoreCase = true)
		}
		AUTOPET_REGEX.matchEntire(clean)?.let { match ->
			return match.groupValues[1].contains("Phoenix", ignoreCase = true)
		}
		DESPAWN_PET_REGEX.matchEntire(clean)?.let { match ->
			if (match.groupValues[1].contains("Phoenix", ignoreCase = true)) return false
		}
		return null
	}

	fun parseBonzoCooldownTicks(loreLines: List<String>): Int {
		for (raw in loreLines) {
			val clean = DungeonRunState.stripFormatting(raw)
			val match = COOLDOWN_REGEX.find(clean) ?: continue
			val seconds = match.groupValues[1].toDoubleOrNull() ?: continue
			if (seconds > 0.0) return (seconds * 20.0).roundToInt()
		}
		return MaskTimerKind.BONZO.defaultCooldownTicks
	}

	fun equippedMask(helmetSkyBlockId: String?): EquippedMask {
		val id = helmetSkyBlockId?.uppercase(Locale.ROOT) ?: return EquippedMask.NONE
		return when {
			id.contains("BONZO_MASK") -> EquippedMask.BONZO
			id.contains("SPIRIT_MASK") -> EquippedMask.SPIRIT
			else -> EquippedMask.NONE
		}
	}
}

class MaskTimersTracker {
	private val cooldowns = IntArray(MaskTimerKind.entries.size)
	private val actives = IntArray(MaskTimerKind.entries.size)
	private val notifiedReady = BooleanArray(MaskTimerKind.entries.size) { true }

	fun reset() {
		cooldowns.fill(0)
		actives.fill(0)
		notifiedReady.fill(true)
	}

	fun onProc(
		kind: MaskTimerKind,
		bonzoCooldownTicks: Int = MaskTimerKind.BONZO.defaultCooldownTicks,
	) {
		val idx = kind.ordinal
		cooldowns[idx] = if (kind == MaskTimerKind.BONZO) bonzoCooldownTicks else kind.defaultCooldownTicks
		actives[idx] = kind.invulnTicks
		notifiedReady[idx] = false
	}

	fun tickServer(): List<MaskTimerKind> {
		val newlyReady = mutableListOf<MaskTimerKind>()
		for (kind in MaskTimerKind.entries) {
			val i = kind.ordinal
			if (actives[i] > 0) actives[i]--
			if (cooldowns[i] > 0) {
				cooldowns[i]--
				notifiedReady[i] = false
				if (cooldowns[i] == 0 && !notifiedReady[i]) {
					notifiedReady[i] = true
					newlyReady.add(kind)
				}
			} else if (!notifiedReady[i]) {
				notifiedReady[i] = true
				newlyReady.add(kind)
			}
		}
		return newlyReady
	}

	fun cooldownTicks(kind: MaskTimerKind): Int = cooldowns[kind.ordinal]

	fun activeTicks(kind: MaskTimerKind): Int = actives[kind.ordinal]

	fun hasAnyRunning(): Boolean = cooldowns.any { it > 0 } || actives.any { it > 0 }

	fun formatHudLine(kind: MaskTimerKind, style: Int, worn: Boolean): String {
		val cd = cooldowns[kind.ordinal]
		return if (style == MaskTimersModule.STYLE_DEFAULT) {
			if (cd > 0) {
				"${kind.colorCode}${kind.label} ${kind.suffix}: §a${String.format(Locale.ROOT, "%.1f", cd / 20.0)}"
			} else {
				"${kind.colorCode}${kind.label} ${kind.suffix}: §aREADY"
			}
		} else {
			val arrow = if (worn) "§a>" else "§c>"
			if (cd > 0) {
				"${kind.colorCode}${kind.label} $arrow §e${String.format(Locale.ROOT, "%.2f", cd / 20.0)}"
			} else {
				"${kind.colorCode}${kind.label} $arrow §aReady"
			}
		}
	}

	fun formatCenterCooldownLines(): List<String> = buildList {
		for (kind in MaskTimerKind.entries) {
			val cd = cooldowns[kind.ordinal]
			if (cd > 0) {
				add("${kind.colorCode}${kind.label} ${kind.suffix}: §a${String.format(Locale.ROOT, "%.1f", cd / 20.0)}")
			}
		}
	}

	fun formatInvulnerabilityBanner(): String? {
		val active = MaskTimerKind.entries.maxByOrNull { actives[it.ordinal] } ?: return null
		val ticks = actives[active.ordinal]
		if (ticks <= 0) return null
		val timeColor = if (ticks < 20) "§c" else "§a"
		return "${active.colorCode}${active.label}: $timeColor${String.format(Locale.ROOT, "%.1f", ticks / 20.0)}"
	}
}

class ServerTickClock {
	private var anchorGameTime = -1L
	private var lastSetTimeGameTime = -1L
	private var postedTicks = 0L
	private var pendingSkips = 0L
	private var ticksSinceLastSetTime = 0
	private var pingsSinceLastSetTime = 0
	private var usingPings = false
	private var sawNegativePing = false
	private var hasLastPingId = false
	private var lastPingId = 0

	fun reset() {
		anchorGameTime = -1L
		lastSetTimeGameTime = -1L
		postedTicks = 0L
		pendingSkips = 0L
		ticksSinceLastSetTime = 0
		pingsSinceLastSetTime = 0
		usingPings = false
		sawNegativePing = false
		hasLastPingId = false
		lastPingId = 0
	}

	fun onPing(id: Int): Int {
		if (id == 0) return 0
		if (id < 0) {
			sawNegativePing = true
		} else if (sawNegativePing) {
			return 0
		}
		if (hasLastPingId && id == lastPingId) return 0
		hasLastPingId = true
		lastPingId = id
		if (!usingPings) {
			usingPings = true
			anchorGameTime = -1L
			lastSetTimeGameTime = -1L
			postedTicks = 0L
			pendingSkips = 0L
			ticksSinceLastSetTime = 0
			pingsSinceLastSetTime = 1
			return 1
		}
		pingsSinceLastSetTime++
		if (pendingSkips > 0L) {
			pendingSkips--
			return 0
		}
		if (anchorGameTime >= 0L) postedTicks++
		return 1
	}

	fun onClientTick(): Int {
		if (usingPings) return 0
		if (pendingSkips > 0L) {
			pendingSkips--
			return 0
		}
		if (anchorGameTime >= 0L && ticksSinceLastSetTime >= MAX_INTERPOLATED_TICKS) return 0
		ticksSinceLastSetTime++
		if (anchorGameTime >= 0L) postedTicks++
		return 1
	}

	fun onSetTime(gameTime: Long): Int {
		if (usingPings) {
			val pingsInWindow = pingsSinceLastSetTime
			pingsSinceLastSetTime = 0
			if (anchorGameTime < 0L) {
				anchorGameTime = gameTime
				lastSetTimeGameTime = gameTime
				postedTicks = 0L
				pendingSkips = 0L
				return 0
			}
			if (gameTime <= lastSetTimeGameTime) {
				if (pingsInWindow > 0) {
					anchorGameTime = -1L
					lastSetTimeGameTime = -1L
					postedTicks = 0L
					pendingSkips = 0L
				}
				return 0
			}
			lastSetTimeGameTime = gameTime
			val deficit = (gameTime - anchorGameTime) - postedTicks
			if (deficit !in -MAX_CORRECTION..MAX_CORRECTION) {
				anchorGameTime = gameTime
				postedTicks = 0L
				pendingSkips = 0L
				return 0
			}
			if (pingsInWindow == 0 && deficit > 0L) {
				usingPings = false
				ticksSinceLastSetTime = 0
				pendingSkips = 0L
				postedTicks += deficit
				return deficit.toInt()
			}
			if (deficit <= -PING_DEADBAND) {
				pendingSkips = -deficit
				return 0
			}
			pendingSkips = 0L
			if (deficit >= PING_DEADBAND) {
				postedTicks += deficit
				return deficit.toInt()
			}
			return 0
		}
		ticksSinceLastSetTime = 0
		if (anchorGameTime < 0L) {
			anchorGameTime = gameTime
			lastSetTimeGameTime = gameTime
			postedTicks = 0L
			pendingSkips = 0L
			return 0
		}
		lastSetTimeGameTime = gameTime
		val deficit = (gameTime - anchorGameTime) - postedTicks
		if (deficit !in -MAX_CORRECTION..MAX_CORRECTION) {
			anchorGameTime = gameTime
			postedTicks = 0L
			pendingSkips = 0L
			return 0
		}
		if (deficit < 0L) {
			pendingSkips = -deficit
			return 0
		}
		pendingSkips = 0L
		if (deficit > 0L) {
			postedTicks += deficit
			return deficit.toInt()
		}
		return 0
	}

	companion object {
		private const val MAX_INTERPOLATED_TICKS = 20
		private const val MAX_CORRECTION = 100L
		private const val PING_DEADBAND = 2L
	}
}

object MaskTimersPanel {
	fun buildEditorStub(state: ModuleState): HudPanel {
		val position = state.value(MaskTimersModule.POSITION) as HudPosition
		val lines = JsonArray().apply {
			add("Bonzo Mask: 90.0")
			add("Spirit Mask: 15.0")
			add("Phoenix Pet: 30.0")
		}
		val json = JsonObject().apply {
			addProperty("id", MaskTimersModule.ID)
			addProperty("style", "compact")
			addProperty("visible", false)
			addProperty("background", false)
			addProperty("x", position.x)
			addProperty("y", position.y)
			add("lines", lines)
		}
		return HudPanel(false, json.toString())
	}
}
