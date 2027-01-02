package com.hydraaddons.dungeon.f7

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.hydraaddons.dungeon.DungeonClass
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.ModuleState

data class F7Box(
	val minX: Double,
	val minY: Double,
	val minZ: Double,
	val maxX: Double,
	val maxY: Double,
	val maxZ: Double,
) {
	fun contains(x: Double, y: Double, z: Double): Boolean =
		x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ

	fun containsXz(x: Double, z: Double): Boolean =
		x >= minX && x <= maxX && z >= minZ && z <= maxZ

	companion object {
		fun of(x1: Double, y1: Double, z1: Double, x2: Double, y2: Double, z2: Double): F7Box =
			F7Box(minOf(x1, x2), minOf(y1, y2), minOf(z1, z2), maxOf(x1, x2), maxOf(y1, y2), maxOf(z1, z2))
	}
}

object F7PhaseLogic {
	private val BOSS_ROOM_BOX = F7Box.of(-8.0, 0.0, -8.0, 134.0, 254.0, 147.0)
	private val P3_SECTIONS = arrayOf(
		F7Box.of(90.0, 105.0, 32.0, 111.0, 158.0, 123.0),
		F7Box.of(16.0, 105.0, 122.0, 111.0, 158.0, 143.0),
		F7Box.of(-3.0, 106.0, 48.0, 19.0, 158.0, 142.0),
		F7Box.of(-3.0, 106.0, 30.0, 91.0, 158.0, 50.0),
	)

	fun isInF7BossRoom(floorNumber: Int?, x: Double, y: Double, z: Double): Boolean =
		floorNumber == 7 && BOSS_ROOM_BOX.contains(x, y, z)

	fun phaseFor(floorNumber: Int?, inBoss: Boolean, y: Double): Int? {
		if (floorNumber != 7 || !inBoss) return null
		return when {
			y > 210.0 -> 1
			y > 155.0 -> 2
			y > 100.0 -> 3
			y > 45.0 -> 4
			else -> 5
		}
	}

	fun p3Section(phase: Int?, x: Double, y: Double, z: Double): Int? {
		if (phase != 3) return null
		for (i in P3_SECTIONS.indices) {
			if (P3_SECTIONS[i].contains(x, y, z)) return i + 1
		}
		return null
	}

	fun colorCodeByPercent(current: Int, max: Int, reverse: Boolean = false): String {
		val safeMax = max.toFloat().coerceAtLeast(1f)
		val clamped = current.toFloat().coerceIn(0f, safeMax)
		val percentage = (clamped / safeMax) * 100f
		return when {
			percentage > 75f -> if (reverse) "§c" else "§a"
			percentage > 50f -> if (reverse) "§6" else "§e"
			percentage > 25f -> if (reverse) "§e" else "§6"
			else -> if (reverse) "§a" else "§c"
		}
	}

	fun classColorCode(cls: DungeonClass): String = when (cls) {
		DungeonClass.HEALER -> "§d"
		DungeonClass.MAGE -> "§b"
		DungeonClass.BERSERK -> "§c"
		DungeonClass.ARCHER -> "§6"
		DungeonClass.TANK -> "§2"
		DungeonClass.UNKNOWN -> "§7"
	}

	fun classRgb(cls: DungeonClass): Int = when (cls) {
		DungeonClass.HEALER -> 0xFF55FF
		DungeonClass.MAGE -> 0x55FFFF
		DungeonClass.BERSERK -> 0xFF5555
		DungeonClass.ARCHER -> 0xFFAA00
		DungeonClass.TANK -> 0x00AA00
		DungeonClass.UNKNOWN -> 0xFFFFFF
	}
}

enum class M7RelicKind(
	val formalName: String,
	val dungeonClass: DungeonClass,
	val cauldronX: Int,
	val cauldronY: Int,
	val cauldronZ: Int,
	val checkX: Int,
	val checkZ: Int,
	val colorRgb: Int,
	val colorCode: String,
) {
	RED("Corrupted Red Relic", DungeonClass.ARCHER, 51, 7, 42, 52, 43, 0xFF5555, "§c"),
	ORANGE("Corrupted Orange Relic", DungeonClass.BERSERK, 57, 7, 42, 58, 43, 0xFFAA00, "§6"),
	GREEN("Corrupted Green Relic", DungeonClass.TANK, 49, 7, 44, 50, 45, 0x55FF55, "§a"),
	BLUE("Corrupted Blue Relic", DungeonClass.MAGE, 59, 7, 44, 60, 45, 0x55FFFF, "§b"),
	PURPLE("Corrupted Purple Relic", DungeonClass.HEALER, 54, 7, 41, 55, 42, 0xAA00AA, "§5");

	val coloredName: String
		get() = "$colorCode${name.lowercase().replaceFirstChar { it.uppercase() }}"

	companion object {
		fun fromName(raw: String?): M7RelicKind? {
			if (raw.isNullOrBlank()) return null
			val clean = com.hydraaddons.dungeon.DungeonRunState.stripFormatting(raw).trim()
			return entries.firstOrNull { it.formalName.equals(clean, ignoreCase = true) }
		}
	}
}

object F7HudPanelHelper {
	fun buildEditorStub(id: String, state: ModuleState, posSettingId: String, previewLines: List<String>): HudPanel {
		val position = state.value(posSettingId) as HudPosition
		val lines = JsonArray().apply {
			for (line in previewLines) add(line)
		}
		val json = JsonObject().apply {
			addProperty("id", id)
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
