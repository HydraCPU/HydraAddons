package com.hydraaddons.dungeon.f7

import com.hydraaddons.dungeon.DungeonRunState
import com.hydraaddons.dungeon.DungeonSection
import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

enum class TerminalKind(
	val displayName: String,
	val gridCols: Int,
	val gridRows: Int,
	val slotCount: Int,
	val originCol: Int,
	val originRow: Int,
) {
	RED_GREEN("Red Green", 5, 3, 45, 2, 1),
	COLORS("Colors", 7, 4, 54, 1, 1),
	STARTS_WITH("Starts With", 7, 3, 45, 1, 1),
	RUBIX("Rubix", 3, 3, 45, 3, 1),
	NUMBERS("Numbers", 5, 2, 36, 2, 1),
	MELODY("Melody", 6, 3, 54, 0, 0),
}

data class TerminalSlotSnapshot(
	val itemPath: String,
	val cleanName: String,
	val count: Int,
	val glint: Boolean,
	val hasIntrinsicGlint: Boolean = false,
)

data class TerminalSolutionEntry(
	val slot: Int,
	val clicks: Int = 1,
	val orderCount: Int = 0,
)

data class TerminalPendingClick(val slot: Int, val rightClick: Boolean)

data class ScheduledMelodyClick(
	val containerId: Int,
	val slot: Int,
	val fireAtTick: Long,
	val fireAtMs: Long,
) {
	fun isReady(serverTick: Long, nowMs: Long): Boolean =
		serverTick >= fireAtTick && nowMs >= fireAtMs
}

class TerminalOpenTracker {
	private val loadingItems = HashMap<Int, TerminalSlotSnapshot>()
	var activeContainerId: Int = -1
		private set
	var pendingTitle: String = ""
		private set
	var pendingSlotCount: Int = 0
		private set
	var opened: Boolean = false
		private set
	var openStartedMs: Long = 0L
		private set

	fun reset() {
		loadingItems.clear()
		activeContainerId = -1
		pendingTitle = ""
		pendingSlotCount = 0
		opened = false
		openStartedMs = 0L
	}

	fun begin(containerId: Int, title: String, slotCount: Int, nowMs: Long) {
		reset()
		activeContainerId = containerId
		pendingTitle = title
		pendingSlotCount = slotCount
		openStartedMs = nowMs
	}

	fun isActive(containerId: Int): Boolean = activeContainerId >= 0 && containerId == activeContainerId

	fun onContent(
		containerId: Int,
		totalPacketSize: Int,
		containerSlots: Map<Int, TerminalSlotSnapshot>,
	): Boolean {
		if (!isActive(containerId) || opened) return false
		val limit = minOf(totalPacketSize, pendingSlotCount)
		for (slot in 0 until limit) {
			val snap = containerSlots[slot]
			if (snap != null) loadingItems[slot] = snap else loadingItems.remove(slot)
		}
		return pendingSlotCount > 0 && totalPacketSize == pendingSlotCount
	}

	fun onSetSlot(containerId: Int, slot: Int, snapshot: TerminalSlotSnapshot?): Boolean {
		if (!isActive(containerId) || opened) return false
		if (slot !in 0 until pendingSlotCount) return false
		if (snapshot != null) loadingItems[slot] = snapshot else loadingItems.remove(slot)
		return slot == pendingSlotCount - 1
	}

	fun shouldFallbackOpen(nowMs: Long, fallbackDelayMs: Long = 250L): Boolean =
		!opened && activeContainerId >= 0 && pendingSlotCount > 0 &&
			loadingItems.values.any { it.itemPath != "black_stained_glass_pane" } &&
			nowMs - openStartedMs >= fallbackDelayMs

	fun consumeOpenedItems(menuSnapshot: Map<Int, TerminalSlotSnapshot>): Map<Int, TerminalSlotSnapshot> {
		opened = true
		val merged = HashMap<Int, TerminalSlotSnapshot>(menuSnapshot.size + loadingItems.size)
		for ((slot, snap) in menuSnapshot) {
			if (slot in 0 until pendingSlotCount) merged[slot] = snap
		}
		for ((slot, snap) in loadingItems) {
			if (slot in 0 until pendingSlotCount) merged[slot] = snap
		}
		loadingItems.clear()
		return merged
	}
}

data class TerminalOverlayLayout(
	val renderScale: Float,
	val width: Float,
	val height: Float,
	val offsetX: Float,
	val offsetY: Float,
	val mouseX: Float,
	val mouseY: Float,
) {
	companion object {
		private const val REF_WIDTH = 960f
		private const val REF_HEIGHT = 540f
		const val SLOT_SIZE = 16f

		fun compute(
			guiScaledWidth: Int,
			guiScaledHeight: Int,
			screenWidth: Int,
			screenHeight: Int,
			mouseX: Double,
			mouseY: Double,
			menuScale: Float,
			cols: Int,
			rows: Int,
			gap: Float,
		): TerminalOverlayLayout {
			val guiW = guiScaledWidth.coerceAtLeast(1).toFloat()
			val guiH = guiScaledHeight.coerceAtLeast(1).toFloat()
			val refScale = minOf(guiW / REF_WIDTH, guiH / REF_HEIGHT).coerceAtLeast(0.01f)
			val refW = guiW / refScale
			val refH = guiH / refScale
			val uiScale = (3f * menuScale).coerceIn(0.6f, 12f)
			val screenW = refW / uiScale
			val screenH = refH / uiScale
			val width = cols * SLOT_SIZE + (cols - 1) * gap
			val height = rows * SLOT_SIZE + (rows - 1) * gap
			val offsetX = screenW * 0.5f - width * 0.5f
			val offsetY = screenH * 0.5f - height * 0.5f
			val resMouseX = (mouseX / screenWidth.coerceAtLeast(1) * refW).toFloat()
			val resMouseY = (mouseY / screenHeight.coerceAtLeast(1) * refH).toFloat()
			return TerminalOverlayLayout(
				renderScale = refScale * uiScale,
				width = width,
				height = height,
				offsetX = offsetX,
				offsetY = offsetY,
				mouseX = resMouseX / uiScale - offsetX,
				mouseY = resMouseY / uiScale - offsetY,
			)
		}
	}
}

object TerminalSolverModule {
	const val ID = "terminal_solver"
	const val AUTO = "auto"
	const val AUTO_RANDOM_DELAY = "auto_random_delay"
	const val AUTO_FIXED_DELAY = "auto_fixed_delay"
	const val AUTO_DELAY = "auto_delay"
	const val AUTO_OFFTICK = "auto_offtick"
	const val AUTO_CLICK_ORDER = "auto_click_order"
	const val AUTO_MELODY = "auto_melody"
	const val AUTO_MELODY_FC = "auto_melody_fc"
	const val AUTO_MELODY_SKIP = "auto_melody_skip"
	const val AUTO_MELODY_SKIP_MODE = "auto_melody_skip_mode"
	const val AUTO_MELODY_SKIP_FIRST = "auto_melody_skip_first"
	const val RED_GREEN = "red_green"
	const val COLORS = "colors"
	const val STARTS_WITH = "starts_with"
	const val RUBIX = "rubix"
	const val NUMBERS = "numbers"
	const val MELODY = "melody"
	const val SOUNDS = "sounds"
	const val SCALE = "scale"
	const val SLOT_GAP = "slot_gap"
	const val PADDING = "padding"
	const val SLOT_STYLE = "slot_style"
	const val FC_DELAY = "fc_delay"
	const val BREAK_TIMEOUT = "break_timeout"
	const val MAX_CPS = "max_cps"
	const val SHOW_NUMBERS = "show_numbers"
	const val SOLUTION_COLOR = "solution_color"
	const val POSITIVE_COLOR = "positive_color"
	const val NEGATIVE_COLOR = "negative_color"
	const val FIRST_COLOR = "first_color"
	const val SECOND_COLOR = "second_color"
	const val THIRD_COLOR = "third_color"
	const val MELODY_COLUMN_COLOR = "melody_column_color"
	const val MELODY_INDICATOR_COLOR = "melody_indicator_color"
	const val MELODY_WRONG_COLOR = "melody_wrong_color"
	const val BORDER_COLOR = "border_color"

	const val ORDER_NONE = 0
	const val ORDER_RANDOM = 1
	const val ORDER_HUMAN = 2
	const val ORDER_SKIZO = 3

	fun build() = GenericModule(
		id = ID,
		name = "Terminal Solver",
		description = "Custom Noamm-style overlay solver for all 6 F7/M7 terminals with optional Auto mode.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(AUTO, "Auto", false),
			SettingSpec.Toggle(AUTO_RANDOM_DELAY, "Random Delay", true),
			SettingSpec.Slider(AUTO_FIXED_DELAY, "Fixed Click Delay", 80.0, 500.0, 10.0, 150.0, "ms"),
			SettingSpec.Range(AUTO_DELAY, "Auto Click Delay", 80..500, 140..190, step = 5, unit = "ms"),
			SettingSpec.Toggle(AUTO_OFFTICK, "Auto Off-Tick Clicks", false),
			SettingSpec.Dropdown(AUTO_CLICK_ORDER, "Auto Click Order", listOf("None", "Random", "Human", "Skizo"), ORDER_HUMAN),
			SettingSpec.Toggle(AUTO_MELODY, "Auto Melody", true),
			SettingSpec.Toggle(AUTO_MELODY_FC, "Auto Melody FC Delay", true),
			SettingSpec.Toggle(AUTO_MELODY_SKIP, "Auto Melody Skip", false),
			SettingSpec.Dropdown(AUTO_MELODY_SKIP_MODE, "Melody Skip Mode", listOf("Edges", "All"), 0),
			SettingSpec.Toggle(AUTO_MELODY_SKIP_FIRST, "Melody Skip First Row", false),
			SettingSpec.Toggle(RED_GREEN, "Red-Green", true),
			SettingSpec.Toggle(COLORS, "Colors", true),
			SettingSpec.Toggle(STARTS_WITH, "Starts With", true),
			SettingSpec.Toggle(RUBIX, "Rubix", true),
			SettingSpec.Toggle(NUMBERS, "Numbers", true),
			SettingSpec.Toggle(MELODY, "Melody", true),
			SettingSpec.Toggle(SOUNDS, "Terminal Sounds", true),
			SettingSpec.Slider(SCALE, "Menu Scale", 0.25, 3.0, 0.05, 1.0, "x"),
			SettingSpec.Slider(SLOT_GAP, "Slot Gap", 0.0, 8.0, 0.5, 2.0, "px"),
			SettingSpec.Slider(PADDING, "Padding", 0.0, 12.0, 0.5, 4.0, "px"),
			SettingSpec.Dropdown(SLOT_STYLE, "Slot Style", listOf("Rect", "Bordered", "Button"), 1),
			SettingSpec.Slider(FC_DELAY, "First Click Delay", 350.0, 500.0, 10.0, 350.0, "ms"),
			SettingSpec.Slider(BREAK_TIMEOUT, "Break Timeout", 300.0, 800.0, 50.0, 500.0, "ms"),
			SettingSpec.Slider(MAX_CPS, "Drop Key Max CPS", 1.0, 20.0, 1.0, 15.0, "cps"),
			SettingSpec.Toggle(SHOW_NUMBERS, "Show Order Numbers", true),
			SettingSpec.Color(SOLUTION_COLOR, "Solution Color", 0x00FF55),
			SettingSpec.Color(POSITIVE_COLOR, "Rubix Positive (+)", 0x0072FF),
			SettingSpec.Color(NEGATIVE_COLOR, "Rubix Negative (-)", 0xCD0000),
			SettingSpec.Color(FIRST_COLOR, "Numbers 1st", 0x00FF55),
			SettingSpec.Color(SECOND_COLOR, "Numbers 2nd", 0xFFFF78),
			SettingSpec.Color(THIRD_COLOR, "Numbers 3rd", 0xC80000),
			SettingSpec.Color(MELODY_COLUMN_COLOR, "Melody Column", 0xFF00FF),
			SettingSpec.Color(MELODY_INDICATOR_COLOR, "Melody Indicator", 0xFF7400),
			SettingSpec.Color(MELODY_WRONG_COLOR, "Melody Wrong Row", 0xFF0000),
			SettingSpec.Color(BORDER_COLOR, "Border Color", 0xFFFFFF),
		),
	)
}

object HumanTerminalOrder {
	private const val NEIGHBOR_RADIUS_SQ = 20.0 * 20.0

	fun pick(
		solution: List<TerminalSolutionEntry>,
		kind: TerminalKind,
		orderMode: Int,
		lastSlot: Int?,
		random: Random = Random.Default,
	): TerminalSolutionEntry? {
		if (solution.isEmpty()) return null
		if (kind == TerminalKind.NUMBERS || orderMode == TerminalSolverModule.ORDER_NONE) {
			return solution.first()
		}
		if (orderMode == TerminalSolverModule.ORDER_RANDOM) {
			return solution[random.nextInt(solution.size)]
		}
		val anchor = lastSlot ?: (kind.slotCount / 2)
		val comparator = Comparator<TerminalSolutionEntry> { a, b ->
			val distCmp = distSq(a.slot, anchor).compareTo(distSq(b.slot, anchor))
			if (distCmp != 0) distCmp
			else neighbors(a.slot, solution).compareTo(neighbors(b.slot, solution))
		}
		val shuffled = solution.shuffled(random)
		return if (orderMode == TerminalSolverModule.ORDER_SKIZO) {
			shuffled.asReversed().maxWith(comparator)
		} else {
			shuffled.minWith(comparator)
		}
	}

	private fun neighbors(slot: Int, all: List<TerminalSolutionEntry>): Int =
		all.count { it.slot != slot && distSq(slot, it.slot) <= NEIGHBOR_RADIUS_SQ }

	private fun distSq(a: Int, b: Int): Double {
		val dx = ((a % 9) - (b % 9)) * 18.0
		val dy = ((a / 9) - (b / 9)) * 18.0
		return dx * dx + dy * dy
	}

	const val MIN_AUTO_CLICK_DELAY_MS = 80

	fun nextAutoDelayMs(
		randomDelay: Boolean,
		fixedDelayMs: Int,
		range: IntRange,
		random: Random = Random.Default,
	): Int = (if (randomDelay) sampleGaussianDelayMs(range, random) else fixedDelayMs).coerceAtLeast(MIN_AUTO_CLICK_DELAY_MS)

	fun sampleGaussianDelayMs(range: IntRange, random: Random = Random.Default): Int {
		val lo = range.first
		val hi = range.last
		if (lo >= hi) return lo
		val span = (hi - lo).toDouble()
		val mean = lo + span * 0.5
		val sigma = (span / 6.0).coerceAtLeast(1.0)
		val u1 = (1.0 - random.nextDouble()).coerceIn(1e-9, 1.0)
		val u2 = 1.0 - random.nextDouble()
		val z = sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
		return (mean + z * sigma).roundToInt().coerceIn(lo, hi)
	}
}

class TerminalSolverEngine {
	companion object {
		private val RED_GREEN_REGEX = Regex("""^Correct all the panes!$""")
		private val COLORS_REGEX = Regex("""^Select all the ([\w ]+) items!$""")
		private val STARTS_WITH_REGEX = Regex("""^What starts with: '(\w)'\?$""")
		private val RUBIX_REGEX = Regex("""^Change all to same color!$""")
		private val NUMBERS_REGEX = Regex("""^Click in order!$""")
		private val MELODY_REGEX = Regex("""^Click the button on time!$""")

		private val RUBIX_ORDER = listOf(
			"red_stained_glass_pane",
			"orange_stained_glass_pane",
			"yellow_stained_glass_pane",
			"green_stained_glass_pane",
			"blue_stained_glass_pane",
		)
		private val RUBIX_SLOTS = setOf(12, 13, 14, 21, 22, 23, 30, 31, 32)
		val MELODY_CLAY_SLOTS = listOf(16, 25, 34)
		const val MIN_CLICK_GAP_MS = 50L
		const val MIN_FC_DELAY_MS = 350

		fun scheduleMelodyClicks(
			containerId: Int,
			slots: List<Int>,
			baseServerTick: Long,
			nowMs: Long,
		): List<ScheduledMelodyClick> {
			if (slots.size <= 1) return emptyList()
			return (1 until slots.size).map { i ->
				ScheduledMelodyClick(
					containerId = containerId,
					slot = slots[i],
					fireAtTick = baseServerTick + i.toLong(),
					fireAtMs = nowMs + i.toLong() * MIN_CLICK_GAP_MS,
				)
			}
		}

		fun kindForTitle(rawTitle: String): TerminalKind? {
			val clean = DungeonRunState.stripFormatting(rawTitle).trim()
			return when {
				RED_GREEN_REGEX.matches(clean) -> TerminalKind.RED_GREEN
				COLORS_REGEX.matches(clean) -> TerminalKind.COLORS
				STARTS_WITH_REGEX.matches(clean) -> TerminalKind.STARTS_WITH
				RUBIX_REGEX.matches(clean) -> TerminalKind.RUBIX
				NUMBERS_REGEX.matches(clean) -> TerminalKind.NUMBERS
				MELODY_REGEX.matches(clean) -> TerminalKind.MELODY
				else -> null
			}
		}

		private fun colorPrefixes(colorName: String): Set<String> = when (colorName.uppercase().replace("SILVER", "LIGHT GRAY")) {
			"BLACK" -> setOf("black", "ink")
			"BLUE" -> setOf("blue", "lapis")
			"BROWN" -> setOf("brown", "cocoa")
			"WHITE" -> setOf("white", "bone", "wool")
			"GREEN" -> setOf("green", "cactus")
			"RED" -> setOf("red", "rose")
			"YELLOW" -> setOf("yellow", "dandelion")
			"LIGHT GRAY" -> setOf("silver", "light gray")
			else -> setOf(colorName.lowercase().replace('_', ' '))
		}
	}

	var activeKind: TerminalKind? = null
		private set
	var title: String = ""
		private set
	val solution = mutableListOf<TerminalSolutionEntry>()
	private val startsWithSolved = mutableSetOf<Int>()
	private val startsWithClicked = mutableSetOf<Int>()
	val clickedHistory = mutableListOf<TerminalPendingClick>()

	var melodyButtonRow: Int? = null
		private set
	var melodyCurrentCol: Int? = null
		private set
	var melodyCorrectCol: Int? = null
		private set

	private var openServerTick = 0L
	private var openWallMs = 0L
	private var fcDelayMs = 0
	private var totalInitialClicks = -1
	private var lastAutoClickedSlot: Int? = null
	private var humanAnchorSlot: Int? = null

	fun reset() {
		activeKind = null
		title = ""
		solution.clear()
		startsWithSolved.clear()
		startsWithClicked.clear()
		clickedHistory.clear()
		melodyButtonRow = null
		melodyCurrentCol = null
		melodyCorrectCol = null
		openServerTick = 0L
		openWallMs = 0L
		fcDelayMs = 0
		totalInitialClicks = -1
		lastAutoClickedSlot = null
		humanAnchorSlot = null
	}

	fun open(
		title: String,
		items: Map<Int, TerminalSlotSnapshot>,
		serverTick: Long,
		nowMs: Long,
		fcDelayMs: Int,
	): Boolean {
		val kind = kindForTitle(title) ?: return false
		reset()
		this.activeKind = kind
		this.title = DungeonRunState.stripFormatting(title).trim()
		this.openServerTick = serverTick
		this.openWallMs = nowMs
		this.fcDelayMs = fcDelayMs.coerceAtLeast(MIN_FC_DELAY_MS)
		if (kind == TerminalKind.MELODY) {
			for ((slot, snap) in items) {
				solve(items, slot, snap)
			}
		} else {
			solve(items, -1, null)
			totalInitialClicks = remainingClicks()
		}
		return true
	}

	fun isZeroTickWindow(serverTick: Long, nowMs: Long): Boolean =
		serverTick <= openServerTick || (nowMs - openWallMs) < MIN_CLICK_GAP_MS

	fun isFcDelayActive(serverTick: Long, nowMs: Long, includeMelodyBonus: Boolean = true): Boolean {
		val effectiveDelayMs = if (activeKind == TerminalKind.MELODY && includeMelodyBonus) {
			fcDelayMs + 150
		} else {
			fcDelayMs
		}
		if (effectiveDelayMs <= 0) return false
		val minTicks = effectiveDelayMs / 50L
		return (serverTick - openServerTick) < minTicks || (nowMs - openWallMs) < effectiveDelayMs
	}

	fun remainingClicks(): Int = when (activeKind) {
		TerminalKind.RUBIX -> solution.sumOf { abs(it.clicks) }
		TerminalKind.MELODY -> (3 - (melodyButtonRow ?: 0)).coerceAtLeast(0)
		else -> solution.size
	}

	fun maxClicks(): Int = when (activeKind) {
		TerminalKind.MELODY -> 3
		else -> totalInitialClicks.coerceAtLeast(0)
	}

	fun completedClicks(): Int = when (activeKind) {
		TerminalKind.MELODY -> (melodyButtonRow ?: 0).coerceIn(0, 3)
		else -> if (totalInitialClicks <= 0) 0 else (totalInitialClicks - remainingClicks()).coerceIn(0, totalInitialClicks)
	}

	fun progressSuffix(): String {
		if (activeKind != TerminalKind.MELODY) return ""
		val cur = melodyCurrentCol ?: return ""
		val cor = melodyCorrectCol ?: return ""
		return (0 until 5).joinToString("", " §7[", "§7]") { col ->
			when (col) {
				cur -> "§a="
				cor -> "§d="
				else -> "§8="
			}
		}
	}

	fun syncFromServer(items: Map<Int, TerminalSlotSnapshot>, updatedSlot: Int, updatedItem: TerminalSlotSnapshot?, replayPredictions: Boolean) {
		val kind = activeKind ?: return
		if (kind == TerminalKind.RUBIX && updatedSlot >= 0) return
		solve(items, updatedSlot, updatedItem)
		lastAutoClickedSlot = null
		if (replayPredictions && kind != TerminalKind.MELODY) {
			for (pending in clickedHistory) {
				applyPrediction(pending.slot, pending.rightClick)
			}
		}
	}

	fun clearPredictions() {
		clickedHistory.clear()
		startsWithClicked.clear()
		lastAutoClickedSlot = null
	}

	fun clearAutoLastSlot() {
		lastAutoClickedSlot = null
	}

	fun pickAutoClick(orderMode: Int, random: Random = Random.Default): TerminalPendingClick? {
		val kind = activeKind ?: return null
		if (kind == TerminalKind.MELODY) return null
		val entry = HumanTerminalOrder.pick(solution, kind, orderMode, humanAnchorSlot, random) ?: return null
		if (lastAutoClickedSlot == entry.slot && kind != TerminalKind.RUBIX) return null
		val click = clickForSlot(entry.slot) ?: return null
		lastAutoClickedSlot = click.slot
		humanAnchorSlot = click.slot
		return click
	}

	fun pickAutoMelodySlot(skipEnabled: Boolean, skipAll: Boolean, skipFirstRow: Boolean): List<Int> {
		if (activeKind != TerminalKind.MELODY) return emptyList()
		val cur = melodyCurrentCol ?: return emptyList()
		val cor = melodyCorrectCol ?: return emptyList()
		val row = melodyButtonRow ?: return emptyList()
		if (cur != cor) return emptyList()
		val actual = row * 9 + 16
		if (lastAutoClickedSlot == actual) return emptyList()
		lastAutoClickedSlot = actual
		val result = mutableListOf(actual)
		if (row >= 2 || !skipEnabled) return result
		if (!skipFirstRow && row == 0 && cur != 4) return result
		val canSkip = skipAll || cur == 0 || cur == 4
		if (!canSkip) return result
		if (row + 1 < MELODY_CLAY_SLOTS.size) result.add(actual + 9)
		if (row + 2 < MELODY_CLAY_SLOTS.size) result.add(actual + 18)
		return result
	}

	fun clickForSlot(slot: Int): TerminalPendingClick? {
		val kind = activeKind ?: return null
		return when (kind) {
			TerminalKind.NUMBERS -> solution.firstOrNull()?.takeIf { it.slot == slot }?.let { TerminalPendingClick(slot, false) }
			TerminalKind.RUBIX -> solution.firstOrNull { it.slot == slot }?.let { TerminalPendingClick(slot, it.clicks < 0) }
			TerminalKind.MELODY -> MELODY_CLAY_SLOTS.getOrNull(slot)?.let { TerminalPendingClick(it, false) }
			TerminalKind.STARTS_WITH -> {
				if (slot in startsWithSolved) null
				else solution.firstOrNull { it.slot == slot }?.let { TerminalPendingClick(slot, false) }
			}
			else -> solution.firstOrNull { it.slot == slot }?.let { TerminalPendingClick(slot, false) }
		}
	}

	fun predictClick(slot: Int, rightClick: Boolean) {
		val kind = activeKind ?: return
		if (kind == TerminalKind.MELODY) return
		if (kind == TerminalKind.STARTS_WITH) startsWithClicked.add(slot)
		clickedHistory.add(TerminalPendingClick(slot, rightClick))
		applyPrediction(slot, rightClick)
	}

	private fun applyPrediction(slot: Int, rightClick: Boolean) {
		val kind = activeKind ?: return
		if (kind == TerminalKind.RUBIX) {
			val idx = solution.indexOfFirst { it.slot == slot }
			if (idx < 0) return
			val entry = solution[idx]
			val next = entry.clicks + if (rightClick) 1 else -1
			if (next == 0) solution.removeAt(idx)
			else solution[idx] = entry.copy(clicks = next)
		} else {
			solution.removeAll { it.slot == slot }
		}
	}

	private fun solve(items: Map<Int, TerminalSlotSnapshot>, updatedSlot: Int, updatedItem: TerminalSlotSnapshot?) {
		val kind = activeKind ?: return
		solution.clear()
		when (kind) {
			TerminalKind.RED_GREEN -> {
				for ((slot, snap) in items) {
					if (snap.itemPath == "red_stained_glass_pane") {
						solution.add(TerminalSolutionEntry(slot))
					}
				}
			}
			TerminalKind.COLORS -> {
				val colorName = COLORS_REGEX.find(title)?.groupValues?.get(1) ?: return
				val prefixes = colorPrefixes(colorName)
				for ((slot, snap) in items) {
					if (snap.itemPath == "black_stained_glass_pane" || snap.glint) continue
					val lower = snap.cleanName.lowercase()
					if (prefixes.any { lower.startsWith(it) }) {
						solution.add(TerminalSolutionEntry(slot))
					}
				}
			}
			TerminalKind.STARTS_WITH -> {
				val letter = STARTS_WITH_REGEX.matchEntire(title)?.groupValues?.get(1)?.lowercase() ?: return
				if (updatedSlot >= 0 && startsWithClicked.remove(updatedSlot)) {
					startsWithSolved.add(updatedSlot)
				}
				for ((slot, snap) in items) {
					if (slot in startsWithSolved) continue
					if (!snap.cleanName.startsWith(letter, ignoreCase = true)) continue
					if (!snap.glint || snap.hasIntrinsicGlint) {
						solution.add(TerminalSolutionEntry(slot))
					}
				}
			}
			TerminalKind.RUBIX -> {
				val panes = items.filter { it.key in RUBIX_SLOTS && it.value.itemPath in RUBIX_ORDER }
				val costs = IntArray(5)
				for (targetIdx in 0 until 5) {
					for ((_, snap) in panes) {
						val curIdx = RUBIX_ORDER.indexOf(snap.itemPath)
						if (curIdx >= 0) {
							val dist = abs(targetIdx - curIdx)
							costs[targetIdx] += if (dist > 2) 5 - dist else dist
						}
					}
				}
				val origin = costs.indices.minByOrNull { costs[it] } ?: 0
				for ((slot, snap) in panes) {
					val curIdx = RUBIX_ORDER.indexOf(snap.itemPath)
					if (curIdx >= 0 && curIdx != origin) {
						var diff = origin - curIdx
						if (diff > 2) diff -= 5
						if (diff < -2) diff += 5
						solution.add(TerminalSolutionEntry(slot, clicks = diff))
					}
				}
			}
			TerminalKind.NUMBERS -> {
				items.entries
					.filter { it.value.itemPath == "red_stained_glass_pane" }
					.sortedBy { it.value.count }
					.forEach { (slot, snap) ->
						solution.add(TerminalSolutionEntry(slot, orderCount = snap.count))
					}
			}
			TerminalKind.MELODY -> {
				if (updatedItem?.itemPath == "magenta_stained_glass_pane") {
					if (updatedSlot in 1..5) {
						melodyCorrectCol = (updatedSlot % 9) - 1
					}
					return
				}
				if (updatedItem?.itemPath != "lime_stained_glass_pane") return
				val col = updatedSlot % 9
				val row = updatedSlot / 9
				if (col !in 1..5 || row !in 1..3) return
				val newCorrect = items.entries
					.firstOrNull { it.key in 1..5 && it.value.itemPath == "magenta_stained_glass_pane" }
					?.let { (it.key % 9) - 1 }
					?: items.entries
						.firstOrNull { it.value.itemPath == "magenta_stained_glass_pane" }
						?.let { (it.key % 9) - 1 }
				melodyButtonRow = row - 1
				melodyCurrentCol = col - 1
				if (newCorrect != null && newCorrect in 0..4) melodyCorrectCol = newCorrect
			}
		}
	}
}
