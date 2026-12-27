package com.hydraaddons.dungeon

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.general.EspAppearance
import kotlin.math.roundToInt
import kotlin.math.sqrt

object SecretsModule {
	const val ID = "dungeon_secrets"
	const val POSITION = "position"
	const val CLICKED_HIGHLIGHT = "clicked_highlight"
	const val DISPLAY_TIME = "display_time"
	const val HIGHLIGHT_COLOR = "highlight_color"
	const val RENDER_MODE = "render_mode"
	const val THROUGH_WALLS = "through_walls"
	const val SECRET_SOUND = "secret_sound"
	const val SECRET_HUD = "secret_hud"
	const val LEVER_HITBOX = "lever_hitbox"
	const val LEVER_SIZE = "lever_size"
	const val BUTTON_HITBOX = "button_hitbox"
	const val BUTTON_SIZE = "button_size"
	const val SKULL_HITBOX = "skull_hitbox"
	const val MUSHROOM_HITBOX = "mushroom_hitbox"

	const val MODE_OUTLINE = 0
	const val MODE_FILL = 1
	const val MODE_FILLED_OUTLINE = 2

	fun build() = GenericModule(
		id = ID,
		name = "Secrets",
		description = "Secret click highlights, sound, HUD counter, and expanded secret hitboxes.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Position(POSITION, "Edit Secret HUD Position", HudPosition(5000, 6200)),
			SettingSpec.Toggle(CLICKED_HIGHLIGHT, "Highlight Clicked Secret", true),
			SettingSpec.Slider(DISPLAY_TIME, "Highlight Time", 0.5, 5.0, 0.1, 2.0, "s"),
			SettingSpec.Color(HIGHLIGHT_COLOR, "Highlight Color", 0x55FF55),
			SettingSpec.Dropdown(RENDER_MODE, "Render Mode", listOf("Outline", "Fill", "Filled Outline"), MODE_FILLED_OUTLINE),
			SettingSpec.Toggle(THROUGH_WALLS, "See Through Walls", true),
			SettingSpec.Toggle(SECRET_SOUND, "Secret Sound", true),
			SettingSpec.Toggle(SECRET_HUD, "Secret HUD", true),
			SettingSpec.Toggle(LEVER_HITBOX, "Lever Full Hitbox", false),
			SettingSpec.Slider(LEVER_SIZE, "Lever Size", 0.5, 1.0, 0.05, 1.0),
			SettingSpec.Toggle(BUTTON_HITBOX, "Button Full Hitbox", false),
			SettingSpec.Slider(BUTTON_SIZE, "Button Size", 0.4, 1.0, 0.05, 1.0),
			SettingSpec.Toggle(SKULL_HITBOX, "Skull Full Hitbox", false),
			SettingSpec.Toggle(MUSHROOM_HITBOX, "Mushroom Full Hitbox", false),
		),
	)

	fun appearance(state: ModuleState): EspAppearance? {
		val mode = state.int(RENDER_MODE)
		val outline = mode == MODE_OUTLINE || mode == MODE_FILLED_OUTLINE
		val filled = mode == MODE_FILL || mode == MODE_FILLED_OUTLINE
		val perFace = if (filled) 1.0 - sqrt(1.0 - 0.30) else 0.0
		val alpha = (perFace * 255.0).roundToInt().coerceIn(0, 255)
		val rgb = state.int(HIGHLIGHT_COLOR) and 0xFFFFFF
		val stroke = if (outline) (0xFF shl 24) or rgb else 0
		val fill = if (filled && alpha > 0) (alpha shl 24) or rgb else 0
		if (!outline && fill == 0) return null
		return EspAppearance(stroke, 2.0f, fill)
	}
}

object SecretsLogic {
	private val F7_BLACKLISTED_LEVERS = setOf(
		Triple(61, 136, 142), Triple(60, 136, 142),
		Triple(59, 136, 142), Triple(62, 135, 142),
		Triple(61, 135, 142), Triple(59, 135, 142),
		Triple(58, 135, 142), Triple(62, 134, 142),
		Triple(61, 134, 142), Triple(59, 134, 142),
		Triple(58, 134, 142), Triple(61, 133, 142),
		Triple(60, 133, 142), Triple(59, 133, 142),
	)

	fun colorCodeByPercent(current: Int, max: Int): String {
		if (max <= 0) return "§7"
		val pct = current.toDouble() / max.toDouble()
		return when {
			pct >= 1.0 -> "§a"
			pct >= 0.5 -> "§e"
			else -> "§c"
		}
	}

	fun isBlacklistedF7Lever(x: Int, y: Int, z: Int, floorNumber: Int): Boolean =
		floorNumber == 7 && Triple(x, y, z) in F7_BLACKLISTED_LEVERS
}

object SecretsHudPanel {
	fun buildEditorStub(state: ModuleState): HudPanel {
		val position = state.value(SecretsModule.POSITION) as HudPosition
		val lines = JsonArray().apply { add("Secrets: 3/7") }
		val json = JsonObject().apply {
			addProperty("id", SecretsModule.ID)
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
