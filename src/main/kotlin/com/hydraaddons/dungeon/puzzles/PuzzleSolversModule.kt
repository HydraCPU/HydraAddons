package com.hydraaddons.dungeon.puzzles

import com.hydraaddons.dungeon.DungeonSection
import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec

object PuzzleSolversModule {
	const val ID = "puzzle_solvers"
	const val BLAZE = "blaze"
	const val BLAZE_COUNT = "blaze_count"
	const val BOULDER = "boulder"
	const val BOULDER_SHOW_ALL = "boulder_show_all"
	const val CREEPER_BEAMS = "creeper_beams"
	const val CREEPER_LINES = "creeper_lines"
	const val ICE_FILL = "ice_fill"
	const val ICE_PATH = "ice_path"
	const val QUIZ = "quiz"
	const val QUIZ_BLOCK_WRONG = "quiz_block_wrong"
	const val QUIZ_ANSWER_COLOR = "quiz_answer_color"
	const val TELEPORT_MAZE = "teleport_maze"
	const val TP_MAZE_TRACER = "tp_maze_tracer"
	const val THREE_WEIRDOS = "three_weirdos"
	const val WEIRDOS_HIDE_WRONG = "weirdos_hide_wrong"
	const val TIC_TAC_TOE = "tic_tac_toe"
	const val TTT_PREVENT_MISSCLICK = "ttt_prevent_missclick"
	const val TTT_PREDICTION = "ttt_prediction"
	const val WATER_BOARD = "water_board"
	const val WATER_BOARD_FAST = "water_board_fast"

	const val DEFAULT_QUIZ_COLOR = 0x00FFFF

	fun build() = GenericModule(
		id = ID,
		name = "Puzzle Solvers",
		description = "Visual solvers for Catacombs puzzles.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(BLAZE, "Blaze", true),
			SettingSpec.Slider(BLAZE_COUNT, "Blaze Count", 1.0, 10.0, 1.0, 3.0),
			SettingSpec.Toggle(BOULDER, "Boulder", true),
			SettingSpec.Toggle(BOULDER_SHOW_ALL, "Boulder Show All", false),
			SettingSpec.Toggle(CREEPER_BEAMS, "Creeper Beams", true),
			SettingSpec.Toggle(CREEPER_LINES, "Creeper Lines", true),
			SettingSpec.Toggle(ICE_FILL, "Ice Fill", true),
			SettingSpec.Toggle(ICE_PATH, "Ice Path", true),
			SettingSpec.Toggle(QUIZ, "Quiz", true),
			SettingSpec.Toggle(QUIZ_BLOCK_WRONG, "Quiz Block Wrong", true),
			SettingSpec.Color(QUIZ_ANSWER_COLOR, "Quiz Answer Color", DEFAULT_QUIZ_COLOR),
			SettingSpec.Toggle(TELEPORT_MAZE, "Teleport Maze", true),
			SettingSpec.Toggle(TP_MAZE_TRACER, "TP Maze Tracer", true),
			SettingSpec.Toggle(THREE_WEIRDOS, "Three Weirdos", true),
			SettingSpec.Toggle(WEIRDOS_HIDE_WRONG, "Weirdos Hide Wrong", true),
			SettingSpec.Toggle(TIC_TAC_TOE, "Tic Tac Toe", true),
			SettingSpec.Toggle(TTT_PREVENT_MISSCLICK, "TTT Block Missclick", true),
			SettingSpec.Toggle(TTT_PREDICTION, "TTT Prediction", true),
			SettingSpec.Toggle(WATER_BOARD, "Water Board", true),
			SettingSpec.Toggle(WATER_BOARD_FAST, "Water Board Fast", false),
		),
	)
}
