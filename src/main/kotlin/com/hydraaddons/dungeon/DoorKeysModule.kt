package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.general.EspAppearance

enum class DoorKeyKind {
	WITHER,
	BLOOD,
}

object DoorKeysModule {
	const val ID = "door_keys"
	const val KEY_ESP = "key_esp"
	const val KEY_TRACER = "key_tracer"
	const val WITHER = "wither"
	const val BLOOD = "blood"
	const val WITHER_COLOR = "wither_color"
	const val BLOOD_COLOR = "blood_color"

	const val DEFAULT_WITHER_COLOR = 0x101010
	const val DEFAULT_BLOOD_COLOR = 0xFF0000
	const val LINE_WIDTH = 2.0f

	fun build() = GenericModule(
		id = ID,
		name = "Door Keys",
		description = "Highlight and trace dropped Wither and Blood keys.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(KEY_ESP, "Key ESP", true),
			SettingSpec.Toggle(KEY_TRACER, "Key Tracer", true),
			SettingSpec.Toggle(WITHER, "Wither", true),
			SettingSpec.Toggle(BLOOD, "Blood", true),
			SettingSpec.Color(WITHER_COLOR, "Wither Color", DEFAULT_WITHER_COLOR),
			SettingSpec.Color(BLOOD_COLOR, "Blood Color", DEFAULT_BLOOD_COLOR),
		),
	)

	fun allowsKind(state: ModuleState, kind: DoorKeyKind): Boolean = when (kind) {
		DoorKeyKind.WITHER -> state.bool(WITHER)
		DoorKeyKind.BLOOD -> state.bool(BLOOD)
	}

	fun rgb(state: ModuleState, kind: DoorKeyKind): Int = when (kind) {
		DoorKeyKind.WITHER -> state.int(WITHER_COLOR)
		DoorKeyKind.BLOOD -> state.int(BLOOD_COLOR)
	} and 0xFFFFFF

	fun appearance(state: ModuleState, kind: DoorKeyKind): EspAppearance {
		val cleanRgb = rgb(state, kind)
		val stroke = (0xFF shl 24) or cleanRgb
		val fill = (0x4D shl 24) or cleanRgb
		return EspAppearance(stroke, LINE_WIDTH, fill)
	}

	fun tracerColor(state: ModuleState, kind: DoorKeyKind): Int = (0xFF shl 24) or rgb(state, kind)
}

object DoorKeysLogic {
	fun classifyNametag(rawName: String?): DoorKeyKind? {
		if (rawName.isNullOrEmpty()) return null
		return when (DungeonRunState.stripFormatting(rawName)) {
			"Wither Key" -> DoorKeyKind.WITHER
			"Blood Key" -> DoorKeyKind.BLOOD
			else -> null
		}
	}
}
