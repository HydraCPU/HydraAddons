package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

data class LeapTeammate(
	val name: String,
	val dungeonClass: DungeonClass,
	val dead: Boolean,
	val slotIndex: Int,
	val inCore: Boolean = false,
	val lastDoorOpener: Boolean = false,
	val isSelf: Boolean = false,
)

object LeapMenuModule {
	const val ID = "leap_menu"
	const val CUSTOM_MENU = "custom_menu"
	const val RENDER_MODE = "render_mode"
	const val SORTING = "sorting"
	const val LEFT_CLICK_ONLY = "left_click_only"
	const val SCALE = "scale"
	const val TINT_DEAD = "tint_dead"
	const val HIGHLIGHT_CORE = "highlight_core"
	const val LAST_DOOR_OPENER = "last_door_opener"
	const val LEAP_KEYBINDS = "leap_keybinds"
	const val ANNOUNCE_LEAP = "announce_leap"
	const val HIDE_AFTER_LEAP = "hide_after_leap"
	const val HIDE_TIME = "hide_time"

	const val MODE_GRID = 0
	const val MODE_WHEEL = 1

	const val SORT_CLASS = 0
	const val SORT_NAME = 1
	const val SORT_ODIN = 2
	const val SORT_NONE = 3

	fun build() = GenericModule(
		id = ID,
		name = "Leap Menu",
		description = "Custom Spirit Leap menu, keybinds 1-4, leap announcements, and hide players.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(CUSTOM_MENU, "Custom Leap Menu", true),
			SettingSpec.Dropdown(RENDER_MODE, "Layout", listOf("Default", "Wheel"), MODE_GRID),
			SettingSpec.Dropdown(SORTING, "Sort Order", listOf("A-Z Class", "A-Z Name", "Odin Order", "No Sorting"), SORT_CLASS),
			SettingSpec.Toggle(LEFT_CLICK_ONLY, "Left Click Only", false),
			SettingSpec.Slider(SCALE, "Menu Scale", 40.0, 150.0, 5.0, 80.0, "%"),
			SettingSpec.Toggle(TINT_DEAD, "Tint Dead Players", true),
			SettingSpec.Toggle(HIGHLIGHT_CORE, "Highlight Players in Core", true),
			SettingSpec.Toggle(LAST_DOOR_OPENER, "Highlight Last Door Opener", false),
			SettingSpec.Toggle(LEAP_KEYBINDS, "Number Keybinds (1-4)", true),
			SettingSpec.Toggle(ANNOUNCE_LEAP, "Announce Leap", true),
			SettingSpec.Toggle(HIDE_AFTER_LEAP, "Hide Players After Leap", false),
			SettingSpec.Slider(HIDE_TIME, "Hide Duration", 0.5, 5.0, 0.1, 3.5, "s"),
		),
	)
}

object LeapMenuLogic {
	private val TELEPORT_REGEX = Regex("""^You have teleported to (\w{1,16})!$""")
	private val PLAYER_HEAD_REGEX = Regex("""(?:\[.+?]\s+)?(\w{1,16})""")
	private val DOOR_OPEN_REGEX = Regex("""^(?:\[.+?]\s+)?(\w{1,16}) opened a WITHER door!$""")

	const val WHEEL_SLOTS = 5
	const val WHEEL_DEAD_ZONE = 5.0f
	const val WHEEL_SEGMENT_ANGLE = PI * 2.0 / WHEEL_SLOTS

	private const val BOX_BG = 0x212121
	private const val BOX_BG_HOVER = 0x434343
	private const val DOOR_OPENER_BG = 0x878787
	private const val DOOR_OPENER_BG_HOVER = 0xFFFFFF
	private const val IN_CORE_BG = 0x007800

	private val ODIN_ORDER = mapOf(
		DungeonClass.ARCHER to listOf(DungeonClass.MAGE, DungeonClass.BERSERK, DungeonClass.HEALER, DungeonClass.TANK),
		DungeonClass.BERSERK to listOf(DungeonClass.ARCHER, DungeonClass.MAGE, DungeonClass.HEALER, DungeonClass.TANK),
		DungeonClass.MAGE to listOf(DungeonClass.ARCHER, DungeonClass.BERSERK, DungeonClass.HEALER, DungeonClass.TANK),
		DungeonClass.HEALER to listOf(DungeonClass.ARCHER, DungeonClass.BERSERK, DungeonClass.MAGE, DungeonClass.TANK),
		DungeonClass.TANK to listOf(DungeonClass.ARCHER, DungeonClass.BERSERK, DungeonClass.HEALER, DungeonClass.MAGE),
	)

	fun isLeapTitle(rawTitle: String?): Boolean {
		if (rawTitle.isNullOrBlank()) return false
		val clean = DungeonRunState.stripFormatting(rawTitle).lowercase()
		return clean.contains("spirit leap") || clean.contains("teleport to player")
	}

	fun parseHeadPlayerName(rawName: String): String? =
		PLAYER_HEAD_REGEX.find(DungeonRunState.stripFormatting(rawName))?.groupValues?.get(1)

	fun parseTeleportedPlayer(rawMessage: String): String? =
		TELEPORT_REGEX.matchEntire(DungeonRunState.stripFormatting(rawMessage))?.groupValues?.get(1)

	fun parseDoorOpener(rawMessage: String): String? =
		DOOR_OPEN_REGEX.matchEntire(DungeonRunState.stripFormatting(rawMessage))?.groupValues?.get(1)

	fun isInF7Core(x: Double, y: Double, z: Double): Boolean =
		x in 42.0..68.0 && y in 106.0..155.0 && z in 54.0..119.0

	fun noammClassRgb(dungeonClass: DungeonClass): Int = when (dungeonClass) {
		DungeonClass.ARCHER -> 0xAA0000
		DungeonClass.BERSERK -> 0xFFAA00
		DungeonClass.HEALER -> 0xAA00AA
		DungeonClass.MAGE -> 0x00AAAA
		DungeonClass.TANK -> 0x00AA00
		DungeonClass.UNKNOWN -> 0xAAAAAA
	}

	fun classDisplayName(dungeonClass: DungeonClass): String = when (dungeonClass) {
		DungeonClass.ARCHER -> "Archer"
		DungeonClass.BERSERK -> "Berserk"
		DungeonClass.HEALER -> "Healer"
		DungeonClass.MAGE -> "Mage"
		DungeonClass.TANK -> "Tank"
		DungeonClass.UNKNOWN -> "Empty"
	}

	fun menuScaleFactor(percent: Double): Float =
		(percent.toFloat() / 100f).coerceIn(0.4f, 1.5f)

	fun hoveredQuadrant(mouseX: Double, mouseY: Double, screenWidth: Int, screenHeight: Int): Int? {
		val cx = screenWidth / 2.0
		val cy = screenHeight / 2.0
		return when {
			mouseX < cx && mouseY < cy -> 0
			mouseX > cx && mouseY < cy -> 1
			mouseX < cx && mouseY > cy -> 2
			mouseX > cx && mouseY > cy -> 3
			else -> null
		}
	}

	fun hoveredWheelSlot(dx: Float, dy: Float): Int? {
		if (hypot(dx, dy) <= WHEEL_DEAD_ZONE) return null
		val raw = floor((atan2(dy.toDouble(), dx.toDouble()) + PI / 2.0 + WHEEL_SEGMENT_ANGLE / 2.0) / WHEEL_SEGMENT_ANGLE).toInt()
		return Math.floorMod(raw, WHEEL_SLOTS)
	}

	fun cardBgRgb(
		teammate: LeapTeammate,
		hovered: Boolean,
		showDoorOpener: Boolean,
		tintDead: Boolean,
		highlightCore: Boolean,
	): Int = when {
		showDoorOpener && teammate.lastDoorOpener -> if (hovered) DOOR_OPENER_BG_HOVER else DOOR_OPENER_BG
		tintDead && teammate.dead -> {
			val tinted = lerpRgb(BOX_BG, 0xFF0000, 0.2f)
			if (hovered) brighterRgb(tinted) else tinted
		}
		highlightCore && teammate.inCore -> IN_CORE_BG
		else -> if (hovered) BOX_BG_HOVER else BOX_BG
	}

	fun lerpRgb(a: Int, b: Int, t: Float): Int {
		val ar = (a shr 16) and 0xFF
		val ag = (a shr 8) and 0xFF
		val ab = a and 0xFF
		val br = (b shr 16) and 0xFF
		val bg = (b shr 8) and 0xFF
		val bb = b and 0xFF
		val r = (ar + (br - ar) * t).roundToInt().coerceIn(0, 255)
		val g = (ag + (bg - ag) * t).roundToInt().coerceIn(0, 255)
		val bl = (ab + (bb - ab) * t).roundToInt().coerceIn(0, 255)
		return (r shl 16) or (g shl 8) or bl
	}

	fun brighterRgb(rgb: Int): Int {
		var r = (rgb shr 16) and 0xFF
		var g = (rgb shr 8) and 0xFF
		var b = rgb and 0xFF
		val i = (1.0 / (1.0 - 0.7)).toInt()
		if (r == 0 && g == 0 && b == 0) return (i shl 16) or (i shl 8) or i
		if (r in 1 until i) r = i
		if (g in 1 until i) g = i
		if (b in 1 until i) b = i
		val nr = (r / 0.7).toInt().coerceAtMost(255)
		val ng = (g / 0.7).toInt().coerceAtMost(255)
		val nb = (b / 0.7).toInt().coerceAtMost(255)
		return (nr shl 16) or (ng shl 8) or nb
	}

	fun darkerRgb(rgb: Int): Int {
		val r = (((rgb shr 16) and 0xFF) * 0.7).toInt().coerceAtLeast(0)
		val g = (((rgb shr 8) and 0xFF) * 0.7).toInt().coerceAtLeast(0)
		val b = ((rgb and 0xFF) * 0.7).toInt().coerceAtLeast(0)
		return (r shl 16) or (g shl 8) or b
	}

	fun sortTeammates(
		teammates: List<LeapTeammate>,
		mode: Int,
		selfClass: DungeonClass,
	): List<LeapTeammate> = when (mode) {
		LeapMenuModule.SORT_CLASS -> teammates.sortedWith(compareBy({ classSortOrdinal(it.dungeonClass) }, { it.name.lowercase() }))
		LeapMenuModule.SORT_NAME -> teammates.sortedBy { it.name.lowercase() }
		LeapMenuModule.SORT_ODIN -> {
			val order = ODIN_ORDER[selfClass] ?: return teammates
			val quadrants = arrayOfNulls<LeapTeammate>(4)
			val overflow = mutableListOf<LeapTeammate>()
			for (tm in teammates) {
				val idx = order.indexOf(tm.dungeonClass)
				if (idx in 0 until 4 && quadrants[idx] == null) {
					quadrants[idx] = tm
				} else {
					overflow.add(tm)
				}
			}
			for (i in quadrants.indices) {
				if (quadrants[i] == null && overflow.isNotEmpty()) {
					quadrants[i] = overflow.removeFirst()
				}
			}
			quadrants.filterNotNull() + overflow
		}
		else -> teammates
	}

	fun buildWheelSlots(
		allPlayers: List<LeapTeammate>,
		mode: Int,
		selfClass: DungeonClass,
	): Array<LeapTeammate?> {
		val slots = arrayOfNulls<LeapTeammate>(WHEEL_SLOTS)
		if (mode != LeapMenuModule.SORT_CLASS && mode != LeapMenuModule.SORT_ODIN) {
			sortTeammates(allPlayers, mode, selfClass).take(WHEEL_SLOTS).forEachIndexed { idx, player ->
				slots[idx] = player
			}
			return slots
		}
		val leftovers = mutableListOf<LeapTeammate>()
		for (player in allPlayers.sortedBy { it.name.lowercase() }) {
			val idx = classSortOrdinal(player.dungeonClass)
			if (idx in 0 until WHEEL_SLOTS && slots[idx] == null) {
				slots[idx] = player
			} else {
				leftovers.add(player)
			}
		}
		for (player in leftovers) {
			val free = slots.indexOfFirst { it == null }
			if (free < 0) break
			slots[free] = player
		}
		return slots
	}

	private fun classSortOrdinal(dungeonClass: DungeonClass): Int = when (dungeonClass) {
		DungeonClass.ARCHER -> 0
		DungeonClass.BERSERK -> 1
		DungeonClass.HEALER -> 2
		DungeonClass.MAGE -> 3
		DungeonClass.TANK -> 4
		DungeonClass.UNKNOWN -> 5
	}
}
