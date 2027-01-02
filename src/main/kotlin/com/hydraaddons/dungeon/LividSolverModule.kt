package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import java.util.Locale

object LividSolverModule {
	const val ID = "livid_solver"
	const val SHOW_HP = "show_hp"
	const val TRACER = "tracer"
	const val HIDE_WRONG = "hide_wrong"
	const val INVULN_TIMER = "invuln_timer"
	const val ICE_SPRAY_TITLE = "ice_spray_title"
	const val ICE_SPRAY_SOUND = "ice_spray_sound"
	const val HIGHLIGHT_COLOR = "highlight_color"
	const val TRACER_COLOR = "tracer_color"
	const val LINE_WIDTH = 2.0f

	fun build() = GenericModule(
		id = ID,
		name = "Livid Solver",
		description = "Highlights the real F5/M5 Livid with tracer, HP, hide wrong clones, and invulnerability timer.",
		category = Category.DUNGEONS,
		section = DungeonSection.F5.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(SHOW_HP, "Show HP", true),
			SettingSpec.Toggle(TRACER, "Tracer", true),
			SettingSpec.Toggle(HIDE_WRONG, "Hide Wrong Livids", false),
			SettingSpec.Toggle(INVULN_TIMER, "Invulnerability Timer", true),
			SettingSpec.Toggle(ICE_SPRAY_TITLE, "Ice Spray Title", true),
			SettingSpec.Toggle(ICE_SPRAY_SOUND, "Ice Spray Sound", true),
			SettingSpec.Color(HIGHLIGHT_COLOR, "Highlight Color", 0x0082FF),
			SettingSpec.Color(TRACER_COLOR, "Tracer Color", 0x0082FF),
		),
	)
}

data class LividEspBounds(
	val minX: Double,
	val minY: Double,
	val minZ: Double,
	val maxX: Double,
	val maxY: Double,
	val maxZ: Double,
)

object LividSolverLogic {
	const val CEILING_X = 5
	const val CEILING_Y = 108
	const val CEILING_Z = 40
	const val INVULN_TICKS = 340

	private const val INTRO_MESSAGE =
		"[BOSS] Livid: Welcome, you've arrived right on time. I am Livid, the Master of Shadows."

	private val WOOL_TO_LIVID = mapOf(
		"green_wool" to "Frog Livid",
		"purple_wool" to "Purple Livid",
		"gray_wool" to "Doctor Livid",
		"blue_wool" to "Scream Livid",
		"lime_wool" to "Smile Livid",
		"red_wool" to "Hockey Livid",
		"magenta_wool" to "Crossed Livid",
		"yellow_wool" to "Arcade Livid",
		"white_wool" to "Vendetta Livid",
	)

	fun lividNameForWool(blockPath: String): String? = WOOL_TO_LIVID[blockPath.lowercase()]

	fun isIntroMessage(rawMessage: String): Boolean =
		DungeonRunState.stripFormatting(rawMessage).trim() == INTRO_MESSAGE

	fun formatHpText(hp: Float): String = BossbarHealthLogic.formatHealth(hp)

	fun hpColorRgb(hp: Float, maxHp: Float): Int {
		val ratio = if (maxHp > 0f) hp / maxHp else 1f
		return when {
			ratio > 0.66f -> 0x55FF55
			ratio > 0.33f -> 0xFFFF55
			else -> 0xFF5555
		}
	}

	fun invulnColorCode(remainingTicks: Int): String {
		val elapsed = (INVULN_TICKS - remainingTicks).coerceIn(0, INVULN_TICKS)
		val percentage = (elapsed.toFloat() / INVULN_TICKS.toFloat()) * 100f
		return when {
			percentage > 75f -> "§c"
			percentage > 50f -> "§6"
			percentage > 25f -> "§e"
			else -> "§a"
		}
	}

	fun formatInvulnText(remainingTicks: Int): String {
		val color = invulnColorCode(remainingTicks)
		val sec = String.format(Locale.US, "%.1f", remainingTicks / 20.0)
		return "§5Livid Invulnerability: $color${sec}s"
	}

	fun normalizeEspBounds(
		x: Double,
		y: Double,
		z: Double,
		rawMinX: Double,
		rawMinY: Double,
		rawMinZ: Double,
		rawMaxX: Double,
		rawMaxY: Double,
		rawMaxZ: Double,
		isSleeping: Boolean,
	): LividEspBounds {
		val widthX = rawMaxX - rawMinX
		val heightY = rawMaxY - rawMinY
		val widthZ = rawMaxZ - rawMinZ
		if (isSleeping || widthX < 0.45 || widthZ < 0.45 || heightY < 1.2) {
			return LividEspBounds(x - 0.35, y, z - 0.35, x + 0.35, y + 1.85, z + 0.35)
		}
		return LividEspBounds(rawMinX, rawMinY, rawMinZ, rawMaxX, rawMaxY, rawMaxZ)
	}
}

class LividInvulnTimer {
	var remainingTicks: Int = -1
		private set

	fun reset() {
		remainingTicks = -1
	}

	fun onChat(rawMessage: String) {
		if (LividSolverLogic.isIntroMessage(rawMessage)) {
			remainingTicks = LividSolverLogic.INVULN_TICKS
		}
	}

	fun onServerTick(): Boolean {
		if (remainingTicks <= 0) return false
		remainingTicks--
		if (remainingTicks == 0) {
			remainingTicks = -1
			return true
		}
		return false
	}

	fun remainingSeconds(): Double = if (remainingTicks > 0) remainingTicks / 20.0 else 0.0
}
