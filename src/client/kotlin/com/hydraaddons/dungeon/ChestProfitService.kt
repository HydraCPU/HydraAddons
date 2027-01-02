package com.hydraaddons.dungeon

import com.google.gson.JsonParser
import com.hydraaddons.ModuleRegistry
import com.hydraaddons.gui.GuiController
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.gui.HudPanelSource
import com.hydraaddons.gui.UiErrors
import com.hydraaddons.module.HudPosition
import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.util.skyBlockItemId
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.StainedGlassPaneBlock
import org.lwjgl.glfw.GLFW
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.EnumMap
import java.util.Locale
import java.util.Optional
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.roundToInt

object ChestProfitService : HudPanelSource {
	private const val REFRESH_MS = 600_000L
	private const val BAZAAR_URL = "https://api.hypixel.net/v2/skyblock/bazaar"
	private const val ITEMS_URL = "https://api.hypixel.net/v2/resources/skyblock/items"
	private const val LOWEST_BIN_PRIMARY = "https://lb.noamm.org/lowestbins"
	private const val LOWEST_BIN_FALLBACK = "https://lb.tricked.dev/lowestbins"

	private val state = requireNotNull(ModuleRegistry.state(ChestProfitModule.ID))
	private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()
	private val fetching = AtomicBoolean(false)
	private val sequenceProfits = EnumMap<DungeonChestType, Long>(DungeonChestType::class.java)
	private val featherStack by lazy { ItemStack(Items.FEATHER) }
	private var croesusCache: List<CroesusChestResult> = emptyList()
	private var lastVersion = -1L

	@Volatile private var prices = MarketPriceSnapshot()
	@Volatile private var lastAttemptAt = 0L
	@Volatile override var panel: HudPanel = ChestProfitPanel.buildEditorStub(state)
		private set

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		sequenceProfits.clear()
		croesusCache = emptyList()
		syncEditorStub()
	}

	fun tick(mc: Minecraft) {
		syncEditorStub()
		if (!state.enabled) return
		ensurePricesFresh()
	}

	fun onSlotPre(screen: AbstractContainerScreen<*>, graphics: GuiGraphicsExtractor, slot: Slot): Boolean {
		if (!state.enabled || screen !is ContainerScreen) return false
		val title = DungeonRunState.stripFormatting(screen.title.string)

		if (state.bool(ChestProfitModule.CROESUS_PROFIT) && ChestProfitLogic.isCroesusFloorTitle(title)) {
			val results = scanCroesusFloor(screen)
			croesusCache = results
			for (i in 0 until minOf(2, results.size)) {
				val entry = results[i]
				if (entry.profit < 0L || entry.slot != slot.index) continue
				val color = if (i == 0) 0x8055FF55.toInt() else 0x80007700.toInt()
				graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, color)
			}
			return false
		}

		if (ChestProfitLogic.isCroesusMenuTitle(title)) {
			val stack = slot.item
			if (stack.isEmpty || stack.item !== Items.PLAYER_HEAD) return false
			val name = DungeonRunState.stripFormatting(stack.hoverName.string)
			if (name != "The Catacombs" && name != "Master Mode The Catacombs") return false
			val cleanLore = stack.get(DataComponents.LORE)?.lines()?.map { DungeonRunState.stripFormatting(it.string) }.orEmpty()
			if (cleanLore.isEmpty()) return false

			if (state.bool(ChestProfitModule.CROESUS_HIGHLIGHT)) {
				var highlightColor: Int? = null
				for (line in cleanLore) {
					when {
						line == "No more chests to open!" -> {
							if (state.bool(ChestProfitModule.HIDE_OPENED)) return true
							highlightColor = 0x64FF5555
							break
						}
						line == "No chests opened yet!" -> {
							highlightColor = 0x6455FF55
							break
						}
						line.startsWith("Opened Chest: ") -> {
							highlightColor = 0x64FFFF55
							break
						}
					}
				}
				if (highlightColor != null) {
					graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, highlightColor)
				}
			}

			if (state.bool(ChestProfitModule.CROESUS_KISMET) && cleanLore.none { it.contains("Kismet Feather") }) {
				graphics.pose().pushMatrix()
				try {
					graphics.pose().scale(0.7f, 0.7f)
					graphics.pose().translate((slot.x + 7) / 0.7f, (slot.y + 7) / 0.7f)
					graphics.item(featherStack, 0, 0)
				} finally {
					graphics.pose().popMatrix()
				}
			}
		}

		return false
	}

	fun onSlotClick(screen: AbstractContainerScreen<*>, slot: Slot?, slotId: Int): Boolean {
		if (!state.enabled || screen !is ContainerScreen) return false
		val effectiveSlot = slot?.index ?: slotId
		if (effectiveSlot != 50) return false
		val chestType = DungeonChestType.fromTitle(screen.title.string) ?: return false
		val threshold = state.number(ChestProfitModule.REROLL_VALUE).toInt()
		if (threshold <= 0) return false

		val mc = Minecraft.getInstance()
		val win = mc.window.handle()
		val ctrlDown = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_CONTROL) == GLFW.GLFW_PRESS ||
			GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_CONTROL) == GLFW.GLFW_PRESS
		val evaluation = evaluateRewardChest(screen, chestType) ?: return false
		val rerollItem = screen.menu.container.getItem(50)
		val rerollLore = rerollItem.get(DataComponents.LORE)?.lines()?.map { it.string }.orEmpty()
		if (!ChestProfitLogic.shouldBlockReroll(evaluation.profit, threshold, ctrlDown, rerollLore)) return false
		mc.player?.sendSystemMessage(Component.literal("§c[HydraAddons] Blocked chest reroll (${ChestProfitLogic.formatCoins(evaluation.profit, signed = true)}). Hold CTRL to override."))
		return true
	}

	fun render(
		screen: AbstractContainerScreen<*>,
		graphics: GuiGraphicsExtractor,
		leftPos: Int,
		topPos: Int,
		imageWidth: Int,
		imageHeight: Int,
	) {
		if (!state.enabled || screen !is ContainerScreen) return
		ensurePricesFresh()
		val title = DungeonRunState.stripFormatting(screen.title.string)
		val font = Minecraft.getInstance().font

		val chestType = DungeonChestType.fromTitle(title)
		if (chestType != null) {
			val evaluation = evaluateRewardChest(screen, chestType) ?: return
			sequenceProfits[chestType] = evaluation.profit
			val profitColorCode = if (evaluation.profit < 0L) "§4" else "§a"
			val headerText = "Profit: $profitColorCode${ChestProfitLogic.formatCoins(evaluation.profit, signed = true)}"
			graphics.text(font, headerText, leftPos + imageWidth - font.width(headerText) - 8, topPos + 6, 0xFFFFFFFF.toInt(), true)
			drawBreakdownOverlay(graphics, leftPos + imageWidth + 8, topPos, evaluation)
			return
		}

		if (state.bool(ChestProfitModule.CROESUS_PROFIT) && ChestProfitLogic.isCroesusFloorTitle(title)) {
			val results = scanCroesusFloor(screen)
			croesusCache = results
			for (entry in results) sequenceProfits[entry.type] = entry.profit
			if (results.isEmpty()) return
			val startX = leftPos + imageWidth + 10
			val startY = topPos + 16
			for (i in results.indices) {
				val entry = results[i]
				val code = if (entry.profit < 0L) "§4" else "§a"
				val text = "${entry.type.displayName}: $code${ChestProfitLogic.formatCoins(entry.profit, signed = true)}"
				graphics.text(font, text, startX, startY + i * 10, entry.type.argbColor, true)
			}
		}
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || !state.bool(ChestProfitModule.HUD) || mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		val entries = if (croesusCache.isNotEmpty()) {
			croesusCache.map { it.type to it.profit }
		} else {
			sequenceProfits.entries.sortedByDescending { it.value }.map { it.key to it.value }
		}
		if (entries.isEmpty()) return

		val font = mc.font
		val lines = entries.map { (type, profit) ->
			val code = if (profit < 0L) "§4" else "§a"
			type.argbColor to "${type.displayName}: $code${ChestProfitLogic.formatCoins(profit, signed = true)}"
		}
		var maxW = 0
		for ((_, line) in lines) maxW = max(maxW, font.width(line))
		val blockH = lines.size * 10
		val pos = state.value(ChestProfitModule.POSITION) as HudPosition
		val drawX = (max(0, graphics.guiWidth() - maxW) * (pos.x / 10000.0f).coerceIn(0f, 1f)).roundToInt()
		val drawY = (max(0, graphics.guiHeight() - blockH) * (pos.y / 10000.0f).coerceIn(0f, 1f)).roundToInt()
		for (i in lines.indices) {
			graphics.text(font, lines[i].second, drawX, drawY + i * 10, lines[i].first, true)
		}
	}

	private fun evaluateRewardChest(screen: ContainerScreen, chestType: DungeonChestType): ChestEvaluation? {
		val container = screen.menu.container
		val slotCount = container.containerSize
		if (slotCount <= 31) return null

		val openButton = container.getItem(31)
		val buttonLore = openButton.get(DataComponents.LORE)?.lines()?.map { DungeonRunState.stripFormatting(it.string) }.orEmpty()
		val openCost = if ("Cost" in buttonLore) {
			ChestProfitLogic.parseOpenCost(buttonLore)
		} else {
			findFallbackCost(container, slotCount) ?: return null
		}

		val drops = mutableListOf<ChestDropEntry>()
		for (slot in 0 until slotCount) {
			if (slot == 31 || slot == 49 || slot == 50) continue
			val stack = container.getItem(slot)
			if (stack.isEmpty) continue
			val cleanName = DungeonRunState.stripFormatting(stack.hoverName.string)
			if (shouldSkipUiStack(stack, cleanName)) continue
			parseStackDrop(stack, cleanName)?.let(drops::add)
		}

		return ChestProfitLogic.evaluate(
			chestName = chestType.displayName,
			cost = openCost,
			drops = drops,
			prices = prices,
			includeEssence = state.bool(ChestProfitModule.INCLUDE_ESSENCE),
		)
	}

	private fun findFallbackCost(container: net.minecraft.world.Container, slotCount: Int): ChestOpenCost? {
		for (slot in 0 until slotCount) {
			val stack = container.getItem(slot)
			if (stack.isEmpty) continue
			val name = DungeonRunState.stripFormatting(stack.hoverName.string)
			if (name.equals("Open Reward Chest", ignoreCase = true) || name.equals("Free Chest", ignoreCase = true)) {
				val lore = stack.get(DataComponents.LORE)?.lines()?.map { it.string }.orEmpty()
				return ChestProfitLogic.parseOpenCost(lore)
			}
		}
		return null
	}

	private fun scanCroesusFloor(screen: ContainerScreen): List<CroesusChestResult> {
		val container = screen.menu.container
		if (container.containerSize <= 16) return emptyList()
		val includeEssence = state.bool(ChestProfitModule.INCLUDE_ESSENCE)
		val out = mutableListOf<CroesusChestResult>()
		for (slot in 10..16) {
			val stack = container.getItem(slot)
			if (stack.isEmpty || Block.byItem(stack.item) is StainedGlassPaneBlock) continue
			val type = DungeonChestType.fromTitle(stack.hoverName.string) ?: continue
			val rawLines = stack.get(DataComponents.LORE)?.lines().orEmpty()
			val formattedLore = rawLines.map(::componentToFormatted)
			val cleanLore = rawLines.map { DungeonRunState.stripFormatting(it.string) }
			if (cleanLore.lastOrNull() == "Already opened!") continue
			val contentsIdx = cleanLore.indexOfFirst { it.contains("Contents") }
			if (contentsIdx < 0) continue

			val cost = ChestProfitLogic.parseOpenCost(cleanLore)
			val keyCost = if (cost.requiresKey) prices.unitPrice("DUNGEON_CHEST_KEY") ?: 0L else 0L
			var profit = -(cost.coins + keyCost)
			for (i in (contentsIdx + 1) until formattedLore.size) {
				val cleanLine = cleanLore[i]
				if (cleanLine.isBlank()) break
				if (cleanLine.contains("Essence", ignoreCase = true)) {
					if (includeEssence) {
						val essence = ChestProfitLogic.parseEssenceDrop(cleanLine)
						if (essence != null) {
							profit += (prices.unitPrice(essence.marketId) ?: 0L) * essence.count
						}
					}
				} else {
					val id = ChestProfitLogic.resolveCroesusLineId(formattedLore[i], prices)
					if (id != null) profit += prices.unitPrice(id) ?: 0L
				}
			}
			out.add(CroesusChestResult(type, slot, profit))
		}
		out.sortByDescending { it.profit }
		return out
	}

	private fun shouldSkipUiStack(stack: ItemStack, cleanName: String): Boolean {
		if (cleanName.isEmpty()) return true
		val lower = cleanName.lowercase(Locale.ROOT)
		if (lower == "close" || lower == "go back" || lower.contains("reroll chest") || lower == "open reward chest") return true
		val item = stack.item
		return Block.byItem(item) is StainedGlassPaneBlock ||
			item === Items.BARRIER ||
			item === Items.FEATHER
	}

	private fun parseStackDrop(stack: ItemStack, cleanName: String): ChestDropEntry? {
		ChestProfitLogic.parseEssenceDrop(cleanName)?.let { return it }
		val customData = stack.get(DataComponents.CUSTOM_DATA)
		val rawId = skyBlockItemId(customData)

		if (rawId == "ENCHANTED_BOOK" || stack.item === Items.ENCHANTED_BOOK || cleanName.startsWith("Enchanted Book", ignoreCase = true)) {
			val tag = customData?.copyTag()
			val enchants = tag?.getCompound("enchantments")?.orElse(null)
				?: tag?.getCompound("ExtraAttributes")?.orElse(null)?.getCompound("enchantments")?.orElse(null)
			if (enchants != null && enchants.keySet().size == 1) {
				val enchantId = enchants.keySet().first()
				val level = enchants.getIntOr(enchantId, 0)
				if (level > 0) {
					val id = "ENCHANTMENT_${enchantId.uppercase(Locale.ROOT)}_$level"
					val display = stack.get(DataComponents.LORE)?.lines()?.firstOrNull()?.string?.let(DungeonRunState::stripFormatting)
						?.takeIf { it.isNotBlank() && !it.equals("Combinable in Anvil", ignoreCase = true) }
						?: enchantId.replace('_', ' ')
					return ChestDropEntry(id, display, stack.count, isEssence = false)
				}
			}
			val formattedHover = componentToFormatted(stack.hoverName)
			val formattedLore = stack.get(DataComponents.LORE)?.lines()?.map(::componentToFormatted).orEmpty()
			val resolved = ChestProfitLogic.enchantedBookFromItem(formattedHover, formattedLore) ?: return null
			return ChestDropEntry(resolved.first, resolved.second.ifBlank { cleanName }, stack.count, isEssence = false)
		}

		if (rawId == "PET") {
			val tag = customData?.copyTag()
			val petInfo = tag?.getString("petInfo")?.orElse(null)
				?: tag?.getCompound("ExtraAttributes")?.orElse(null)?.getString("petInfo")?.orElse(null)
			if (!petInfo.isNullOrBlank()) {
				val obj = JsonParser.parseString(petInfo).asJsonObject
				val type = obj.get("type")?.asString
				val tier = obj.get("tier")?.asString
				if (!type.isNullOrBlank() && !tier.isNullOrBlank()) {
					return ChestDropEntry("PET-$type-$tier", cleanName, stack.count, isEssence = false)
				}
			}
		}

		if (rawId == "ATTRIBUTE_SHARD" || cleanName.contains("Shard", ignoreCase = true)) {
			return ChestDropEntry(ChestProfitLogic.shardIdFromName(cleanName), cleanName, stack.count, isEssence = false)
		}

		if (!rawId.isNullOrBlank()) {
			return ChestDropEntry(rawId.replace(':', '-').removePrefix("STARRED_"), cleanName, stack.count, isEssence = false)
		}
		return null
	}

	private fun componentToFormatted(component: Component): String {
		val sb = StringBuilder()
		component.visit({ style, text ->
			if (text.isNotEmpty()) {
				appendStyleCodes(sb, style)
				sb.append(text)
			}
			Optional.empty<Unit>()
		}, Style.EMPTY)
		return sb.toString()
	}

	private fun appendStyleCodes(sb: StringBuilder, style: Style) {
		val color = style.color
		if (color != null) {
			val code = when (color.value and 0xFFFFFF) {
				0x000000 -> '0'
				0x0000AA -> '1'
				0x00AA00 -> '2'
				0x00AAAA -> '3'
				0xAA0000 -> '4'
				0xAA00AA -> '5'
				0xFFAA00 -> '6'
				0xAAAAAA -> '7'
				0x555555 -> '8'
				0x5555FF -> '9'
				0x55FF55 -> 'a'
				0x55FFFF -> 'b'
				0xFF5555 -> 'c'
				0xFF55FF -> 'd'
				0xFFFF55 -> 'e'
				0xFFFFFF -> 'f'
				else -> null
			}
			if (code != null) sb.append('§').append(code)
		}
		if (style.isBold) sb.append("§l")
		if (style.isItalic) sb.append("§o")
	}

	private fun drawBreakdownOverlay(graphics: GuiGraphicsExtractor, x: Int, y: Int, eval: ChestEvaluation) {
		if (!state.bool(ChestProfitModule.SHOW_BREAKDOWN)) return
		val font = Minecraft.getInstance().font
		val shownItems = eval.items.take(8)
		val width = 166
		val headerLines = 4
		val itemHeight = if (shownItems.isNotEmpty()) shownItems.size * 11 + 8 else 14
		val height = 14 + headerLines * 12 + itemHeight

		graphics.fill(x, y, x + width, y + height, 0xD8121318.toInt())
		graphics.outline(x, y, width, height, 0xFF3A3D4D.toInt())

		var cy = y + 7
		graphics.text(font, eval.chestName, x + 8, cy, 0xFFFFFFFF.toInt(), true)
		cy += 13

		val profitColor = if (eval.profit >= 0L) 0xFF55FF55.toInt() else 0xFFFF5555.toInt()
		graphics.text(font, "Profit: ${ChestProfitLogic.formatCoins(eval.profit, signed = true)}", x + 8, cy, profitColor, true)
		cy += 12

		graphics.text(font, "Value: ${ChestProfitLogic.formatCoins(eval.totalValue)}", x + 8, cy, 0xFFD0D4E0.toInt(), false)
		cy += 11
		graphics.text(font, "Cost: ${ChestProfitLogic.formatCoins(eval.totalCost)}", x + 8, cy, 0xFFA0A6B8.toInt(), false)
		cy += 12

		if (shownItems.isNotEmpty()) {
			graphics.fill(x + 8, cy, x + width - 8, cy + 1, 0x55FFFFFF)
			cy += 5
			for (priced in shownItems) {
				val label = trimText(priced.entry.displayName, 18)
				val right = if (priced.priced) ChestProfitLogic.formatCoins(priced.totalValue) else "?"
				graphics.text(font, label, x + 8, cy, 0xFFE6E9F2.toInt(), false)
				graphics.text(font, right, x + width - 8 - font.width(right), cy, 0xFF98E6B0.toInt(), false)
				cy += 11
			}
		} else if (prices.bazaarSell.isEmpty() && prices.lowestBin.isEmpty()) {
			graphics.text(font, "Loading prices...", x + 8, cy, 0xFF8C92A4.toInt(), false)
		}
	}

	private fun trimText(text: String, maxChars: Int): String =
		if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"

	private fun ensurePricesFresh() {
		val now = monotonicMillis()
		val current = prices
		if (!current.needsRefresh(now, REFRESH_MS)) return
		if (now - lastAttemptAt < 15_000L) return
		if (!fetching.compareAndSet(false, true)) return
		lastAttemptAt = now
		val expired = current.updatedAtMs > 0L && now - current.updatedAtMs >= REFRESH_MS
		val needBazaar = expired || current.bazaarSell.isEmpty()
		val needLowestBin = expired || current.lowestBin.isEmpty()
		val needItems = expired || current.nameToId.isEmpty()
		Thread.ofVirtual().name("hydraaddons-chest-prices").start {
			try {
				val bazaar = if (needBazaar) fetchText(BAZAAR_URL)?.let(MarketPriceParser::parseBazaar).orEmpty() else emptyMap()
				val lowestBinRaw = if (needLowestBin) fetchText(LOWEST_BIN_PRIMARY) ?: fetchText(LOWEST_BIN_FALLBACK) else null
				val lowestBin = lowestBinRaw?.let(MarketPriceParser::parseLowestBins).orEmpty()
				val nameToId = if (needItems) fetchText(ITEMS_URL)?.let(MarketPriceParser::parseSkyblockItems).orEmpty() else emptyMap()
				if (bazaar.isNotEmpty() || lowestBin.isNotEmpty() || nameToId.isNotEmpty()) {
					prices = prices.merge(bazaar, lowestBin, nameToId, monotonicMillis())
				}
			} catch (error: RuntimeException) {
				UiErrors.report("chest profit market fetch", error)
			} finally {
				fetching.set(false)
			}
		}
	}

	private fun fetchText(url: String): String? {
		return try {
			val request = HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(10))
				.header("User-Agent", "HydraAddons")
				.GET()
				.build()
			val response = http.send(request, HttpResponse.BodyHandlers.ofString())
			if (response.statusCode() in 200..299) response.body() else null
		} catch (error: Exception) {
			UiErrors.report("chest profit http", error)
			null
		}
	}

	private fun syncEditorStub() {
		val version = ModuleRegistry.version
		if (version == lastVersion) return
		lastVersion = version
		panel = ChestProfitPanel.buildEditorStub(state)
	}
}
