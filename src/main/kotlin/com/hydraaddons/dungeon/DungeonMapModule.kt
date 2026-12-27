package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.SettingSpec

object DungeonMapModule {
	const val ID = "dungeon_map"
	const val POSITION = "position"
	const val CHEAT = "cheat"
	const val STYLE = "style"
	const val MAP_SCALE = "map_scale"
	const val BACKGROUND = "background"
	const val BG_OPACITY = "bg_opacity"
	const val SHOW_SCORE = "show_score"
	const val CHECKMARKS = "checkmarks"
	const val ROOM_NAMES = "room_names"
	const val ROOM_SECRETS = "room_secrets"
	const val PLAYER_NAMES = "player_names"
	const val DARKEN_UNOPENED = "darken_unopened"
	const val CURRENT_ROOM = "current_room"
	const val WITHER_GLOW = "wither_glow"
	const val HIDE_IN_BOSS = "hide_in_boss"
	const val PAUL_EZPZ = "paul_ezpz"
	const val BORDER_COLOR = "border_color"
	const val PREVIEW = "preview"

	fun build() = GenericModule(
		id = ID,
		name = "Dungeon Map",
		description = "Catacombs map overlay with score and cheat scan.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Position(POSITION, "Edit HUD Position", HudPosition(1222, 232)),
			SettingSpec.Toggle(CHEAT, "Cheat Mode", true),
			SettingSpec.Dropdown(STYLE, "Design Style", listOf("Clean", "Hydra Glass", "Tactical"), 0),
			SettingSpec.Slider(MAP_SCALE, "Map Scale", 0.5, 2.0, 0.05, 1.2, "x"),
			SettingSpec.Toggle(BACKGROUND, "Background", true),
			SettingSpec.Slider(BG_OPACITY, "Background Opacity", 0.0, 100.0, 5.0, 80.0, "%"),
			SettingSpec.Toggle(SHOW_SCORE, "Score Info", true),
			SettingSpec.Dropdown(CHECKMARKS, "Checkmarks", listOf("Text Color", "Modern", "Classic", "Off"), 0),
			SettingSpec.Dropdown(ROOM_NAMES, "Room Names", listOf("All", "Special", "Off"), 0),
			SettingSpec.Toggle(ROOM_SECRETS, "Room Secrets", true),
			SettingSpec.Dropdown(PLAYER_NAMES, "Player Names", listOf("Teammates", "All", "Off"), 0),
			SettingSpec.Slider(DARKEN_UNOPENED, "Darken Unopened", 0.0, 80.0, 5.0, 50.0, "%"),
			SettingSpec.Toggle(CURRENT_ROOM, "Highlight Current Room", true),
			SettingSpec.Toggle(WITHER_GLOW, "Highlight Wither Doors", true),
			SettingSpec.Toggle(HIDE_IN_BOSS, "Hide in Boss", false),
			SettingSpec.Toggle(PAUL_EZPZ, "Paul EZPZ (+10)", false),
			SettingSpec.Color(BORDER_COLOR, "Accent Color", 0x7C5CFF),
			SettingSpec.Toggle(PREVIEW, "Show Preview", false),
		),
	)
}
