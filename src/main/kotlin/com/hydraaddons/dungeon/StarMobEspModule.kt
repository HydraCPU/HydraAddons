package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.general.EspAppearance
import kotlin.math.roundToInt
import kotlin.math.sqrt

object StarMobEspModule {
	const val ID = "star_mob_esp"
	const val STARRED_MOBS = "starred_mobs"
	const val FEL_MOBS = "fel_mobs"
	const val BATS = "bats"
	const val HIDDEN_MOBS = "hidden_mobs"
	const val HIDDEN_FELS = "hidden_fels"
	const val HIDDEN_SA = "hidden_sa"
	const val HIDDEN_STEALTHY = "hidden_stealthy"
	const val RENDER_MODE = "render_mode"
	const val OPACITY = "opacity"
	const val STARRED_COLOR = "starred_color"
	const val FEL_COLOR = "fel_color"
	const val BAT_COLOR = "bat_color"

	const val MODE_OUTLINE = 0
	const val MODE_FILL = 1
	const val MODE_FILLED_OUTLINE = 2

	const val DEFAULT_STARRED_COLOR = 0xFFFFFF
	const val DEFAULT_FEL_COLOR = 0xFF33FF
	const val DEFAULT_BAT_COLOR = 0x55FF55

	private const val STROKE_WIDTH = 2.0f

	fun build() = GenericModule(
		id = ID,
		name = "Star Mob ESP",
		description = "Highlight starred dungeon mobs, bats, and reveal hidden mobs.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(STARRED_MOBS, "Starred Mobs", true),
			SettingSpec.Toggle(FEL_MOBS, "Fel Mobs", true),
			SettingSpec.Toggle(BATS, "Bats", true),
			SettingSpec.Toggle(HIDDEN_MOBS, "Hidden Mobs", true),
			SettingSpec.Toggle(HIDDEN_FELS, "Reveal Fels", true),
			SettingSpec.Toggle(HIDDEN_SA, "Reveal Shadow Assassins", true),
			SettingSpec.Toggle(HIDDEN_STEALTHY, "Reveal Stealthy Mobs", true),
			SettingSpec.Dropdown(RENDER_MODE, "Render Mode", listOf("Outline", "Fill", "Filled Outline"), MODE_FILLED_OUTLINE),
			SettingSpec.Slider(OPACITY, "Fill Opacity", 0.0, 100.0, 1.0, 25.0, "%"),
			SettingSpec.Color(STARRED_COLOR, "Starred Color", DEFAULT_STARRED_COLOR),
			SettingSpec.Color(FEL_COLOR, "Fel Color", DEFAULT_FEL_COLOR),
			SettingSpec.Color(BAT_COLOR, "Bat Color", DEFAULT_BAT_COLOR),
		),
	)

	fun appearance(state: ModuleState, rgb: Int): EspAppearance? {
		val mode = state.int(RENDER_MODE)
		val filled = mode == MODE_FILL || mode == MODE_FILLED_OUTLINE
		val outline = mode == MODE_OUTLINE || mode == MODE_FILLED_OUTLINE
		val target = state.number(OPACITY).coerceIn(0.0, 100.0) / 100.0
		val perFace = if (filled && target > 0.0) 1.0 - sqrt(1.0 - target) else 0.0
		val alpha = (perFace * 255.0).roundToInt().coerceIn(0, 255)
		val hasFill = filled && alpha > 0
		if (!outline && !hasFill) return null
		val cleanRgb = rgb and 0xFFFFFF
		val strokeColor = if (outline) (0xFF shl 24) or cleanRgb else 0
		val fillColor = if (hasFill) (alpha shl 24) or cleanRgb else 0
		return EspAppearance(strokeColor, STROKE_WIDTH, fillColor)
	}
}

object StarMobEspLogic {
	private val WATCHER_MOBS = setOf(
		"Revoker", "Psycho", "Reaper", "Cannibal", "Mute", "Ooze", "Putrid", "Freak",
		"Leech", "Tear", "Parasite", "Flamer", "Skull", "Mr. Dead", "Vader", "Frost",
		"Walker", "Wandering Soul", "Bonzo", "Scarf", "Livid",
	)

	fun isStarredNametag(rawName: String): Boolean {
		val stripped = DungeonRunState.stripFormatting(rawName)
		return stripped.contains('\u272F') && stripped.contains('\u2764')
	}

	fun entityIdOffset(rawName: String): Int =
		if (DungeonRunState.stripFormatting(rawName).contains("withermancer", ignoreCase = true)) 3 else 1

	fun isDungeonBat(maxHealth: Float): Boolean = maxHealth >= 100f

	fun shouldRevealFel(customName: String?): Boolean =
		customName != null && DungeonRunState.stripFormatting(customName) == "Dinnerbone"

	fun shouldRevealShadowAssassin(playerName: String?): Boolean =
		playerName != null && DungeonRunState.stripFormatting(playerName).contains("Shadow Assassin")

	fun shouldRevealStealthyPlayer(playerName: String?): Boolean =
		playerName != null && DungeonRunState.stripFormatting(playerName) in WATCHER_MOBS

	fun shouldRevealGiant(hasBoots: Boolean): Boolean = hasBoots

	fun isValidBodyOffset(dx: Double, dy: Double, dz: Double, bodyMaxY: Double, standY: Double): Boolean =
		dx * dx + dz * dz <= 1.0 && dy <= 0.5 && dy >= -3.5 && kotlin.math.abs(bodyMaxY - standY) < 2.0
}
