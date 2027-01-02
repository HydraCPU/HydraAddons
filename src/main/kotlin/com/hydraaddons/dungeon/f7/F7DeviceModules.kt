package com.hydraaddons.dungeon.f7

import com.hydraaddons.dungeon.DungeonRunState
import com.hydraaddons.dungeon.DungeonSection
import com.hydraaddons.dungeon.MouseQuantizerLogic
import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.SettingSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class SimonSaysPos(val x: Int, val y: Int, val z: Int)

data class SimonSaysStep(val obsidian: SimonSaysPos, var number: Int) {
	val button: SimonSaysPos get() = SimonSaysPos(obsidian.x - 1, obsidian.y, obsidian.z)
}

enum class SimonSaysAutoMode {
	OFF,
	TRIGGERBOT,
	AUTO;

	companion object {
		fun fromIndex(index: Int): SimonSaysAutoMode = entries.getOrElse(index) { OFF }
	}
}

enum class SimonSaysRotationMode {
	NONE,
	NATURAL,
	CURVE;

	companion object {
		fun fromIndex(index: Int): SimonSaysRotationMode = entries.getOrElse(index) { NATURAL }
	}
}

enum class SimonSaysBreakEvent {
	NONE,
	BROKEN,
	RESTARTED,
}

data class SimonSaysPendingClick(val pos: SimonSaysPos, val sentAtMs: Long)

data class SimonSaysRotationStep(val yawCounts: Long, val pitchCounts: Long, val finished: Boolean)

object SimonSaysModule {
	const val ID = "simon_says"
	const val PROGRESS_DISPLAY = "progress_display"
	const val POSITION = "position"
	const val SS_SKIP = "ss_skip"
	const val BLOCK_WRONG = "block_wrong"
	const val COLOR_1 = "color_1"
	const val COLOR_2 = "color_2"
	const val COLOR_3 = "color_3"
	const val OUTLINE = "outline"
	const val PHASE = "phase"
	const val BUTTON_NUMBERS = "button_numbers"
	const val AUTO_START = "auto_start"
	const val START_CLICKS = "start_clicks"
	const val START_DELAY = "start_delay"
	const val AUTO_MODE = "auto_mode"
	const val AUTO_DELAY = "auto_delay"
	const val ROTATION_MODE = "rotation_mode"
	const val ROTATION_TIME = "rotation_time"
	const val ALERTS_ENABLED = "alerts_enabled"
	const val SEND_BREAK_CHAT = "send_break_chat"
	const val SEND_RESTART_CHAT = "send_restart_chat"
	const val ALERT_SOUND = "alert_sound"
	const val SHOW_TITLE = "show_title"

	fun build() = GenericModule(
		id = ID,
		name = "Simon Says",
		description = "Solves F7 P3 Simon Says with sequence highlights, wrong-click block, auto start/click, progress HUD, and break alerts.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(PROGRESS_DISPLAY, "Progress Display", true),
			SettingSpec.Position(POSITION, "Edit HUD Position", HudPosition(5000, 6200)),
			SettingSpec.Toggle(SS_SKIP, "SS Skip Compatibility", true),
			SettingSpec.Toggle(BLOCK_WRONG, "Block Wrong Clicks", false),
			SettingSpec.Toggle(AUTO_START, "Auto Start", false),
			SettingSpec.Slider(START_CLICKS, "Start Clicks", 1.0, 10.0, 1.0, 3.0),
			SettingSpec.Slider(START_DELAY, "Start Click Delay", 50.0, 1250.0, 10.0, 150.0, "ms"),
			SettingSpec.Dropdown(AUTO_MODE, "Auto Mode", listOf("Off", "Triggerbot", "Auto"), 0),
			SettingSpec.Slider(AUTO_DELAY, "Auto Delay", 50.0, 500.0, 10.0, 200.0, "ms"),
			SettingSpec.Dropdown(ROTATION_MODE, "Rotation Mode", listOf("None", "Natural", "Curve"), 1),
			SettingSpec.Slider(ROTATION_TIME, "Rotation Time", 50.0, 500.0, 10.0, 180.0, "ms"),
			SettingSpec.Color(COLOR_1, "First Color", 0x55FF55),
			SettingSpec.Color(COLOR_2, "Second Color", 0xFFFF55),
			SettingSpec.Color(COLOR_3, "Other Color", 0xFF5555),
			SettingSpec.Toggle(OUTLINE, "Outline", false),
			SettingSpec.Toggle(PHASE, "Through Walls", true),
			SettingSpec.Toggle(BUTTON_NUMBERS, "Button Numbers", false),
			SettingSpec.Toggle(ALERTS_ENABLED, "Alerts Enabled", true),
			SettingSpec.Toggle(SEND_BREAK_CHAT, "SS Break Party Alert", false),
			SettingSpec.Toggle(SEND_RESTART_CHAT, "SS Restart Party Alert", false),
			SettingSpec.Toggle(ALERT_SOUND, "Alert Sound", true),
			SettingSpec.Toggle(SHOW_TITLE, "Show Title", true),
		),
	)
}

class SimonSaysBreakGuard {
	companion object {
		const val BREAK_GRACE_TICKS = 16
	}

	var watchingBreak: Boolean = false
		private set
	var wasBroken: Boolean = false
		private set
	var startServerTick: Long = 0L
		private set
	private var thingsDone = 0
	private var breakTicks = 0
	private var canBreak = false

	fun reset() {
		watchingBreak = false
		wasBroken = false
		startServerTick = 0L
		thingsDone = 0
		breakTicks = 0
		canBreak = false
	}

	fun onStart(serverTick: Long) {
		reset()
		watchingBreak = true
		startServerTick = serverTick
	}

	fun onDeviceCompletedAtSs() {
		watchingBreak = false
		canBreak = false
	}

	fun onSectionDone() {
		watchingBreak = false
		canBreak = false
	}

	fun onChatProgress(type: String, completed: Int, ssActive: Boolean) {
		if (!watchingBreak) return
		when (type) {
			"terminal", "lever" -> thingsDone++
			"device" -> if (!ssActive && thingsDone + 1 >= completed) {
				watchingBreak = false
				canBreak = false
			}
		}
	}

	fun onServerTick(
		allLoaded: Boolean,
		anyNotObsidian: Boolean,
		allButtonsAir: Boolean,
		hasDeviceActiveStand: Boolean,
		hasDeviceStand: Boolean = true,
	): SimonSaysBreakEvent {
		if (!watchingBreak || !allLoaded) return SimonSaysBreakEvent.NONE
		if (hasDeviceActiveStand) {
			watchingBreak = false
			canBreak = false
			return SimonSaysBreakEvent.NONE
		}
		if (!hasDeviceStand) return SimonSaysBreakEvent.NONE
		if (anyNotObsidian) {
			breakTicks = BREAK_GRACE_TICKS
			canBreak = true
			if (wasBroken) {
				wasBroken = false
				return SimonSaysBreakEvent.RESTARTED
			}
			return SimonSaysBreakEvent.NONE
		}
		if (!allButtonsAir) {
			if (canBreak) breakTicks = BREAK_GRACE_TICKS
			return SimonSaysBreakEvent.NONE
		}
		if (!canBreak) return SimonSaysBreakEvent.NONE
		breakTicks--
		if (breakTicks > 0) return SimonSaysBreakEvent.NONE
		canBreak = false
		wasBroken = true
		return SimonSaysBreakEvent.BROKEN
	}
}

class SimonSaysAutoController {
	var startActive: Boolean = false
		private set
	var startStep: Int = 0
		private set
	var pendingClick: SimonSaysPendingClick? = null
		private set
	private var nextStartClickAtMs = 0L
	private var lastClickMs = 0L
	private var lastClickServerTick = -10L

	fun reset() {
		startActive = false
		startStep = 0
		pendingClick = null
		nextStartClickAtMs = 0L
		lastClickMs = 0L
		lastClickServerTick = -10L
	}

	fun clearPending() {
		pendingClick = null
	}

	fun armAutoStart(
		nowMs: Long,
		inRange: Boolean,
		lookingAtStart: Boolean,
		running: Boolean,
		requireCrosshair: Boolean,
	): Boolean {
		if (!inRange || running || startActive) return false
		if (requireCrosshair && !lookingAtStart) return false
		startActive = true
		startStep = 0
		pendingClick = null
		nextStartClickAtMs = nowMs
		return true
	}

	fun canSendStartClick(nowMs: Long, startClicks: Int): Boolean =
		startActive && pendingClick == null && nowMs >= nextStartClickAtMs && startStep < startClicks

	fun shouldResetOnStartClick(startClicks: Int): Boolean = startStep < startClicks - 1

	fun markClickSent(pos: SimonSaysPos, nowMs: Long, serverTick: Long) {
		pendingClick = SimonSaysPendingClick(pos, nowMs)
		lastClickMs = nowMs
		lastClickServerTick = serverTick
	}

	fun confirmSentClick(pos: SimonSaysPos, nowMs: Long, startClicks: Int, startDelayMs: Long): Boolean {
		val pending = pendingClick
		if (pending != null && pending.pos != pos) return false
		pendingClick = null
		lastClickMs = nowMs
		if (pos == SimonSaysTracker.START_BUTTON && startActive) {
			startStep++
			nextStartClickAtMs = nowMs + startDelayMs.coerceAtLeast(0L)
			if (startStep >= startClicks) {
				startActive = false
				return true
			}
		}
		return false
	}

	fun expirePendingIfStale(nowMs: Long, timeoutMs: Long = 2_000L): Boolean {
		val pending = pendingClick ?: return false
		if (nowMs - pending.sentAtMs < timeoutMs) return false
		pendingClick = null
		return true
	}

	fun pickAimTarget(solution: List<SimonSaysStep>, skipOver: Boolean, startClicks: Int): SimonSaysPos? =
		if (!skipOver && startClicks > 1) solution.getOrNull(1)?.button ?: solution.firstOrNull()?.button
		else solution.firstOrNull()?.button

	fun canClickTarget(nowMs: Long, delayMs: Long): Boolean =
		pendingClick == null && nowMs - lastClickMs >= delayMs.coerceAtLeast(0L)

	fun canTriggerbotClick(serverTick: Long): Boolean =
		serverTick - lastClickServerTick >= 2L

	companion object {
		fun shouldResetOnGoldorStart(running: Boolean, startActive: Boolean, hasActiveSequence: Boolean): Boolean =
			!running && !startActive && !hasActiveSequence
	}
}

class SimonSaysRotationStepper(private val random: Random = Random.Default) {
	private var activeTarget: SimonSaysPos? = null
	private var mode: SimonSaysRotationMode = SimonSaysRotationMode.NONE
	private var durationMs = 180
	private var turnDurationMs = 180.0
	private var startedAtMs = -1L
	private var lastSampleMs = -1L
	private var startYaw = 0.0
	private var startPitch = 0.0
	private var tremorPhase = 0.0

	fun reset() {
		activeTarget = null
		mode = SimonSaysRotationMode.NONE
		startedAtMs = -1L
		lastSampleMs = -1L
		tremorPhase = 0.0
	}

	fun currentTarget(): SimonSaysPos? = activeTarget

	fun begin(target: SimonSaysPos, mode: SimonSaysRotationMode, durationMs: Int, nowMs: Long) {
		if (activeTarget == target && this.mode == mode && startedAtMs >= 0L && nowMs - startedAtMs < 2_000L) return
		activeTarget = target
		this.mode = mode
		this.durationMs = durationMs.coerceAtLeast(1)
		turnDurationMs = this.durationMs.toDouble()
		startedAtMs = -1L
		lastSampleMs = nowMs
		tremorPhase = random.nextDouble(0.0, 2.0 * PI)
	}

	fun sampleDeltaCounts(
		currentYaw: Float,
		currentPitch: Float,
		targetYaw: Double,
		targetPitch: Double,
		sensitivity: Double,
		scoped: Boolean,
		nowMs: Long,
	): SimonSaysRotationStep {
		if (mode == SimonSaysRotationMode.NONE || activeTarget == null) {
			return SimonSaysRotationStep(0L, 0L, true)
		}
		val clampedTargetPitch = targetPitch.coerceIn(-90.0, 90.0)
		val turnUnits = MouseQuantizerLogic.turnUnitsPerCount(sensitivity, scoped)
		val degPerCount = MouseQuantizerLogic.degreesPerCount(turnUnits)
		if (startedAtMs < 0L) {
			startedAtMs = nowMs
			lastSampleMs = nowMs
			startYaw = currentYaw.toDouble()
			startPitch = currentPitch.toDouble()
			val totalDist = hypot(wrapDegrees(targetYaw - startYaw), clampedTargetPitch - startPitch)
			val factor = (0.8 + 0.2 * sqrt(totalDist / 30.0)).coerceAtMost(1.75)
			turnDurationMs = durationMs * factor
		}
		return if (mode == SimonSaysRotationMode.CURVE) {
			sampleCurve(currentYaw, currentPitch, targetYaw, clampedTargetPitch, degPerCount, nowMs)
		} else {
			sampleNatural(currentYaw, currentPitch, targetYaw, clampedTargetPitch, sensitivity, degPerCount, nowMs)
		}
	}

	private fun sampleCurve(
		currentYaw: Float,
		currentPitch: Float,
		targetYaw: Double,
		targetPitch: Double,
		degPerCount: Double,
		nowMs: Long,
	): SimonSaysRotationStep {
		val progress = ((nowMs - startedAtMs) / turnDurationMs.coerceAtLeast(1.0)).coerceIn(0.0, 1.0)
		val amount = progress * progress * progress * (progress * (progress * 6.0 - 15.0) + 10.0)
		val desiredYaw = startYaw + wrapDegrees(targetYaw - startYaw) * amount
		val desiredPitch = (startPitch + (targetPitch - startPitch) * amount).coerceIn(-90.0, 90.0)
		val errYaw = wrapDegrees(desiredYaw - currentYaw.toDouble())
		val errPitch = desiredPitch - currentPitch.toDouble()
		val yc = MouseQuantizerLogic.nearestCounts(errYaw, currentYaw, degPerCount)
		val pc = MouseQuantizerLogic.nearestCounts(errPitch, currentPitch, degPerCount)
		return SimonSaysRotationStep(yc, pc, progress >= 1.0)
	}

	private fun sampleNatural(
		currentYaw: Float,
		currentPitch: Float,
		targetYaw: Double,
		targetPitch: Double,
		sensitivity: Double,
		degPerCount: Double,
		nowMs: Long,
	): SimonSaysRotationStep {
		val dtMs = (nowMs - lastSampleMs).coerceIn(1L, 64L).toDouble()
		lastSampleMs = nowMs
		val deltaYaw = wrapDegrees(targetYaw - currentYaw.toDouble())
		val deltaPitch = targetPitch - currentPitch.toDouble()
		val snapThreshold = maxOf(1.0, degPerCount)
		if (abs(deltaYaw) <= snapThreshold && abs(deltaPitch) <= snapThreshold) {
			val yc = MouseQuantizerLogic.nearestCounts(deltaYaw, currentYaw, degPerCount)
			val pc = MouseQuantizerLogic.nearestCounts(deltaPitch, currentPitch, degPerCount)
			return SimonSaysRotationStep(yc, pc, true)
		}
		val dist = hypot(deltaYaw, deltaPitch).coerceAtLeast(1e-6)
		val baseSpeedPerMs = (40.0 * 180.0 / durationMs.toDouble()) / 100.0
		val stepBudget = baseSpeedPerMs * dtMs
		val maxYaw = stepBudget * abs(deltaYaw / dist) * fader(abs(wrapDegrees(startYaw - targetYaw)))
		val maxPitch = stepBudget * abs(deltaPitch / dist) * fader(abs(startPitch - targetPitch))
		val jitterScale = (dtMs / 50.0).coerceAtMost(1.0)
		val noiseYaw = random.nextDouble(-0.35, 0.35) * jitterScale * fader(deltaYaw)
		val noisePitch = random.nextDouble(-0.35, 0.35) * jitterScale * fader(deltaPitch)
		tremorPhase += 2.0 * PI * 40.0 * (dtMs / 1000.0)
		val tremor = (sensitivity * 0.6 + 0.2) * 0.12
		val desiredDeltaYaw = deltaYaw.coerceIn(-maxYaw, maxYaw) + noiseYaw + tremor * sin(tremorPhase)
		val desiredDeltaPitch = deltaPitch.coerceIn(-maxPitch, maxPitch) + noisePitch + tremor * cos(tremorPhase)
		val yc = MouseQuantizerLogic.nearestCounts(desiredDeltaYaw, currentYaw, degPerCount)
		val pc = MouseQuantizerLogic.nearestCounts(desiredDeltaPitch, currentPitch, degPerCount)
		return SimonSaysRotationStep(yc, pc, false)
	}

	private fun fader(angle: Double): Double = (abs(angle) / 30.0).coerceIn(0.25, 1.0)

	private fun wrapDegrees(deg: Double): Double {
		var d = deg % 360.0
		if (d >= 180.0) d -= 360.0
		if (d < -180.0) d += 360.0
		return d
	}
}

class SimonSaysTracker {
	companion object {
		const val MAX_STAGE = 5
		val OBSIDIANS: List<SimonSaysPos> = (120..123).flatMap { y -> (92..95).map { z -> SimonSaysPos(111, y, z) } }
		val BUTTONS: List<SimonSaysPos> = (120..123).flatMap { y -> (92..95).map { z -> SimonSaysPos(110, y, z) } }
		val BUTTON_CHECK_POS = SimonSaysPos(110, 120, 93)
		val START_BUTTON = SimonSaysPos(110, 121, 91)
	}

	private val sequence = mutableListOf<SimonSaysStep>()
	var progress: Int = 0
		private set
	val solution: List<SimonSaysStep>
		get() = if (progress >= sequence.size) emptyList() else sequence.subList(progress, sequence.size)
	var stage: Int = 0
		private set
	val isSkipOver: Boolean get() = skipOver
	private var skipOver = false
	private var lastClickTick = -1L
	private var sequenceLength = 0

	fun hasActiveSequence(): Boolean = sequence.isNotEmpty()

	fun resetSolver() {
		sequence.clear()
		progress = 0
		skipOver = false
		sequenceLength = 0
		stage = 0
		lastClickTick = -1L
	}

	private fun renumber() {
		sequence.forEachIndexed { idx, step -> step.number = idx + 1 }
	}

	fun onObsidianUpdate(pos: SimonSaysPos, isSeaLantern: Boolean, ssSkip: Boolean) {
		if (pos !in OBSIDIANS || !isSeaLantern) return
		if (sequence.firstOrNull()?.obsidian == pos) {
			progress = 0
		}
		if (ssSkip && sequence.size == 2 && !skipOver) {
			if (sequence[0].obsidian == pos) {
				skipOver = true
				sequence.removeAt(0)
				renumber()
				sequenceLength = (sequenceLength - 1).coerceAtLeast(0)
			} else if (sequence.none { it.obsidian == pos }) {
				sequence.removeAt(0)
				renumber()
				sequenceLength = (sequenceLength - 1).coerceAtLeast(0)
			}
		}
		if (sequence.none { it.obsidian == pos }) {
			progress = 0
			sequence.add(SimonSaysStep(pos, sequence.size + 1))
		}
		sequenceLength = sequence.size.coerceAtMost(MAX_STAGE)
	}

	fun onButtonCheckUpdate(isAir: Boolean, isStoneButton: Boolean, ssSkip: Boolean = false) {
		if (isAir) {
			sequenceLength = 0
			progress = 0
			return
		}
		if (!isStoneButton) return
		if (!skipOver && ssSkip && sequence.size == 3) {
			sequence.removeAt(0)
			renumber()
			progress = (progress - 1).coerceAtLeast(0)
		}
		sequenceLength = sequence.size.coerceAtMost(MAX_STAGE)
		stage = maxOf(stage, sequenceLength)
		skipOver = true
	}

	fun onButtonBlockUpdate(pos: SimonSaysPos, isStoneButton: Boolean, powered: Boolean) {
		if (!isStoneButton || !powered || pos !in BUTTONS) return
		val idx = sequence.indexOfFirst { it.button == pos }
		if (idx < 0) return
		progress = maxOf(progress, idx + 1).coerceAtMost(sequence.size)
	}

	fun handleButtonClick(
		pos: SimonSaysPos,
		serverTick: Long,
		blockWrong: Boolean,
		sneaking: Boolean,
		resetOnStart: Boolean = true,
	): Boolean {
		if (pos == START_BUTTON) {
			if (resetOnStart) resetSolver()
			return true
		}
		val expected = sequence.getOrNull(progress) ?: return true
		if (lastClickTick == serverTick) return false
		lastClickTick = serverTick
		if (pos != expected.button) {
			if (blockWrong && !sneaking) return false
			val remaining = sequence.size - progress
			if (remaining == 3 && pos == sequence.getOrNull(progress + 1)?.button) {
				progress = (progress + 2).coerceAtMost(sequence.size)
			}
			return true
		}
		progress = (progress + 1).coerceAtMost(sequence.size)
		return true
	}
}

object ArrowAlignModule {
	const val ID = "arrow_align"
	const val COLOR_STYLE = "color_style"
	const val CUSTOM_COLOR = "custom_color"
	const val BLOCK_WRONG = "block_wrong"
	const val INVERT_SNEAK = "invert_sneak"
	const val TRIGGER_ARROWS = "trigger_arrows"
	const val TRIGGER_CPS = "trigger_cps"

	fun build() = GenericModule(
		id = ID,
		name = "Arrow Align",
		description = "Solves the F7 P3 Arrow Align device with click counts, wrong-click blocking, and trigger auto-clicks.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Dropdown(COLOR_STYLE, "Color Style", listOf("Dynamic", "Custom"), 0),
			SettingSpec.Color(CUSTOM_COLOR, "Custom Color", 0xFFFFFF),
			SettingSpec.Toggle(BLOCK_WRONG, "Block Wrong Clicks", false),
			SettingSpec.Toggle(INVERT_SNEAK, "Invert Sneak Override", false),
			SettingSpec.Toggle(TRIGGER_ARROWS, "Trigger Arrows", false),
			SettingSpec.Slider(TRIGGER_CPS, "Trigger CPS", 1.0, 20.0, 1.0, 12.0, "CPS"),
		),
	)
}

object ArrowAlignLogic {
	const val CORNER_X = -2
	const val CORNER_Y = 120
	const val CORNER_Z = 75

	val POSSIBLE_SOLUTIONS: List<List<Int>> = listOf(
		listOf(7, 7, -1, -1, -1, 1, -1, -1, -1, -1, 1, 3, 3, 3, 3, -1, -1, -1, -1, 1, -1, -1, -1, 7, 1),
		listOf(-1, -1, 7, 7, 5, -1, 7, 1, -1, 5, -1, -1, -1, -1, -1, -1, 7, 5, -1, 1, -1, -1, 7, 7, 1),
		listOf(7, 7, -1, -1, -1, 1, -1, -1, -1, -1, 1, 3, -1, 7, 5, -1, -1, -1, -1, 5, -1, -1, -1, 3, 3),
		listOf(5, 3, 3, 3, -1, 5, -1, -1, -1, -1, 7, 7, -1, -1, -1, 1, -1, -1, -1, -1, 1, 3, 3, 3, -1),
		listOf(5, 3, 3, 3, 3, 5, -1, -1, -1, 1, 7, 7, -1, -1, 1, -1, -1, -1, -1, 1, -1, 7, 7, 7, 1),
		listOf(7, 7, 7, 7, -1, 1, -1, -1, -1, -1, 1, 3, 3, 3, 3, -1, -1, -1, -1, 1, -1, 7, 7, 7, 1),
		listOf(-1, -1, -1, -1, -1, 1, -1, 1, -1, 1, 1, -1, 1, -1, 1, 1, -1, 1, -1, 1, -1, -1, -1, -1, -1),
		listOf(-1, -1, -1, -1, -1, 1, 3, 3, 3, 3, -1, -1, -1, -1, 1, 7, 7, 7, 7, 1, -1, -1, -1, -1, -1),
		listOf(-1, -1, -1, -1, -1, -1, 1, -1, 1, -1, 7, 1, 7, 1, 3, 1, -1, 1, -1, 1, -1, -1, -1, -1, -1),
	)

	fun clicksNeeded(currentRotation: Int, targetRotation: Int): Int {
		if (targetRotation == -1) return 0
		return (8 - currentRotation + targetRotation) % 8
	}

	fun findSolution(frameRotations: IntArray): List<Int>? {
		if (frameRotations.size != 25) return null
		for (sol in POSSIBLE_SOLUTIONS) {
			var matches = true
			for (i in 0 until 25) {
				val curr = frameRotations[i]
				val target = sol[i]
				if ((target == -1 || curr == -1) && target != curr) {
					matches = false
					break
				}
			}
			if (matches) return sol
		}
		return null
	}

	fun solveClicks(frameRotations: IntArray): MutableMap<Int, Int> {
		val sol = findSolution(frameRotations) ?: return mutableMapOf()
		val out = mutableMapOf<Int, Int>()
		for (i in 0 until 25) {
			val curr = frameRotations[i]
			if (curr == -1) continue
			val needed = clicksNeeded(curr, sol[i])
			if (needed != 0) out[i] = needed
		}
		return out
	}

	fun dynamicColorRgb(clicks: Int): Int = when {
		clicks < 3 -> 0x55FF55
		clicks < 5 -> 0xFFAA00
		else -> 0xFF5555
	}
}

class ArrowAlignTracker {
	private val frameRotations = IntArray(25) { -1 }
	private val clickTimestamps = LongArray(25) { -1L }
	private val clicksRemaining = HashMap<Int, Int>()
	var currentSolution: List<Int>? = null
		private set

	fun reset() {
		frameRotations.fill(-1)
		clickTimestamps.fill(-1L)
		clicksRemaining.clear()
		currentSolution = null
	}

	fun hasState(): Boolean = currentSolution != null || clicksRemaining.isNotEmpty()

	fun frameIndex(x: Int, y: Int, z: Int): Int {
		if (x != ArrowAlignLogic.CORNER_X) return -1
		val dy = y - ArrowAlignLogic.CORNER_Y
		val dz = z - ArrowAlignLogic.CORNER_Z
		if (dy !in 0..4 || dz !in 0..4) return -1
		return dy + dz * 5
	}

	fun syncWorldFrames(rotationsByIndex: Map<Int, Int>, nowMs: Long) {
		if (rotationsByIndex.isEmpty()) {
			reset()
			return
		}
		for (idx in 0 until 25) {
			val lastClick = clickTimestamps[idx]
			val locked = lastClick >= 0L && nowMs - lastClick <= CLICK_LOCK_MS
			val worldRot = rotationsByIndex[idx]
			if (worldRot == null) {
				if (!locked) frameRotations[idx] = -1
			} else if (!locked) {
				frameRotations[idx] = worldRot
			}
		}
		currentSolution = ArrowAlignLogic.findSolution(frameRotations)
		clicksRemaining.clear()
		clicksRemaining.putAll(ArrowAlignLogic.solveClicks(frameRotations))
	}

	fun clicksNeededFor(idx: Int): Int = clicksRemaining[idx] ?: 0

	fun snapshotRemaining(): Map<Int, Int> = HashMap(clicksRemaining)

	fun shouldBlockInteract(idx: Int, blockWrong: Boolean, crouching: Boolean, invertSneak: Boolean): Boolean {
		if (idx !in 0..24 || frameRotations[idx] == -1) return false
		if (currentSolution == null) return false
		val shouldBlock = blockWrong && (crouching == invertSneak)
		if (!shouldBlock) return false
		return clicksNeededFor(idx) <= 0
	}

	fun recordClick(idx: Int, nowMs: Long): Boolean {
		if (idx !in 0..24 || frameRotations[idx] == -1) return false
		clickTimestamps[idx] = nowMs
		frameRotations[idx] = (frameRotations[idx] + 1) % 8
		val target = currentSolution?.get(idx) ?: return true
		val needed = ArrowAlignLogic.clicksNeeded(frameRotations[idx], target)
		if (needed == 0) clicksRemaining.remove(idx) else clicksRemaining[idx] = needed
		return true
	}

	companion object {
		private const val CLICK_LOCK_MS = 1_000L
	}
}

class ArrowAlignTriggerScheduler(private val random: java.util.Random = java.util.Random()) {
	private var hasDeadline = false
	private var nextClickNs = 0L

	fun reset() {
		hasDeadline = false
		nextClickNs = 0L
	}

	fun sampleCps(cps: Double): Double {
		val base = cps.coerceIn(1.0, 20.0)
		val spread = (base * 0.15).coerceIn(0.4, 2.0)
		val low = (base - spread).coerceAtLeast(0.5)
		val high = base + spread
		var unit: Double
		do {
			unit = 0.5 + random.nextGaussian() / 6.0
		} while (unit !in 0.0..1.0)
		return low + unit * (high - low)
	}

	fun sampleIntervalNs(cps: Double): Long =
		kotlin.math.round(1_000_000_000.0 / sampleCps(cps)).toLong().coerceAtLeast(1L)

	fun pollClick(nowNs: Long, cps: Double): Boolean {
		if (hasDeadline && nowNs < nextClickNs) return false
		val intervalNs = sampleIntervalNs(cps)
		val base = if (hasDeadline && nowNs - nextClickNs < 50_000_000L) nextClickNs else nowNs
		nextClickNs = base + intervalNs
		hasDeadline = true
		return true
	}
}

data class I4Pos(val x: Int, val y: Int, val z: Int)

object I4HelperModule {
	const val ID = "i4_helper"
	const val MODE = "mode"
	const val PHASE = "phase"
	const val SHOW_PREDICTION = "show_prediction"
	const val HIGHLIGHT_POSITION = "highlight_position"
	const val TARGET_COLOR = "target_color"
	const val DONE_COLOR = "done_color"
	const val PREDICTION_COLOR = "prediction_color"

	fun build() = GenericModule(
		id = ID,
		name = "I4 Helper",
		description = "Highlights the active Emerald target, completed blocks, and predicted next target on P3 I4.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Dropdown(MODE, "Mode", listOf("Outline", "Fill", "Filled Outline"), 2),
			SettingSpec.Toggle(PHASE, "Through Walls", true),
			SettingSpec.Toggle(SHOW_PREDICTION, "Show Prediction", true),
			SettingSpec.Dropdown(HIGHLIGHT_POSITION, "Highlight Position", listOf("Blocks", "Panes"), 0),
			SettingSpec.Color(TARGET_COLOR, "Target Color", 0x55FF55),
			SettingSpec.Color(DONE_COLOR, "Complete Color", 0xFF5555),
			SettingSpec.Color(PREDICTION_COLOR, "Prediction Color", 0xFFFF55),
		),
	)
}

object I4HelperLogic {
	val DEV_BLOCKS: List<I4Pos> = listOf(
		I4Pos(68, 130, 50), I4Pos(66, 130, 50), I4Pos(64, 130, 50),
		I4Pos(68, 128, 50), I4Pos(66, 128, 50), I4Pos(64, 128, 50),
		I4Pos(68, 126, 50), I4Pos(66, 126, 50), I4Pos(64, 126, 50),
	)

	val DEVICE_DONE_REGEX = Regex("""^(\w{3,16}) completed a device! \(\d/\d\)$""")

	fun isOnDev(x: Double, y: Double, z: Double): Boolean =
		kotlin.math.abs(y - 127.0) < 0.5 && x in 62.0..65.0 && z in 34.0..37.0

	fun targetAim(pos: I4Pos, done: Set<I4Pos>, random: Random = Random.Default): Triple<Double, Double, Double> {
		val i = DEV_BLOCKS.indexOf(pos).coerceAtLeast(0)
		val col = i % 3
		val row = i / 3
		val isLeftDone = col < 2 && DEV_BLOCKS[i + 1] in done
		val isRightDone = col > 0 && DEV_BLOCKS[i - 1] in done
		val targetX = when (col) {
			0 -> 67.5
			2 -> 65.5
			else -> when {
				isRightDone && !isLeftDone -> 65.5
				isLeftDone && !isRightDone -> 67.5
				else -> if (random.nextBoolean()) 65.5 else 67.5
			}
		}
		val targetY = (131 - 2 * row).toDouble()
		return Triple(targetX, targetY, 50.0)
	}

	fun pickPrediction(
		lastHit: I4Pos,
		done: Set<I4Pos>,
		blueTerracottaPositions: Set<I4Pos>,
		attempts: MutableMap<I4Pos, Int>,
		exclude: Set<I4Pos> = emptySet(),
		random: Random = Random.Default,
	): I4Pos? {
		val allValid = DEV_BLOCKS.filter { it !in done && it != lastHit && it !in exclude && it in blueTerracottaPositions }
		if (allValid.isEmpty()) return null
		val candidates = allValid.filter { (attempts[it] ?: 0) < 2 }.ifEmpty { allValid }
		val pairs = candidates.shuffled(random).groupBy { it.y }.flatMap { (_, blocks) ->
			val sorted = blocks.sortedBy { it.x }
			buildList {
				for (j in 0 until sorted.size - 1) {
					if (sorted[j + 1].x - sorted[j].x == 2) add(sorted[j] to sorted[j + 1])
				}
			}
		}
		val chosen = if (pairs.isNotEmpty()) {
			val pair = pairs[random.nextInt(pairs.size)]
			if (random.nextBoolean()) pair.first else pair.second
		} else {
			candidates[random.nextInt(candidates.size)]
		}
		attempts[chosen] = (attempts[chosen] ?: 0) + 1
		return chosen
	}
}

data class LightsPos(val x: Int, val y: Int, val z: Int)

object LightsDeviceModule {
	const val ID = "lights_device"
	const val HIDE_USELESS = "hide_useless"
	const val UNHIDE_ON_EE2 = "unhide_on_ee2"
	const val BLOCK_POWERED = "block_powered"
	const val HIGHLIGHT = "highlight"
	const val HIGHLIGHT_COLOR = "highlight_color"
	const val TRIGGERBOT = "triggerbot"
	const val DELAY = "delay"

	fun build() = GenericModule(
		id = ID,
		name = "Lights Device",
		description = "Hides useless F7 P3 Lights Device levers, highlights remaining levers, and adds vanilla triggerbot.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(HIDE_USELESS, "Hide Useless Levers", true),
			SettingSpec.Toggle(UNHIDE_ON_EE2, "Unhide on EE2", false),
			SettingSpec.Toggle(BLOCK_POWERED, "Block Powered Clicks", true),
			SettingSpec.Toggle(HIGHLIGHT, "Highlight Levers", true),
			SettingSpec.Color(HIGHLIGHT_COLOR, "Highlight Color", 0x55FF55),
			SettingSpec.Toggle(TRIGGERBOT, "Triggerbot", false),
			SettingSpec.Slider(DELAY, "Trigger Delay", 70.0, 500.0, 10.0, 200.0, "ms"),
		),
	)
}

object LightsDeviceLogic {
	const val MIN_DELAY_MS = 70L
	const val MAX_DELAY_MS = 500L
	const val PENDING_GRACE_MS = 150L
	const val WALL_Z = 142

	val USEFUL_LEVERS: Set<LightsPos> = setOf(
		LightsPos(58, 136, WALL_Z),
		LightsPos(58, 133, WALL_Z),
		LightsPos(60, 135, WALL_Z),
		LightsPos(60, 134, WALL_Z),
		LightsPos(62, 136, WALL_Z),
		LightsPos(62, 133, WALL_Z),
	)

	val USELESS_LEVERS: Set<LightsPos> = setOf(
		LightsPos(61, 136, WALL_Z),
		LightsPos(60, 136, WALL_Z),
		LightsPos(59, 136, WALL_Z),
		LightsPos(58, 135, WALL_Z),
		LightsPos(59, 135, WALL_Z),
		LightsPos(61, 135, WALL_Z),
		LightsPos(62, 135, WALL_Z),
		LightsPos(62, 134, WALL_Z),
		LightsPos(61, 134, WALL_Z),
		LightsPos(59, 134, WALL_Z),
		LightsPos(58, 134, WALL_Z),
		LightsPos(59, 133, WALL_Z),
		LightsPos(60, 133, WALL_Z),
		LightsPos(61, 133, WALL_Z),
	)

	fun isUsefulLever(x: Int, y: Int, z: Int): Boolean =
		z == WALL_Z && LightsPos(x, y, z) in USEFUL_LEVERS

	fun isUselessLever(x: Int, y: Int, z: Int): Boolean =
		z == WALL_Z && LightsPos(x, y, z) in USELESS_LEVERS

	fun isHideActive(
		moduleEnabled: Boolean,
		hideUseless: Boolean,
		inF7Boss: Boolean,
		f7Phase: Int?,
		unhideOnEe2: Boolean = false,
		p3Started: Boolean = false,
	): Boolean = moduleEnabled && hideUseless && inF7Boss && f7Phase == 3 && !(unhideOnEe2 && p3Started)

	fun shouldHideLever(
		x: Int,
		y: Int,
		z: Int,
		moduleEnabled: Boolean,
		hideUseless: Boolean,
		inF7Boss: Boolean,
		f7Phase: Int?,
		unhideOnEe2: Boolean = false,
		p3Started: Boolean = false,
	): Boolean = isHideActive(moduleEnabled, hideUseless, inF7Boss, f7Phase, unhideOnEe2, p3Started) && isUselessLever(x, y, z)

	fun shouldBlockLeverClick(
		x: Int,
		y: Int,
		z: Int,
		moduleEnabled: Boolean,
		hideUseless: Boolean,
		unhideOnEe2: Boolean,
		blockPowered: Boolean,
		inF7Boss: Boolean,
		f7Phase: Int?,
		p3Started: Boolean,
		isLever: Boolean,
		isPowered: Boolean,
		sneaking: Boolean,
	): Boolean {
		if (shouldHideLever(x, y, z, moduleEnabled, hideUseless, inF7Boss, f7Phase, unhideOnEe2, p3Started)) {
			return true
		}
		if (!moduleEnabled || !blockPowered || !inF7Boss || f7Phase != 3 || sneaking) return false
		return isLever && isPowered && isUsefulLever(x, y, z)
	}
}

class LightsDevicePhaseTracker {
	var p3Started: Boolean = false
		private set

	fun reset() {
		p3Started = false
	}

	fun onChat(rawMessage: String) {
		val clean = DungeonRunState.stripFormatting(rawMessage).trim()
		when (clean) {
			"[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!",
			"[BOSS] Storm: Pathetic Maxor, just like expected.",
			-> p3Started = false
			"[BOSS] Goldor: Who dares trespass into my domain?",
			"The gate has been destroyed!",
			"The gate will open in 5 seconds!",
			"The Core entrance is opening!",
			-> p3Started = true
		}
	}
}

class LightsDeviceHideState<S> {
	private val saved = LinkedHashMap<LightsPos, S>()

	fun hasSaved(): Boolean = saved.isNotEmpty()

	fun savedCount(): Int = saved.size

	fun savedState(pos: LightsPos): S? = saved[pos]

	fun onHideBlock(pos: LightsPos, currentState: S, isAir: Boolean): Boolean {
		if (isAir || pos !in LightsDeviceLogic.USELESS_LEVERS) return false
		saved[pos] = currentState
		return true
	}

	fun onServerState(pos: LightsPos, newState: S, isAir: Boolean, hideActive: Boolean): Boolean {
		if (!hideActive || pos !in LightsDeviceLogic.USELESS_LEVERS) return false
		if (isAir) saved.remove(pos) else saved[pos] = newState
		return true
	}

	fun drainToRestore(): List<Pair<LightsPos, S>> {
		if (saved.isEmpty()) return emptyList()
		val entries = saved.entries.map { it.key to it.value }
		saved.clear()
		return entries
	}

	fun clear() {
		saved.clear()
	}
}

class LightsDeviceTracker(private val random: Random = Random.Default) {
	private val pendingLevers = HashMap<LightsPos, Long>()
	private var nextClickAtMs = 0L

	fun reset() {
		pendingLevers.clear()
		nextClickAtMs = 0L
	}

	fun hasPending(): Boolean = pendingLevers.isNotEmpty()

	fun isPending(pos: LightsPos): Boolean = pos in pendingLevers

	fun prunePending(nowMs: Long, delayMs: Long, isStillUnpowered: (LightsPos) -> Boolean) {
		val timeoutMs = delayMs.coerceIn(LightsDeviceLogic.MIN_DELAY_MS, LightsDeviceLogic.MAX_DELAY_MS) +
			LightsDeviceLogic.PENDING_GRACE_MS
		val it = pendingLevers.entries.iterator()
		while (it.hasNext()) {
			val (pos, clickedAt) = it.next()
			if (!isStillUnpowered(pos) || nowMs - clickedAt >= timeoutMs) {
				it.remove()
			}
		}
	}

	fun sampleDelayMs(delayMs: Long): Long {
		val base = delayMs.coerceIn(LightsDeviceLogic.MIN_DELAY_MS, LightsDeviceLogic.MAX_DELAY_MS)
		val spread = minOf(20L, base / 10L)
		if (spread <= 0L) return base
		val offset = random.nextLong(-spread, spread + 1L)
		return (base + offset).coerceIn(LightsDeviceLogic.MIN_DELAY_MS, LightsDeviceLogic.MAX_DELAY_MS)
	}

	fun canTrigger(pos: LightsPos, nowMs: Long, isUnpowered: Boolean): Boolean {
		if (pos !in LightsDeviceLogic.USEFUL_LEVERS || !isUnpowered) return false
		if (pos in pendingLevers) return false
		return nowMs >= nextClickAtMs
	}

	fun recordTriggerClick(pos: LightsPos, nowMs: Long, delayMs: Long) {
		pendingLevers[pos] = nowMs
		nextClickAtMs = nowMs + sampleDelayMs(delayMs)
	}

	fun recordManualClick(pos: LightsPos, nowMs: Long) {
		if (pos in LightsDeviceLogic.USEFUL_LEVERS) {
			pendingLevers[pos] = nowMs
		}
	}

	fun delayNextClick(nowMs: Long) {
		nextClickAtMs = maxOf(nextClickAtMs, nowMs + LightsDeviceLogic.MIN_DELAY_MS)
	}
}
