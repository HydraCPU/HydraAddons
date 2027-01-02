package com.hydraaddons.dungeon.f7

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.dungeon.DungeonRunState
import com.hydraaddons.gui.GuiController
import com.hydraaddons.util.monotonicMillis
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.HashedStack
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.lwjgl.glfw.GLFW
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object TerminalSolverService {
	private val state = requireNotNull(ModuleRegistry.state(TerminalSolverModule.ID))
	private val engine = TerminalSolverEngine()
	private val openTracker = TerminalOpenTracker()
	private val currentItems = HashMap<Int, TerminalSlotSnapshot>()
	private val scheduledMelodyClicks = ArrayList<ScheduledMelodyClick>()

	private var interactCooldown = 0

	private var lastClickMs = 0L
	private var lastDropMs = 0L
	private var lastAutoClickMs = 0L
	private var lastAutoClickTick = -1L
	private var nextAutoDelayMs = 150

	private var cachedMinCol: Int? = null
	private var cachedMinRow: Int? = null
	private var hoveredSlot: Int? = null

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		engine.reset()
		openTracker.reset()
		currentItems.clear()
		scheduledMelodyClicks.clear()
		interactCooldown = 0
		lastClickMs = 0L
		lastAutoClickMs = 0L
		lastAutoClickTick = -1L
		nextAutoDelayMs = 0
		cachedMinCol = null
		cachedMinRow = null
		hoveredSlot = null
	}

	private fun resetSessionOnly() {
		engine.reset()
		openTracker.reset()
		currentItems.clear()
		scheduledMelodyClicks.clear()
		lastClickMs = 0L
		lastAutoClickMs = 0L
		lastAutoClickTick = -1L
		nextAutoDelayMs = 0
		cachedMinCol = null
		cachedMinRow = null
		hoveredSlot = null
	}

	private fun isActiveContainerOpen(mc: Minecraft): Boolean {
		val containerId = openTracker.activeContainerId
		if (containerId < 0) return false
		val menu = mc.player?.containerMenu ?: return false
		return menu.containerId == containerId
	}

	fun onTerminalInteract(entity: Entity): Boolean {
		if (!state.enabled || F7HubService.f7Phase != 3) return false
		if (entity !is ArmorStand) return false
		val clean = DungeonRunState.stripFormatting(entity.displayName.string).trim()
		if (clean != "Inactive Terminal") return false
		if (interactCooldown > 0 || openTracker.activeContainerId >= 0) return true
		interactCooldown = 15
		return false
	}

	fun onOpenScreen(packet: ClientboundOpenScreenPacket) {
		if (!state.enabled || F7HubService.f7Phase != 3) return
		val title = DungeonRunState.stripFormatting(packet.title.string).trim()
		val kind = TerminalSolverEngine.kindForTitle(title)
		if (kind == null || !isKindEnabled(kind)) {
			resetSessionOnly()
			return
		}
		resetSessionOnly()
		val slotCount = when (packet.type) {
			MenuType.GENERIC_9x1 -> 9
			MenuType.GENERIC_9x2 -> 18
			MenuType.GENERIC_9x3 -> 27
			MenuType.GENERIC_9x4 -> 36
			MenuType.GENERIC_9x5 -> 45
			MenuType.GENERIC_9x6 -> 54
			MenuType.GENERIC_3x3 -> 9
			else -> kind.slotCount
		}
		openTracker.begin(packet.containerId, title, slotCount, monotonicMillis())
	}

	fun onContainerContent(mc: Minecraft, packet: ClientboundContainerSetContentPacket) {
		if (!state.enabled || !openTracker.isActive(packet.containerId())) return
		val items = packet.items()
		if (!openTracker.opened) {
			val limit = minOf(items.size, openTracker.pendingSlotCount)
			val slotMap = HashMap<Int, TerminalSlotSnapshot>(limit)
			for (slot in 0 until limit) {
				val stack = items[slot]
				if (!stack.isEmpty) slotMap[slot] = snapshotOf(stack)
			}
			if (openTracker.onContent(packet.containerId(), items.size, slotMap)) {
				finishContainerOpen(mc)
			}
			return
		}
		val kind = engine.activeKind ?: return
		val limitSlots = openTracker.pendingSlotCount.coerceAtLeast(kind.slotCount)
		val limit = minOf(items.size, limitSlots)
		currentItems.clear()
		for (slot in 0 until limit) {
			val stack = items[slot]
			if (!stack.isEmpty) currentItems[slot] = snapshotOf(stack)
		}
		engine.syncFromServer(currentItems, -1, null, replayPredictions = true)
	}

	fun onContainerSetSlot(mc: Minecraft, packet: ClientboundContainerSetSlotPacket) {
		if (!state.enabled || !openTracker.isActive(packet.containerId)) return
		val slot = packet.slot
		val item = packet.item
		if (!openTracker.opened) {
			val snap = if (item.isEmpty) null else snapshotOf(item)
			if (openTracker.onSetSlot(packet.containerId, slot, snap)) {
				finishContainerOpen(mc)
			}
			return
		}
		val kind = engine.activeKind ?: return
		val limitSlots = openTracker.pendingSlotCount.coerceAtLeast(kind.slotCount)
		if (slot !in 0 until limitSlots) return
		if (item.`is`(Items.STAINED_GLASS_PANE.black())) {
			if (kind == TerminalKind.MELODY) currentItems.remove(slot)
			return
		}
		if (kind == TerminalKind.RUBIX) return
		val menu = mc.player?.containerMenu
		if (menu != null && menu.containerId == openTracker.activeContainerId) {
			syncItemsFromMenu(menu.items, limitSlots)
		}
		val snap = if (item.isEmpty) null else snapshotOf(item)
		if (snap != null) currentItems[slot] = snap else currentItems.remove(slot)
		engine.syncFromServer(currentItems, slot, snap, replayPredictions = true)
	}

	private fun finishContainerOpen(mc: Minecraft) {
		val menuSnapshot = HashMap<Int, TerminalSlotSnapshot>()
		val menu = mc.player?.containerMenu
		if (menu != null && menu.containerId == openTracker.activeContainerId) {
			val limit = minOf(menu.items.size, openTracker.pendingSlotCount)
			for (i in 0 until limit) {
				val stack = menu.items[i]
				if (!stack.isEmpty) menuSnapshot[i] = snapshotOf(stack)
			}
		}
		currentItems.clear()
		currentItems.putAll(openTracker.consumeOpenedItems(menuSnapshot))
		engine.open(
			title = openTracker.pendingTitle,
			items = currentItems,
			serverTick = F7HubService.serverTick,
			nowMs = monotonicMillis(),
			fcDelayMs = state.number(TerminalSolverModule.FC_DELAY).roundToInt(),
		)
		cachedMinCol = null
		cachedMinRow = null
		hoveredSlot = null
		nextAutoDelayMs = 0
		lastAutoClickMs = 0L
		lastAutoClickTick = -1L
	}

	fun onContainerClose(packet: ClientboundContainerClosePacket) {
		if (openTracker.isActive(packet.containerId)) {
			resetSessionOnly()
		}
	}

	fun tick(mc: Minecraft) {
		if (openTracker.activeContainerId < 0) return
		if (!isActiveContainerOpen(mc)) {
			if (openTracker.opened || monotonicMillis() - openTracker.openStartedMs > 500L) {
				resetSessionOnly()
			}
		}
	}

	fun onFrameRender(mc: Minecraft) {
		if (!state.enabled || !state.bool(TerminalSolverModule.AUTO) || !state.bool(TerminalSolverModule.AUTO_OFFTICK)) return
		runAutoNonMelody(mc, offtick = true)
	}

	fun onServerTick(mc: Minecraft) {
		if (interactCooldown > 0) interactCooldown--
		if (openTracker.activeContainerId >= 0 && !openTracker.opened) {
			val now = monotonicMillis()
			if (!isActiveContainerOpen(mc)) {
				if (now - openTracker.openStartedMs > 500L) resetSessionOnly()
				return
			}
			if (openTracker.shouldFallbackOpen(now)) {
				finishContainerOpen(mc)
			} else {
				return
			}
		}
		val kind = engine.activeKind ?: return
		if (!isActiveContainerOpen(mc)) {
			resetSessionOnly()
			return
		}
		processBreakTimeout(mc, kind)
		processScheduledMelodyClicks(mc)
		if (state.bool(TerminalSolverModule.AUTO)) {
			if (!state.bool(TerminalSolverModule.AUTO_OFFTICK)) {
				runAutoNonMelody(mc, offtick = false)
			}
			runAutoMelody(mc)
		}
	}

	private fun processBreakTimeout(mc: Minecraft, kind: TerminalKind) {
		if (lastClickMs <= 0L || kind == TerminalKind.MELODY) return
		val timeoutMs = state.number(TerminalSolverModule.BREAK_TIMEOUT).roundToLong().coerceIn(300L, 800L)
		val now = monotonicMillis()
		if (now - lastClickMs < timeoutMs) return
		val menu = mc.player?.containerMenu ?: return
		if (menu.containerId != openTracker.activeContainerId) return
		syncItemsFromMenu(menu.items, openTracker.pendingSlotCount.coerceAtLeast(kind.slotCount))
		engine.clearPredictions()
		engine.syncFromServer(currentItems, -1, null, replayPredictions = false)
		lastClickMs = now
	}

	private fun runAutoNonMelody(mc: Minecraft, offtick: Boolean) {
		if (GuiController.isOpen() || !isActiveContainerOpen(mc) || mc.connection == null) return
		val kind = engine.activeKind ?: return
		if (kind == TerminalKind.MELODY || !isKindEnabled(kind)) return
		if (engine.solution.isEmpty()) return
		val now = monotonicMillis()
		val serverTick = F7HubService.serverTick
		if (engine.isZeroTickWindow(serverTick, now)) return
		if (engine.isFcDelayActive(serverTick, now)) return
		if (lastAutoClickTick == serverTick) return
		val requiredGapMs = nextAutoDelayMs.coerceAtLeast(HumanTerminalOrder.MIN_AUTO_CLICK_DELAY_MS)
		if (lastAutoClickMs > 0L && now - lastAutoClickMs < requiredGapMs) return
		val click = engine.pickAutoClick(state.int(TerminalSolverModule.AUTO_CLICK_ORDER)) ?: return
		if (!sendTerminalClick(mc, click, now)) return
		lastAutoClickMs = now
		lastAutoClickTick = serverTick
		nextAutoDelayMs = HumanTerminalOrder.nextAutoDelayMs(
			randomDelay = state.bool(TerminalSolverModule.AUTO_RANDOM_DELAY),
			fixedDelayMs = state.number(TerminalSolverModule.AUTO_FIXED_DELAY).roundToInt(),
			range = state.range(TerminalSolverModule.AUTO_DELAY),
		)
	}

	private fun runAutoMelody(mc: Minecraft) {
		if (GuiController.isOpen() || !isActiveContainerOpen(mc) || mc.connection == null) return
		if (engine.activeKind != TerminalKind.MELODY || !state.bool(TerminalSolverModule.AUTO_MELODY)) return
		val now = monotonicMillis()
		val serverTick = F7HubService.serverTick
		if (engine.isZeroTickWindow(serverTick, now)) return
		if (engine.isFcDelayActive(serverTick, now, includeMelodyBonus = state.bool(TerminalSolverModule.AUTO_MELODY_FC))) return
		if (lastAutoClickTick == serverTick) return
		if (lastAutoClickMs > 0L && now - lastAutoClickMs < 250L) return
		val slots = engine.pickAutoMelodySlot(
			skipEnabled = state.bool(TerminalSolverModule.AUTO_MELODY_SKIP),
			skipAll = state.int(TerminalSolverModule.AUTO_MELODY_SKIP_MODE) == 1,
			skipFirstRow = state.bool(TerminalSolverModule.AUTO_MELODY_SKIP_FIRST),
		)
		if (slots.isEmpty()) return
		if (!sendTerminalClick(mc, TerminalPendingClick(slots[0], false), now)) return
		lastAutoClickMs = now
		lastAutoClickTick = serverTick
		val containerId = openTracker.activeContainerId
		scheduledMelodyClicks.addAll(TerminalSolverEngine.scheduleMelodyClicks(containerId, slots, serverTick, now))
	}

	private fun processScheduledMelodyClicks(mc: Minecraft) {
		if (scheduledMelodyClicks.isEmpty()) return
		val tick = F7HubService.serverTick
		val now = monotonicMillis()
		val it = scheduledMelodyClicks.iterator()
		while (it.hasNext()) {
			val item = it.next()
			if (!openTracker.isActive(item.containerId) || engine.activeKind != TerminalKind.MELODY) {
				it.remove()
				continue
			}
			if (item.isReady(tick, now)) {
				it.remove()
				if (sendTerminalClick(mc, TerminalPendingClick(item.slot, false), now)) {
					lastAutoClickTick = tick
				}
				return
			}
		}
	}

	fun onServerSound(packet: ClientboundSoundPacket): Boolean {
		if (!state.enabled || !state.bool(TerminalSolverModule.SOUNDS) || engine.activeKind == null) return false
		return packet.sound.value() === SoundEvents.NOTE_BLOCK_PLING.value() && packet.volume == 8f && packet.pitch > 4.0f
	}

	fun isCustomMenuActive(screen: AbstractContainerScreen<*>): Boolean {
		if (!state.enabled || F7HubService.f7Phase != 3 || !openTracker.opened) return false
		val kind = engine.activeKind ?: return false
		if (!isKindEnabled(kind)) return false
		return openTracker.isActive(screen.menu.containerId)
	}

	private fun isAutoHandlingCurrent(): Boolean {
		if (!state.bool(TerminalSolverModule.AUTO)) return false
		val kind = engine.activeKind ?: return false
		return if (kind == TerminalKind.MELODY) state.bool(TerminalSolverModule.AUTO_MELODY) else isKindEnabled(kind)
	}

	fun renderCustomMenu(
		screen: AbstractContainerScreen<*>,
		graphics: GuiGraphicsExtractor,
		mouseX: Int,
		mouseY: Int,
	): Boolean {
		if (!isCustomMenuActive(screen)) return false
		val kind = engine.activeKind ?: return false
		val mc = Minecraft.getInstance()
		val gap = state.number(TerminalSolverModule.SLOT_GAP).toFloat().coerceIn(0f, 8f)
		val pad = state.number(TerminalSolverModule.PADDING).toFloat().coerceIn(0f, 12f)
		val slotSize = TerminalOverlayLayout.SLOT_SIZE

		val solutionSlots = engine.solution.map { it.slot }
		val minCol = if (kind == TerminalKind.MELODY) 0 else {
			val base = cachedMinCol ?: kind.originCol.also { cachedMinCol = it }
			if (solutionSlots.isEmpty()) base else minOf(base, solutionSlots.minOf { it % 9 }).also { cachedMinCol = it }
		}
		val minRow = if (kind == TerminalKind.MELODY) 0 else {
			val base = cachedMinRow ?: kind.originRow.also { cachedMinRow = it }
			if (solutionSlots.isEmpty()) base else minOf(base, solutionSlots.minOf { it / 9 }).also { cachedMinRow = it }
		}
		val actualCols = if (kind == TerminalKind.MELODY || solutionSlots.isEmpty()) kind.gridCols else maxOf(kind.gridCols, solutionSlots.maxOf { it % 9 } - minCol + 1)
		val actualRows = if (kind == TerminalKind.MELODY || solutionSlots.isEmpty()) kind.gridRows else maxOf(kind.gridRows, solutionSlots.maxOf { it / 9 } - minRow + 1)

		val layout = TerminalOverlayLayout.compute(
			guiScaledWidth = mc.window.guiScaledWidth,
			guiScaledHeight = mc.window.guiScaledHeight,
			screenWidth = mc.window.screenWidth,
			screenHeight = mc.window.screenHeight,
			mouseX = mc.mouseHandler.xpos(),
			mouseY = mc.mouseHandler.ypos(),
			menuScale = state.number(TerminalSolverModule.SCALE).toFloat(),
			cols = actualCols,
			rows = actualRows,
			gap = gap,
		)
		val width = layout.width
		val height = layout.height
		val mx = layout.mouseX
		val my = layout.mouseY

		fun slotPos(slot: Int): Pair<Float, Float> {
			val col = slot % 9 - minCol
			val row = slot / 9 - minRow
			return col * (slotSize + gap) to row * (slotSize + gap)
		}

		hoveredSlot = if (kind == TerminalKind.MELODY) {
			null
		} else if (mx < 0f || my < 0f || mx >= width || my >= height) {
			null
		} else {
			val cell = slotSize + gap
			val col = (mx / cell).toInt() + minCol
			val row = (my / cell).toInt() + minRow
			if (col !in minCol until (minCol + actualCols) || row !in minRow until (minRow + actualRows)) null
			else row * 9 + col
		}

		val style = state.int(TerminalSolverModule.SLOT_STYLE)
		val borderRgb = state.int(TerminalSolverModule.BORDER_COLOR) and 0xFFFFFF
		val solutionRgb = state.int(TerminalSolverModule.SOLUTION_COLOR) and 0xFFFFFF

		graphics.pose().pushMatrix()
		try {
			graphics.pose().scale(layout.renderScale, layout.renderScale)
			graphics.pose().translate(layout.offsetX, layout.offsetY)

			val bgX1 = (-pad).roundToInt()
			val bgY1 = (-pad).roundToInt()
			val bgX2 = (width + pad).roundToInt()
			val bgY2 = (height + pad).roundToInt()
			graphics.fill(bgX1, bgY1, bgX2, bgY2, (165 shl 24) or 0x101218)
			drawBorder(graphics, bgX1, bgY1, bgX2, bgY2, (0xE0 shl 24) or borderRgb)

			graphics.pose().pushMatrix()
			graphics.pose().translate(width * 0.5f, -13f - pad)
			graphics.pose().scale(1.1f, 1.1f)
			graphics.centeredText(mc.font, kind.displayName, 0, 0, 0xFFFFFFFF.toInt())
			graphics.pose().popMatrix()

			if (kind == TerminalKind.MELODY) {
				renderMelody(graphics, kind, slotSize, gap, solutionRgb, style, ::slotPos, mx, my)
			} else {
				val entries = engine.solution.toList()
				for (i in entries.indices) {
					val entry = entries[i]
					val (sx, sy) = slotPos(entry.slot)
					when (kind) {
						TerminalKind.NUMBERS -> {
							if (i > 2) continue
							val rgb = when (i) {
								0 -> state.int(TerminalSolverModule.FIRST_COLOR)
								1 -> state.int(TerminalSolverModule.SECOND_COLOR)
								else -> state.int(TerminalSolverModule.THIRD_COLOR)
							} and 0xFFFFFF
							drawSlot(graphics, sx, sy, slotSize, slotSize, rgb, style, entry.slot == hoveredSlot)
							if (state.bool(TerminalSolverModule.SHOW_NUMBERS)) {
								drawSlotText(mc, graphics, entry.orderCount.toString(), sx, sy)
							}
						}
						TerminalKind.RUBIX -> {
							val rgb = (if (entry.clicks > 0) state.int(TerminalSolverModule.POSITIVE_COLOR) else state.int(TerminalSolverModule.NEGATIVE_COLOR)) and 0xFFFFFF
							drawSlot(graphics, sx, sy, slotSize, slotSize, rgb, style, entry.slot == hoveredSlot)
							drawSlotText(mc, graphics, entry.clicks.toString(), sx, sy)
						}
						else -> {
							drawSlot(graphics, sx, sy, slotSize, slotSize, solutionRgb, style, entry.slot == hoveredSlot)
						}
					}
				}
			}
		} finally {
			graphics.pose().popMatrix()
		}
		return true
	}

	private fun renderMelody(
		graphics: GuiGraphicsExtractor,
		kind: TerminalKind,
		slotSize: Float,
		gap: Float,
		solutionRgb: Int,
		style: Int,
		slotPos: (Int) -> Pair<Float, Float>,
		mx: Float,
		my: Float,
	) {
		val correctCol = engine.melodyCorrectCol ?: return
		val currentCol = engine.melodyCurrentCol ?: return
		val buttonRow = engine.melodyButtonRow ?: return
		val colH = kind.gridRows * slotSize + (kind.gridRows - 1) * gap
		val (cx, cy) = slotPos(correctCol)
		val (ix, iy) = slotPos(buttonRow * 9 + currentCol)
		val colRgb = state.int(TerminalSolverModule.MELODY_COLUMN_COLOR) and 0xFFFFFF
		val indRgb = state.int(TerminalSolverModule.MELODY_INDICATOR_COLOR) and 0xFFFFFF
		val wrongRgb = state.int(TerminalSolverModule.MELODY_WRONG_COLOR) and 0xFFFFFF

		drawSlot(graphics, cx, cy, slotSize, colH, colRgb, style, false)
		drawSlot(graphics, ix, iy, slotSize, slotSize, indRgb, style, false)

		for (row in 0 until kind.gridRows) {
			val (bx, by) = slotPos(row * 9 + (kind.gridCols - 1))
			val hovered = mx in bx..(bx + slotSize) && my in by..(by + slotSize)
			if (hovered) hoveredSlot = row
			val rgb = if (row == buttonRow) solutionRgb else wrongRgb
			drawSlot(graphics, bx, by, slotSize, slotSize, rgb, style, hovered)
		}
	}

	fun onMouseClick(screen: AbstractContainerScreen<*>, event: MouseButtonEvent): Boolean {
		if (!isCustomMenuActive(screen)) return false
		if (isAutoHandlingCurrent()) return true
		triggerHoveredClick(Minecraft.getInstance())
		return true
	}

	fun onKeyPressed(screen: AbstractContainerScreen<*>, event: KeyEvent): Boolean {
		if (!isCustomMenuActive(screen)) return false
		val mc = Minecraft.getInstance()
		if (event.input() == GLFW.GLFW_KEY_ESCAPE || mc.options.keyInventory.matches(event)) {
			resetSessionOnly()
			return false
		}
		if (isAutoHandlingCurrent()) return true
		if (!mc.options.keyDrop.matches(event)) return true
		val now = monotonicMillis()
		val maxCps = state.number(TerminalSolverModule.MAX_CPS).roundToInt().coerceIn(1, 20)
		if (now - lastDropMs < 1000L / maxCps) return true
		lastDropMs = now
		triggerHoveredClick(mc)
		return true
	}

	private fun triggerHoveredClick(mc: Minecraft) {
		val now = monotonicMillis()
		if (engine.isFcDelayActive(F7HubService.serverTick, now, includeMelodyBonus = false)) return
		val slot = hoveredSlot ?: return
		val click = engine.clickForSlot(slot) ?: return
		sendTerminalClick(mc, click, now)
	}

	private fun sendTerminalClick(mc: Minecraft, click: TerminalPendingClick, now: Long): Boolean {
		val connection = mc.connection ?: return false
		val menu = mc.player?.containerMenu ?: return false
		val containerId = openTracker.activeContainerId
		if (containerId < 0 || menu.containerId != containerId) return false
		if (click.slot !in 0 until menu.slots.size) return false
		val stateId = menu.stateId

		val buttonNum: Byte = if (click.rightClick) 1 else 2
		val input = if (click.rightClick) ContainerInput.PICKUP else ContainerInput.CLONE
		engine.predictClick(click.slot, click.rightClick)
		connection.send(
			ServerboundContainerClickPacket(
				containerId,
				stateId,
				click.slot.toShort(),
				buttonNum,
				input,
				Int2ObjectOpenHashMap(),
				HashedStack.create(ItemStack.EMPTY, connection.decoratedHashOpsGenenerator()),
			)
		)
		if (engine.activeKind != TerminalKind.MELODY) lastClickMs = now
		if (state.bool(TerminalSolverModule.SOUNDS)) {
			mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 1.0f, 0.7f))
		}
		return true
	}

	private fun drawSlot(
		graphics: GuiGraphicsExtractor,
		x: Float,
		y: Float,
		w: Float,
		h: Float,
		rgb: Int,
		style: Int,
		hovered: Boolean,
	) {
		val x1 = x.roundToInt()
		val y1 = y.roundToInt()
		val x2 = (x + w).roundToInt()
		val y2 = (y + h).roundToInt()
		val fillAlpha = if (hovered) 205 else 155
		when (style) {
			0 -> graphics.fill(x1, y1, x2, y2, (fillAlpha shl 24) or rgb)
			1 -> {
				graphics.fill(x1, y1, x2, y2, ((if (hovered) 110 else 60) shl 24) or rgb)
				drawBorder(graphics, x1, y1, x2, y2, (0xFF shl 24) or rgb)
			}
			else -> {
				graphics.fill(x1, y1, x2, y2, (fillAlpha shl 24) or rgb)
				graphics.fill(x1, y1, x2, y1 + 1, (0x70 shl 24) or 0xFFFFFF)
				graphics.fill(x1, y2 - 1, x2, y2, (0x80 shl 24) or 0x000000)
			}
		}
	}

	private fun drawBorder(graphics: GuiGraphicsExtractor, x1: Int, y1: Int, x2: Int, y2: Int, argb: Int) {
		graphics.fill(x1, y1, x2, y1 + 1, argb)
		graphics.fill(x1, y2 - 1, x2, y2, argb)
		graphics.fill(x1, y1, x1 + 1, y2, argb)
		graphics.fill(x2 - 1, y1, x2, y2, argb)
	}

	private fun drawSlotText(mc: Minecraft, graphics: GuiGraphicsExtractor, text: String, sx: Float, sy: Float) {
		val cx = (sx + 8f).roundToInt()
		val cy = (sy + 4f).roundToInt()
		graphics.centeredText(mc.font, text, cx, cy, 0xFFFFFFFF.toInt())
	}

	private fun syncItemsFromMenu(menuItems: List<ItemStack>, slotCount: Int) {
		currentItems.clear()
		val limit = minOf(menuItems.size, slotCount)
		for (i in 0 until limit) {
			val stack = menuItems[i]
			if (!stack.isEmpty) currentItems[i] = snapshotOf(stack)
		}
	}

	private fun snapshotOf(stack: ItemStack): TerminalSlotSnapshot {
		val item = stack.item
		val path = BuiltInRegistries.ITEM.getKey(item).path
		val clean = DungeonRunState.stripFormatting(stack.hoverName.string).trim()
		val intrinsic = item.components().has(DataComponents.ENCHANTMENT_GLINT_OVERRIDE) || item === Items.GOLDEN_APPLE
		return TerminalSlotSnapshot(path, clean, stack.count, stack.hasFoil(), intrinsic)
	}

	private fun isKindEnabled(kind: TerminalKind): Boolean = when (kind) {
		TerminalKind.RED_GREEN -> state.bool(TerminalSolverModule.RED_GREEN)
		TerminalKind.COLORS -> state.bool(TerminalSolverModule.COLORS)
		TerminalKind.STARTS_WITH -> state.bool(TerminalSolverModule.STARTS_WITH)
		TerminalKind.RUBIX -> state.bool(TerminalSolverModule.RUBIX)
		TerminalKind.NUMBERS -> state.bool(TerminalSolverModule.NUMBERS)
		TerminalKind.MELODY -> state.bool(TerminalSolverModule.MELODY)
	}
}
