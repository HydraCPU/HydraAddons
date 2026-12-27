package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import java.util.Locale
import kotlin.math.roundToInt

object BossbarHealthModule {
	const val ID = "bossbar_health"
	const val WATCHER = "watcher"
	const val THORN = "thorn"
	const val WITHERS = "withers"
	const val HIDE_BAR = "hide_bar"

	fun build() = GenericModule(
		id = ID,
		name = "Bossbar Health",
		description = "Appends exact HP or remaining hits to Catacombs boss bars and optionally hides the bar.",
		category = Category.DUNGEONS,
		section = DungeonSection.GENERAL.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(WATCHER, "The Watcher", true),
			SettingSpec.Toggle(THORN, "Thorn Hits", true),
			SettingSpec.Toggle(WITHERS, "F7/M7 Withers", true),
			SettingSpec.Toggle(HIDE_BAR, "Hide Boss Bar Texture", false),
		),
	)
}

object BossbarHealthLogic {
	fun maxHealth(
		cleanName: String,
		floorNumber: Int,
		isMaster: Boolean,
		watcher: Boolean,
		thorn: Boolean,
		withers: Boolean,
	): Float? {
		val name = DungeonRunState.stripFormatting(cleanName).trim()
		return when {
			watcher && name.contains("The Watcher", ignoreCase = true) -> when {
				floorNumber >= 6 -> 15f
				floorNumber >= 4 -> 12f
				floorNumber >= 1 -> 10f
				else -> 15f
			}
			thorn && name.contains("Thorn", ignoreCase = true) -> if (isMaster) 6f else 4f
			withers && name.contains("Maxor", ignoreCase = true) -> if (isMaster) 800_000_000f else 100_000_000f
			withers && name.contains("Storm", ignoreCase = true) -> if (isMaster) 1_000_000_000f else 400_000_000f
			withers && name.contains("Goldor", ignoreCase = true) -> if (isMaster) 1_200_000_000f else 750_000_000f
			withers && name.contains("Necron", ignoreCase = true) -> if (isMaster) 1_400_000_000f else 1_000_000_000f
			else -> null
		}
	}

	fun formatHealth(hp: Float): String {
		val clamped = hp.coerceAtLeast(0f)
		return when {
			clamped >= 1_000_000_000f -> formatScaled(clamped / 1_000_000_000f, "B")
			clamped >= 1_000_000f -> formatScaled(clamped / 1_000_000f, "M")
			clamped >= 1_000f -> formatScaled(clamped / 1_000f, "K")
			else -> clamped.roundToInt().toString()
		}
	}

	private fun formatScaled(value: Float, suffix: String): String {
		val rounded1 = (value * 10f).roundToInt() / 10f
		return if (rounded1 == rounded1.toInt().toFloat()) {
			"${rounded1.toInt()}$suffix"
		} else {
			String.format(Locale.ROOT, "%.1f%s", rounded1, suffix)
		}
	}
}
