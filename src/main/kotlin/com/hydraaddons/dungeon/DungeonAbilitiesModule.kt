package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket

object DungeonAbilitiesModule {
	const val ID = "dungeon_abilities"
	const val ABILITY_KEY = "ability_key"
	const val ULTIMATE_KEY = "ultimate_key"
	const val AUTO_ULT = "auto_ult"
	const val AUTO_ULT_DELAY = "auto_ult_delay"

	fun build() = GenericModule(
		id = ID,
		name = "Abilities Keybinds",
		description = "Bind Catacombs class ability and ultimate keys, with optional boss Auto Ult.",
		category = Category.DUNGEONS,
		section = DungeonSection.GENERAL.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Keybind(ABILITY_KEY, "Class Ability Key", 86),
			SettingSpec.Keybind(ULTIMATE_KEY, "Ultimate Key", 81),
			SettingSpec.Toggle(AUTO_ULT, "Auto Ultimate", false),
			SettingSpec.Slider(AUTO_ULT_DELAY, "Auto Ult Delay", 0.0, 100.0, 1.0, 0.0, "t"),
		),
	)
}

object DungeonAbilitiesLogic {
	fun dropAction(ultimate: Boolean): ServerboundPlayerActionPacket.Action =
		if (ultimate) {
			ServerboundPlayerActionPacket.Action.DROP_ITEM
		} else {
			ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS
		}

	fun shouldAutoUltimate(floor: DungeonFloor, dungeonClass: DungeonClass, rawMessage: String): Boolean {
		val message = DungeonRunState.stripFormatting(rawMessage)
		val baseFloor = floor.number
		return when (baseFloor) {
			5 -> message == "[BOSS] Livid: I respect you for making it to here, but I'll be your undoing." &&
				(dungeonClass == DungeonClass.HEALER || dungeonClass == DungeonClass.TANK)
			6 -> message == "[BOSS] Sadan: My giants! Unleashed!" && dungeonClass != DungeonClass.UNKNOWN
			7 -> when (message) {
				"⚠ Maxor is enraged! ⚠" -> dungeonClass == DungeonClass.HEALER
				"[BOSS] Goldor: You have done it, you destroyed the factory..." ->
					dungeonClass == DungeonClass.HEALER || dungeonClass == DungeonClass.TANK
				else -> false
			}
			else -> false
		}
	}
}
