package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import kotlin.math.roundToLong

object RoomAlertsModule {
	const val ID = "room_alerts"
	const val CLEARED_ALERT = "cleared_alert"
	const val SECRETS_DONE_ALERT = "secrets_done_alert"
	const val PLAY_SOUND = "play_sound"
	const val DURATION = "duration"
	const val SCALE = "scale"

	const val COLOR_CLEARED = 0xFFFFFFFF.toInt()
	const val COLOR_DONE = 0xFF55FF55.toInt()

	fun build() = GenericModule(
		id = ID,
		name = "Room Alerts",
		description = "Alert when the current dungeon room is cleared or all secrets are done.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(CLEARED_ALERT, "Cleared Alert", true),
			SettingSpec.Toggle(SECRETS_DONE_ALERT, "Secrets Done Alert", true),
			SettingSpec.Toggle(PLAY_SOUND, "Play Sound", true),
			SettingSpec.Slider(DURATION, "Duration", 0.5, 3.0, 0.5, 2.0, "s"),
			SettingSpec.Slider(SCALE, "Scale", 1.0, 4.0, 0.25, 2.5, "x"),
		),
	)
}

enum class RoomAlertKind(val text: String, val color: Int) {
	CLEARED("Cleared", RoomAlertsModule.COLOR_CLEARED),
	NO_SECRETS("Cleared", RoomAlertsModule.COLOR_DONE),
	SECRETS_DONE("Secrets Done!", RoomAlertsModule.COLOR_DONE),
}

data class RoomAlert(val kind: RoomAlertKind, val expiresAt: Long) {
	val text: String get() = kind.text
	val color: Int get() = kind.color
}

class RoomAlertsTracker {
	private val lastCheckmark = mutableMapOf<Int, Checkmark>()
	private var activeRoomKey = -1
	@Volatile private var alert: RoomAlert? = null

	fun current(now: Long): RoomAlert? = alert?.takeIf { now < it.expiresAt }

	fun clear() {
		lastCheckmark.clear()
		activeRoomKey = -1
		alert = null
	}

	fun update(
		roomKey: Int,
		roomType: RoomType,
		roomName: String,
		secrets: Int,
		checkmark: Checkmark,
		nowMs: Long,
		clearedEnabled: Boolean = true,
		secretsDoneEnabled: Boolean = true,
		durationSeconds: Double = 2.0,
	): RoomAlert? {
		if (roomKey < 0) return null
		if (roomKey != activeRoomKey) {
			activeRoomKey = roomKey
			alert = null
		}
		val previous = lastCheckmark.put(roomKey, checkmark) ?: return null
		if (previous == Checkmark.GREEN || previous == checkmark) return null
		if (checkmark != Checkmark.WHITE && checkmark != Checkmark.GREEN) return null
		if (!isAllowedRoom(roomType, roomName)) return null
		if (checkmark == Checkmark.GREEN && secrets == 0) return null

		val kind = when {
			checkmark == Checkmark.GREEN && secretsDoneEnabled -> RoomAlertKind.SECRETS_DONE
			checkmark == Checkmark.WHITE &&
				(previous == Checkmark.NONE || previous == Checkmark.OPENED) &&
				clearedEnabled -> {
				if (secrets == 0) RoomAlertKind.NO_SECRETS else RoomAlertKind.CLEARED
			}
			else -> return null
		}
		val durationMs = (durationSeconds.coerceIn(0.5, 3.0) * 1000.0).roundToLong()
		val next = RoomAlert(kind, nowMs + durationMs)
		alert = next
		return next
	}

	private fun isAllowedRoom(type: RoomType, name: String): Boolean = when (type) {
		RoomType.NORMAL, RoomType.TRAP -> true
		RoomType.PUZZLE -> isBlaze(name)
		else -> false
	}

	private fun isBlaze(name: String): Boolean =
		name.equals("Blaze", ignoreCase = true) ||
			name.equals("Higher Blaze", ignoreCase = true) ||
			name.equals("Lower Blaze", ignoreCase = true)
}
