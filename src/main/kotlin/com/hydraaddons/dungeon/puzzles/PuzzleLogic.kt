package com.hydraaddons.dungeon.puzzles

import com.hydraaddons.dungeon.DungeonRoomGeometry
import com.hydraaddons.dungeon.GridVec
import java.util.Locale
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

object BlazeLogic {
	private val hpPattern = Regex("""^\[Lv\d+].+Blaze [\d,]+/([\d,]+)❤$""")

	fun parseBlazeMaxHp(unformattedName: String?): Int {
		if (unformattedName == null) return -1
		val match = hpPattern.find(unformattedName) ?: return -1
		return match.groupValues[1].replace(",", "").toIntOrNull() ?: -1
	}

	fun inside(center: GridVec, pos: GridVec): Boolean =
		abs(pos.x - center.x) <= DungeonRoomGeometry.HALF_ROOM && abs(pos.z - center.z) <= DungeonRoomGeometry.HALF_ROOM

	fun completeRoster(bodies: Int, labels: Int, hp: Map<Int, Int>): Boolean =
		bodies <= 10 && bodies == labels && hp.size == bodies && hp.values.toSet().size == bodies
}

object IcePathLogic {
	const val GRID_SIZE = 19
	const val MIN_OFFSET = -8

	data class GridPos(val x: Int, val z: Int)

	private val dirs = arrayOf(0 to -1, 0 to 1, -1 to 0, 1 to 0)

	fun solveBfs(grid: Array<IntArray>, start: GridPos): List<GridPos> {
		if (start.x !in 0 until GRID_SIZE || start.z !in 0 until GRID_SIZE) return emptyList()
		val queue = ArrayDeque<GridPos>()
		val parent = Array(GRID_SIZE) { arrayOfNulls<GridPos>(GRID_SIZE) }
		queue.addLast(start)
		parent[start.z][start.x] = start

		while (queue.isNotEmpty()) {
			val curr = queue.removeFirst()
			for ((dx, dz) in dirs) {
				val next = slide(grid, parent, curr, dx, dz) ?: continue
				queue.addLast(next)
				parent[next.z][next.x] = curr
				if (next.x == 7 && next.z == 18) {
					val path = ArrayDeque<GridPos>()
					var cur: GridPos? = next
					while (cur != null && cur != start) {
						path.addFirst(cur)
						cur = parent[cur.z][cur.x]
					}
					path.addFirst(start)
					return path.toList()
				}
			}
		}
		return emptyList()
	}

	private fun slide(grid: Array<IntArray>, parent: Array<Array<GridPos?>>, from: GridPos, dx: Int, dz: Int): GridPos? {
		var steps = 1
		while (true) {
			val nx = from.x + steps * dx
			val nz = from.z + steps * dz
			if (nx !in 0 until GRID_SIZE || nz !in 0 until GRID_SIZE || grid[nz][nx] == 1) break
			steps++
		}
		steps--
		if (steps == 0) return null
		val fx = from.x + steps * dx
		val fz = from.z + steps * dz
		return if (parent[fz][fx] != null) null else GridPos(fx, fz)
	}
}

object TicTacToeMinimax {
	const val UNPLAYED = '\u0000'
	private val winSets = arrayOf(
		intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8),
		intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8),
		intArrayOf(0, 4, 8), intArrayOf(6, 4, 2),
	)

	fun isWon(board: CharArray): Boolean = winSets.any { ws ->
		board[ws[0]] != UNPLAYED && board[ws[0]] == board[ws[1]] && board[ws[0]] == board[ws[2]]
	}

	fun findBestMoves(board: CharArray, player: Char, opponent: Char): List<Int> {
		val moves = availableMoves(board)
		if (moves.isEmpty()) return emptyList()
		val scores = LinkedHashMap<Int, Double>()
		var best = Double.NEGATIVE_INFINITY
		for (m in moves) {
			val sim = board.copyOf()
			sim[m] = player
			val score = minimax(sim, player, opponent, false, 1)
			scores[m] = score
			if (score > best) best = score
		}
		return scores.entries.filter { it.value >= best - 0.0001 }.map { it.key }
	}

	private fun availableMoves(board: CharArray): List<Int> {
		val out = ArrayList<Int>(9)
		for (i in board.indices) if (board[i] == UNPLAYED) out.add(i)
		return out
	}

	private fun minimax(board: CharArray, ai: Char, opp: Char, maximizing: Boolean, depth: Int): Double {
		val won = isWon(board)
		val moves = availableMoves(board)
		if (won || moves.isEmpty()) {
			return if (won) (if (!maximizing) 1.0 / depth else -1.0 / depth) else 0.0
		}
		if (maximizing) {
			var res = Double.NEGATIVE_INFINITY
			for (m in moves) {
				val sim = board.copyOf()
				sim[m] = ai
				res = maxOf(res, minimax(sim, ai, opp, false, depth + 1))
			}
			return res
		} else {
			var res = Double.POSITIVE_INFINITY
			for (m in moves) {
				val sim = board.copyOf()
				sim[m] = opp
				res = minOf(res, minimax(sim, ai, opp, true, depth + 1))
			}
			return res
		}
	}
}

class QuizTimerClock(private val nanoTime: () -> Long = System::nanoTime) {
	companion object {
		private const val TICK_NANOS = 50_000_000L
		private const val PING_GRACE_NANOS = 3L * TICK_NANOS
	}

	private var anchorNanos = nanoTime()
	private var anchorTick = 0L
	private var observedPing = false

	fun tick(): Long = tickAt(nanoTime())

	fun observePing() {
		val now = nanoTime()
		anchorTick = maxOf(anchorTick + 1L, tickAt(now))
		anchorNanos = now
		observedPing = true
	}

	private fun tickAt(now: Long): Long {
		val elapsed = (now - anchorNanos).coerceAtLeast(0L)
		return if (observedPing && elapsed < PING_GRACE_NANOS) anchorTick else anchorTick + elapsed / TICK_NANOS
	}

	fun reset() {
		anchorTick = 0L
		anchorNanos = nanoTime()
		observedPing = false
	}
}

class QuizSession {
	companion object {
		private const val SKYBLOCK_EPOCH_SECONDS = 1_560_276_000L
		private const val SKYBLOCK_YEAR_SECONDS = 446_400L
		private const val FIRST_ROUND_TICKS = 220L
		private const val NEXT_ROUND_TICKS = 100L
		private const val FIRST_HEADER_WINDOW_TICKS = 40L
		private val statueRegex = Regex("""^\[STATUE] Oruo the Omniscient(?: \(([1-3])/3\))?: *""")
		private val optionRegex = Regex("""[ⓐⓑⓒⒶⒷⒸ]""")
		private val whitespaceRegex = Regex("""\s+""")
		private val answeredRoundRegex = Regex("""[A-Za-z0-9_]{1,16} answered Question #[1-3] correctly!""")
		private const val VENDOR_QUESTION = "What is the name of the vendor in the Hub who sells stained"

		fun skyBlockYear(epochMillis: Long): Int =
			Math.floorDiv(Math.floorDiv(epochMillis, 1000L) - SKYBLOCK_EPOCH_SECONDS, SKYBLOCK_YEAR_SECONDS).toInt() + 1

		private fun optionIndex(marker: Char): Int = when (marker) {
			'ⓐ', 'Ⓐ' -> 0
			'ⓑ', 'Ⓑ' -> 1
			'ⓒ', 'Ⓒ' -> 2
			else -> -1
		}
	}

	data class Answer(val index: Int, val text: String) {
		fun displayText(): String = "${'A' + index} · $text"
	}

	private val options = arrayOfNulls<String>(3)
	private var expected: List<String> = emptyList()
	var answer: Answer? = null
		private set
	private var stage = 0
	private var unlockTick = -1L
	private var pendingVendorPrompt = false
	private var firstHeaderDeadline = -1L

	val inProgress: Boolean get() = stage != 0 || firstHeaderDeadline >= 0L

	fun observe(message: String, inQuizRoom: Boolean, serverTick: Long, epochMillis: Long): Answer? {
		val line = whitespaceRegex.replace(message, " ").trim()
		val statue = statueRegex.find(line)
		if (statue != null) {
			if (firstHeaderDeadline >= 0L) clearQuestion()
			val dialogue = line.substring(statue.range.last + 1)
			observeDialogue(dialogue, serverTick, epochMillis)
			return null
		}
		if (firstHeaderDeadline >= 0L || (stage == 0 && !inQuizRoom)) {
			return recoverFirstHint(line, serverTick, epochMillis)
		}
		if (line == VENDOR_QUESTION) {
			if (stage == 0) beginRound(1, -1L)
			clearQuestion()
			pendingVendorPrompt = true
			return null
		}
		if (pendingVendorPrompt) {
			if (line.isEmpty()) return null
			pendingVendorPrompt = false
			if (line == "glass?") {
				setQuestion("$VENDOR_QUESTION $line", epochMillis)
				return null
			}
		}
		if (line.isNotEmpty() && optionIndex(line[0]) >= 0) return observeOptions(line)
		if (line.endsWith("?") && ':' !in line && !line.startsWith("[")) {
			if (stage == 0) beginRound(1, -1L)
			setQuestion(line, epochMillis)
		}
		return null
	}

	private fun recoverFirstHint(line: String, tick: Long, epochMillis: Long): Answer? {
		if (firstHeaderDeadline >= 0L && tick > firstHeaderDeadline) clearQuestion()
		if (line == "Question #1" || line == "Question #2" || line == "Question #3") {
			clearQuestion()
			firstHeaderDeadline = tick + FIRST_HEADER_WINDOW_TICKS
			return null
		}
		if (firstHeaderDeadline < 0L || line.isEmpty()) return null
		if (expected.isEmpty()) {
			if (line == VENDOR_QUESTION) {
				pendingVendorPrompt = true
				return null
			}
			if (pendingVendorPrompt) {
				pendingVendorPrompt = false
				if (line == "glass?") {
					expected = PuzzleData.quizSolutions[VENDOR_QUESTION].orEmpty()
					return null
				}
			}
			expected = lookupSolution(line, epochMillis)
			if (expected.isEmpty()) clearQuestion()
			return null
		}
		if (optionIndex(line[0]) < 0) {
			clearQuestion()
			return null
		}
		val hint = observeOptions(line)
		if (hint != null) {
			firstHeaderDeadline = -1L
			if (stage == 0) stage = 1
		}
		return hint
	}

	private fun observeDialogue(dialogue: String, tick: Long, epochMillis: Long) {
		when {
			dialogue.startsWith("I am Oruo the Omniscient. I have lived many lives.") ->
				beginRound(1, tick + FIRST_ROUND_TICKS)
			dialogue.contains("2 questions left... Then you will have proven your worth to me!") ->
				beginRound(2, tick + NEXT_ROUND_TICKS)
			dialogue.contains("One more question!") ->
				beginRound(3, tick + NEXT_ROUND_TICKS)
			(dialogue.contains("answered the final question") && dialogue.endsWith("correctly!")) ||
				(dialogue.contains("answered") && dialogue.endsWith("incorrectly!")) -> reset()
			answeredRoundRegex.matches(dialogue) -> {
				unlockTick = -1L
				clearQuestion()
			}
			dialogue.endsWith("?") -> {
				if (stage == 0) beginRound(1, -1L)
				setQuestion(dialogue, epochMillis)
			}
		}
	}

	private fun beginRound(newStage: Int, newUnlockTick: Long) {
		stage = newStage
		unlockTick = newUnlockTick
		clearQuestion()
	}

	private fun setQuestion(question: String, epochMillis: Long) {
		clearQuestion()
		expected = lookupSolution(question, epochMillis)
	}

	private fun lookupSolution(question: String, epochMillis: Long): List<String> {
		if (question == "What SkyBlock year is it?") return listOf("Year ${skyBlockYear(epochMillis)}")
		if (question.startsWith(VENDOR_QUESTION)) return PuzzleData.quizSolutions[VENDOR_QUESTION].orEmpty()
		PuzzleData.quizSolutions[question]?.let { return it }
		for ((k, v) in PuzzleData.quizSolutions) {
			if (question.contains(k)) return v
		}
		return emptyList()
	}

	private fun observeOptions(line: String): Answer? {
		if (expected.isEmpty()) return null
		val matches = optionRegex.findAll(line).toList()
		if (matches.isEmpty()) return null
		for (i in matches.indices) {
			val start = matches[i].range.last + 1
			val end = if (i + 1 < matches.size) matches[i + 1].range.first else line.length
			val idx = optionIndex(line[matches[i].range.first])
			if (!setOption(idx, line.substring(start, end).trim())) return null
		}
		val resolved = resolveAnswer() ?: return null
		if (resolved == answer) return null
		answer = resolved
		return answer
	}

	private fun setOption(index: Int, text: String): Boolean {
		if (index !in 0..2 || text.isEmpty() || (options[index] != null && !options[index].equals(text, ignoreCase = true))) {
			clearQuestion()
			return false
		}
		options[index] = text
		return true
	}

	private fun resolveAnswer(): Answer? {
		if (options.any { it == null }) return null
		var matched: Answer? = null
		for (i in options.indices) {
			val text = options[i]!!
			if (expected.none { it.equals(text, ignoreCase = true) }) continue
			if (matched != null) return null
			matched = Answer(i, text)
		}
		return matched
	}

	fun reset() {
		beginRound(0, -1L)
	}

	private fun clearQuestion() {
		pendingVendorPrompt = false
		firstHeaderDeadline = -1L
		expected = emptyList()
		answer = null
		options.fill(null)
	}
}

object ThreeWeirdosLogic {
	val npcPattern = Regex("""\[NPC] (\w+): (.+)""")

	private val solutions = listOf(
		Regex("""The reward is not in my chest!"""),
		Regex("""At least one of them is lying, and the reward is not in .+'s chest.?"""),
		Regex("""My chest doesn't have the reward\. We are all telling the truth.?"""),
		Regex("""My chest has the reward and I'm telling the truth!"""),
		Regex("""The reward isn't in any of our chests.?"""),
		Regex("""Both of them are telling the truth\. Also, .+ has the reward in their chest.?"""),
	)

	private val wrong = listOf(
		Regex("""One of us is telling the truth!"""),
		Regex("""They are both telling the truth\. The reward isn't in .+'s chest\."""),
		Regex("""We are all telling the truth!"""),
		Regex(""".+ is telling the truth and the reward is in his chest\."""),
		Regex("""My chest doesn't have the reward\. At least one of the others is telling the truth!"""),
		Regex("""One of the others is lying\."""),
		Regex("""They are both telling the truth, the reward is in .+'s chest\."""),
		Regex("""They are both lying, the reward is in my chest!"""),
		Regex("""The reward is in my chest\."""),
		Regex("""The reward is not in my chest\. They are both lying\."""),
		Regex(""".+ is telling the truth\."""),
		Regex("""My chest has the reward\."""),
	)

	fun isSolutionText(text: String?): Boolean = text != null && solutions.any { it.matches(text) }

	fun isWrongText(text: String?): Boolean = text != null && wrong.any { it.matches(text) }
}

object TeleportMazeLogic {
	fun angleDiffDegrees(dx: Double, dz: Double, yaw: Float): Double {
		val rad = Math.toRadians(yaw.toDouble())
		val lookX = -sin(rad)
		val lookZ = cos(rad)
		val dist = hypot(dx, dz)
		if (dist < 1e-9) return 0.0
		val dot = ((lookX * (dx / dist)) + (lookZ * (dz / dist))).coerceIn(-1.0, 1.0)
		return Math.toDegrees(acos(dot))
	}
}

data class WaterBoardTimerLabel(val text: String, val rgb: Int) {
	companion object {
		private val ready = WaterBoardTimerLabel("CLICK", 0x55FF55)

		fun isServerTickPing(pingId: Int): Boolean = pingId != 0

		fun next(times: List<Double>, clicked: Int, waterLeverTick: Long, serverTick: Long): WaterBoardTimerLabel? {
			if (clicked >= times.size) return null
			val timeSeconds = times[clicked]
			val timeInTicks = (timeSeconds * 20.0).toInt()
			val remainingTicks = if (waterLeverTick == -1L) timeInTicks.toLong() else waterLeverTick + timeInTicks - serverTick
			if (remainingTicks <= 0L) return ready
			val seconds = if (waterLeverTick == -1L) timeSeconds else remainingTicks / 20.0
			val color = when {
				seconds < 2.0 -> 0xFF5555
				seconds < 6.0 -> 0xFFFF55
				else -> 0x55FF55
			}
			return WaterBoardTimerLabel(String.format(Locale.ROOT, "%.1fs", seconds), color)
		}
	}
}
