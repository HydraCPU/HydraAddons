package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.general.EspAppearance
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class EtherwarpWaypoint(
	val relativePos: GridVec,
	val label: String = "",
)

object DungeonWaypointsModule {
	const val ID = "dungeon_waypoints"
	const val SECRETS = "secrets"
	const val ETHERWARP = "etherwarp"
	const val SHOW_CHEST = "show_chest"
	const val SHOW_PUZZLE_CHESTS = "show_puzzle_chests"
	const val SHOW_ESSENCE = "show_essence"
	const val SHOW_LEVER = "show_lever"
	const val SHOW_ITEM = "show_item"
	const val SHOW_BAT = "show_bat"
	const val RENDER_MODE = "render_mode"
	const val OPACITY = "opacity"
	const val SHOW_LABELS = "show_labels"
	const val HIDE_COMPLETED = "hide_completed"
	const val CHEST_COLOR = "chest_color"
	const val ESSENCE_COLOR = "essence_color"
	const val REDSTONE_COLOR = "redstone_color"
	const val LEVER_COLOR = "lever_color"
	const val BAT_COLOR = "bat_color"
	const val ITEM_COLOR = "item_color"
	const val ETHERWARP_COLOR = "etherwarp_color"

	const val MODE_OUTLINE = 0
	const val MODE_FILL = 1
	const val MODE_FILLED_OUTLINE = 2

	const val DEFAULT_ETHERWARP_COLOR = 0xB366FF
	private const val STROKE_WIDTH = 2.0f

	fun build() = GenericModule(
		id = ID,
		name = "Dungeon Waypoints",
		description = "Highlight room secrets and etherwarp waypoints in Catacombs.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(SECRETS, "Secrets", true),
			SettingSpec.Toggle(ETHERWARP, "Etherwarp Waypoints", true),
			SettingSpec.Toggle(SHOW_LABELS, "Show Labels", false),
			SettingSpec.Toggle(HIDE_COMPLETED, "Hide Completed", true),
			SettingSpec.Toggle(SHOW_CHEST, "Chests", true),
			SettingSpec.Toggle(SHOW_PUZZLE_CHESTS, "Puzzle Chests", true),
			SettingSpec.Toggle(SHOW_ESSENCE, "Essence & Redstone", true),
			SettingSpec.Toggle(SHOW_LEVER, "Levers", true),
			SettingSpec.Toggle(SHOW_ITEM, "Items", true),
			SettingSpec.Toggle(SHOW_BAT, "Bats", true),
			SettingSpec.Dropdown(RENDER_MODE, "Render Mode", listOf("Outline", "Fill", "Filled Outline"), MODE_FILLED_OUTLINE),
			SettingSpec.Slider(OPACITY, "Fill Opacity", 0.0, 100.0, 1.0, 33.0, "%"),
			SettingSpec.Color(CHEST_COLOR, "Chest Color", SecretKind.CHEST.defaultColor),
			SettingSpec.Color(ESSENCE_COLOR, "Essence Color", SecretKind.WITHER_ESSENCE.defaultColor),
			SettingSpec.Color(REDSTONE_COLOR, "Redstone Key Color", SecretKind.REDSTONE_KEY.defaultColor),
			SettingSpec.Color(LEVER_COLOR, "Lever Color", SecretKind.LEVER.defaultColor),
			SettingSpec.Color(BAT_COLOR, "Bat Color", SecretKind.BAT.defaultColor),
			SettingSpec.Color(ITEM_COLOR, "Item Color", SecretKind.ITEM.defaultColor),
			SettingSpec.Color(ETHERWARP_COLOR, "Etherwarp Color", DEFAULT_ETHERWARP_COLOR),
		),
	)

	fun secretColor(state: ModuleState, kind: SecretKind): Int = when (kind) {
		SecretKind.CHEST -> state.int(CHEST_COLOR)
		SecretKind.WITHER_ESSENCE -> state.int(ESSENCE_COLOR)
		SecretKind.REDSTONE_KEY -> state.int(REDSTONE_COLOR)
		SecretKind.LEVER -> state.int(LEVER_COLOR)
		SecretKind.BAT -> state.int(BAT_COLOR)
		SecretKind.ITEM -> state.int(ITEM_COLOR)
	}

	fun isSecretEnabled(state: ModuleState, kind: SecretKind): Boolean = when (kind) {
		SecretKind.CHEST -> state.bool(SHOW_CHEST)
		SecretKind.WITHER_ESSENCE, SecretKind.REDSTONE_KEY -> state.bool(SHOW_ESSENCE)
		SecretKind.LEVER -> state.bool(SHOW_LEVER)
		SecretKind.ITEM -> state.bool(SHOW_ITEM)
		SecretKind.BAT -> state.bool(SHOW_BAT)
	}

	fun allowsPuzzleChestHighlight(roomType: RoomType, roomName: String): Boolean =
		roomType == RoomType.PUZZLE && !roomName.equals("Three Weirdos", ignoreCase = true)

	fun resolvedLabel(state: ModuleState, label: String): String? =
		if (state.bool(SHOW_LABELS) && label.isNotEmpty()) label else null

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

class DungeonWaypointsState {
	private val doneSecrets = ConcurrentHashMap.newKeySet<GridVec>()
	private val etherwarpByRoom = mutableMapOf<String, List<EtherwarpWaypoint>>()

	fun reset() {
		doneSecrets.clear()
	}

	fun isDone(pos: GridVec): Boolean = pos in doneSecrets

	fun markDone(pos: GridVec) {
		doneSecrets.add(pos)
	}

	fun etherwarpWaypoints(roomName: String): List<EtherwarpWaypoint> =
		etherwarpByRoom[DungeonRoomGeometry.normalizeRoomKey(roomName)].orEmpty()

	fun setEtherwarpWaypoints(roomName: String, waypoints: List<EtherwarpWaypoint>) {
		val key = DungeonRoomGeometry.normalizeRoomKey(roomName)
		if (waypoints.isEmpty()) etherwarpByRoom.remove(key) else etherwarpByRoom[key] = waypoints.toList()
	}

	fun markClicked(pos: GridVec, secrets: Map<SecretKind, List<GridVec>>) {
		for (kind in listOf(SecretKind.CHEST, SecretKind.WITHER_ESSENCE, SecretKind.REDSTONE_KEY, SecretKind.LEVER)) {
			val list = secrets[kind] ?: continue
			if (pos in list) {
				doneSecrets.add(pos)
				return
			}
		}
	}

	fun markNearestBat(x: Double, y: Double, z: Double, secrets: Map<SecretKind, List<GridVec>>) {
		val bats = secrets[SecretKind.BAT] ?: return
		markNearest(bats, x, y, z, 144.0)
	}

	fun markNearestItem(pos: GridVec, strippedName: String?, secrets: Map<SecretKind, List<GridVec>>) {
		if (!DungeonRoomGeometry.isSecretDropName(strippedName)) return
		val items = secrets[SecretKind.ITEM] ?: return
		markNearest(items, pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble(), 25.0)
	}

	private fun markNearest(candidates: List<GridVec>, x: Double, y: Double, z: Double, maxDistSq: Double) {
		var best: GridVec? = null
		var bestDistSq = maxDistSq
		for (candidate in candidates) {
			if (candidate in doneSecrets) continue
			val d = candidate.distSq(x, y, z)
			if (d <= bestDistSq) {
				bestDistSq = d
				best = candidate
			}
		}
		if (best != null) doneSecrets.add(best)
	}
}
