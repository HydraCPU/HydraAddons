package com.hydraaddons.dungeon

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import java.util.Locale
import kotlin.math.abs

enum class DungeonChestType(val displayName: String, val argbColor: Int) {
	WOOD("Wood Chest", 0xFF644001.toInt()),
	GOLD("Gold Chest", 0xFFFFFF55.toInt()),
	DIAMOND("Diamond Chest", 0xFF55FFFF.toInt()),
	EMERALD("Emerald Chest", 0xFF00AA00.toInt()),
	OBSIDIAN("Obsidian Chest", 0xFFAA00AA.toInt()),
	BEDROCK("Bedrock Chest", 0xFF555555.toInt());

	companion object {
		fun fromTitle(rawTitle: String?): DungeonChestType? {
			if (rawTitle.isNullOrBlank()) return null
			val clean = DungeonRunState.stripFormatting(rawTitle).removeSuffix(" Chest").trim()
			return entries.firstOrNull { it.displayName.removeSuffix(" Chest").equals(clean, ignoreCase = true) }
		}
	}
}

object ChestProfitModule {
	const val ID = "chest_profit"
	const val POSITION = "position"
	const val HUD = "hud"
	const val REROLL_VALUE = "reroll_value"
	const val INCLUDE_ESSENCE = "include_essence"
	const val CROESUS_PROFIT = "croesus_profit"
	const val CROESUS_HIGHLIGHT = "croesus_highlight"
	const val HIDE_OPENED = "hide_opened"
	const val CROESUS_KISMET = "croesus_kismet"
	const val SHOW_BREAKDOWN = "show_breakdown"

	fun build() = GenericModule(
		id = ID,
		name = "Chest Profit",
		description = "Noamm-style dungeon & Croesus chest profit calculator with reroll protection.",
		category = Category.DUNGEONS,
		section = DungeonSection.GENERAL.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Position(POSITION, "Edit HUD Position", HudPosition(220, 3200)),
			SettingSpec.Toggle(HUD, "HUD Display", true),
			SettingSpec.Slider(REROLL_VALUE, "Reroll Protect", 0.0, 100.0, 1.0, 5.0, "M"),
			SettingSpec.Toggle(INCLUDE_ESSENCE, "Include Essence", true),
			SettingSpec.Toggle(CROESUS_PROFIT, "Croesus Chests Profit", true),
			SettingSpec.Toggle(CROESUS_HIGHLIGHT, "Highlight Croesus Runs", true),
			SettingSpec.Toggle(HIDE_OPENED, "Hide Opened Chests", true),
			SettingSpec.Toggle(CROESUS_KISMET, "Mark Unrerolled Chests", true),
			SettingSpec.Toggle(SHOW_BREAKDOWN, "Show Breakdown", true),
		),
	)
}

data class ChestOpenCost(val coins: Long, val requiresKey: Boolean)

data class ChestDropEntry(
	val marketId: String,
	val displayName: String,
	val count: Int,
	val isEssence: Boolean,
)

data class PricedChestDrop(
	val entry: ChestDropEntry,
	val totalValue: Long,
	val priced: Boolean,
)

data class ChestEvaluation(
	val chestName: String,
	val totalCost: Long,
	val totalValue: Long,
	val profit: Long,
	val items: List<PricedChestDrop>,
)

data class CroesusChestResult(
	val type: DungeonChestType,
	val slot: Int,
	val profit: Long,
)

data class MarketPriceSnapshot(
	val bazaarSell: Map<String, Long> = emptyMap(),
	val lowestBin: Map<String, Long> = emptyMap(),
	val nameToId: Map<String, String> = emptyMap(),
	val updatedAtMs: Long = 0L,
) {
	fun isComplete(): Boolean =
		bazaarSell.isNotEmpty() && lowestBin.isNotEmpty() && nameToId.isNotEmpty()

	fun needsRefresh(nowMs: Long, refreshMs: Long): Boolean =
		!isComplete() || updatedAtMs <= 0L || nowMs - updatedAtMs >= refreshMs

	fun merge(
		bazaar: Map<String, Long>,
		lowestBin: Map<String, Long>,
		nameToId: Map<String, String>,
		nowMs: Long,
	): MarketPriceSnapshot {
		val nextBazaar = if (bazaar.isNotEmpty()) bazaar else this.bazaarSell
		val nextLowestBin = if (lowestBin.isNotEmpty()) lowestBin else this.lowestBin
		val nextNameToId = if (nameToId.isNotEmpty()) nameToId else this.nameToId
		val complete = nextBazaar.isNotEmpty() && nextLowestBin.isNotEmpty() && nextNameToId.isNotEmpty()
		return MarketPriceSnapshot(
			bazaarSell = nextBazaar,
			lowestBin = nextLowestBin,
			nameToId = nextNameToId,
			updatedAtMs = if (complete) nowMs else 0L,
		)
	}

	fun unitPrice(rawId: String): Long? {
		val key = rawId.uppercase(Locale.ROOT).removePrefix("STARRED_")
		if (key.isEmpty() || key in BLACKLISTED_DROPS) return null
		directPrice(key)?.let { return it }
		val alt = alternateEnchantmentId(key) ?: return null
		return directPrice(alt)
	}

	private fun directPrice(key: String): Long? {
		bazaarSell[key]?.let { return it }
		lowestBin[key]?.let { return it }
		val bookBin = toLowestBinId(key)
		if (bookBin != key) lowestBin[bookBin]?.let { return it }
		return null
	}

	companion object {
		private val BLACKLISTED_DROPS = setOf(
			"SUPERBOOM_TNT",
			"REVIVE_STONE",
			"TRAINING_WEIGHTS",
			"DUNGEON_DECOY",
			"SPIRIT_LEAP",
			"INFLATABLE_JERRY",
			"TRAP",
			"DEFUSE_KIT",
			"DUNGEON_TRAP",
		)

		fun toLowestBinId(itemId: String): String {
			if (!itemId.startsWith("ENCHANTMENT_")) return itemId
			val sep = itemId.lastIndexOf('_')
			if (sep < "ENCHANTMENT_".length || sep == itemId.lastIndex) return itemId
			val level = itemId.substring(sep + 1)
			if (level.toIntOrNull() == null) return itemId
			return "ENCHANTED_BOOK-${itemId.substring("ENCHANTMENT_".length, sep)}-$level"
		}

		fun alternateEnchantmentId(itemId: String): String? {
			if (!itemId.startsWith("ENCHANTMENT_")) return null
			val rest = itemId.removePrefix("ENCHANTMENT_")
			if (rest.isEmpty()) return null
			return if (rest.startsWith("ULTIMATE_")) {
				"ENCHANTMENT_${rest.removePrefix("ULTIMATE_")}"
			} else {
				"ENCHANTMENT_ULTIMATE_$rest"
			}
		}
	}
}

object MarketPriceParser {
	fun parseBazaar(json: String): Map<String, Long> {
		val root = JsonParser.parseString(json).asJsonObject
		val products = root.getAsJsonObject("products") ?: return emptyMap()
		val out = HashMap<String, Long>(products.size())
		for ((key, value) in products.entrySet()) {
			val product = value.asJsonObject
			val productId = product.get("product_id")?.asString ?: key
			val buySummary = product.getAsJsonArray("buy_summary")
			val summaryPrice = buySummary?.takeIf { it.size() > 0 }?.get(0)?.asJsonObject?.get("pricePerUnit")?.asDouble
			val quickStatus = product.getAsJsonObject("quick_status")
			val fallback = quickStatus?.get("sellPrice")?.asDouble?.takeIf { it > 0.0 }
				?: quickStatus?.get("buyPrice")?.asDouble
			val price = (summaryPrice ?: fallback ?: 0.0).toLong()
			if (price > 0L) out[productId.uppercase(Locale.ROOT)] = price
		}
		return out
	}

	fun parseLowestBins(json: String): Map<String, Long> {
		val root = JsonParser.parseString(json).asJsonObject
		val out = HashMap<String, Long>(root.size())
		for ((key, value) in root.entrySet()) {
			if (!value.isJsonPrimitive) continue
			val price = value.asDouble.toLong()
			if (price > 0L) out[key.uppercase(Locale.ROOT)] = price
		}
		return out
	}

	fun parseSkyblockItems(json: String): Map<String, String> {
		val root = JsonParser.parseString(json).asJsonObject
		val items = root.getAsJsonArray("items") ?: return emptyMap()
		val out = HashMap<String, String>(items.size())
		for (element in items) {
			val obj = element.asJsonObject
			val id = obj.get("id")?.asString ?: continue
			val name = obj.get("name")?.asString ?: continue
			out[name] = id
		}
		return out
	}
}

object ChestProfitLogic {
	private val CROESUS_FLOOR_REGEX = Regex("""^(Master )?Catacombs - Flo(or (IV|V?I{0,3}))?$""")
	private val CROESUS_MENU_REGEX = Regex("""^(?:\(\d+/\d+\) )?Croesus$""")
	private val COINS_REGEX = Regex("""([\d,]+)\s+Coins""", RegexOption.IGNORE_CASE)
	private val ESSENCE_REGEX = Regex("""(Wither|Undead|Dragon|Spider|Ice|Gold|Diamond|Crimson)\s+Essence\s+x(\d+)""", RegexOption.IGNORE_CASE)
	private val SHARD_COUNT_SUFFIX = Regex("""\s+X\d+$""")
	private val APPLIES_ENCHANT_REGEX = Regex("""Applies the enchantment\s+(.+?)\s+to items\.?""", RegexOption.IGNORE_CASE)
	private val ENCHANT_NAME_CHARS = Regex("""^[A-Za-z' -]+$""")
	private val ROMAN_MAP = mapOf(
		"I" to 1, "II" to 2, "III" to 3, "IV" to 4, "V" to 5,
		"VI" to 6, "VII" to 7, "VIII" to 8, "IX" to 9, "X" to 10,
	)
	private val RARITY_BY_COLOR = mapOf(
		'f' to "COMMON",
		'a' to "UNCOMMON",
		'9' to "RARE",
		'5' to "EPIC",
		'6' to "LEGENDARY",
		'd' to "MYTHIC",
		'b' to "DIVINE",
		'c' to "SPECIAL",
	)

	fun isCroesusFloorTitle(rawTitle: String): Boolean =
		CROESUS_FLOOR_REGEX.matches(DungeonRunState.stripFormatting(rawTitle))

	fun isCroesusMenuTitle(rawTitle: String): Boolean =
		CROESUS_MENU_REGEX.matches(DungeonRunState.stripFormatting(rawTitle))

	fun parseOpenCost(loreLines: List<String>): ChestOpenCost {
		var coins = 0L
		var requiresKey = false
		for (raw in loreLines) {
			val line = DungeonRunState.stripFormatting(raw)
			if (line.contains("FREE", ignoreCase = false)) {
				coins = 0L
			} else {
				COINS_REGEX.find(line)?.let { match ->
					val parsed = match.groupValues[1].replace(",", "").toLongOrNull()
					if (parsed != null && parsed > coins) coins = parsed
				}
			}
			if (line.contains("Dungeon Chest Key", ignoreCase = true)) {
				requiresKey = true
			}
		}
		return ChestOpenCost(coins, requiresKey)
	}

	fun parseEssenceDrop(rawName: String): ChestDropEntry? {
		val clean = DungeonRunState.stripFormatting(rawName)
		val match = ESSENCE_REGEX.find(clean) ?: return null
		val kind = match.groupValues[1]
		val count = match.groupValues[2].toIntOrNull() ?: return null
		val id = "ESSENCE_${kind.uppercase(Locale.ROOT)}"
		return ChestDropEntry(id, "$kind Essence", count, isEssence = true)
	}

	fun enchantedBookFromItem(formattedHoverName: String, formattedLore: List<String>): Pair<String, String>? {
		val cleanHover = DungeonRunState.stripFormatting(formattedHoverName)
		if (cleanHover.startsWith("Enchanted Book (", ignoreCase = true)) {
			val inside = formattedHoverName.substringAfter("(", "").substringBefore(")", "")
			enchantedBookMarketId(inside)?.let { id ->
				return id to DungeonRunState.stripFormatting(inside)
			}
		}
		if (formattedLore.isNotEmpty()) {
			val first = formattedLore[0]
			val primary = if (DungeonRunState.stripFormatting(first).equals("Combinable in Anvil", ignoreCase = true)) {
				formattedLore.getOrNull(2) ?: formattedLore.getOrNull(1)
			} else {
				first
			}
			if (primary != null) {
				enchantedBookMarketId(primary)?.let { id ->
					return id to DungeonRunState.stripFormatting(primary)
				}
			}
			val limit = minOf(formattedLore.size, 6)
			for (i in 0 until limit) {
				val line = formattedLore[i]
				val clean = DungeonRunState.stripFormatting(line)
				if (clean.isEmpty() || clean.equals("Combinable in Anvil", ignoreCase = true)) continue
				enchantedBookMarketId(line)?.let { id ->
					return id to clean
				}
				val applies = APPLIES_ENCHANT_REGEX.find(clean)?.groupValues?.get(1)
				if (applies != null) {
					enchantedBookMarketId(applies)?.let { id ->
						return id to applies.trim()
					}
				}
			}
		}
		return null
	}

	fun enchantedBookFromLore(formattedLore: List<String>): String? =
		enchantedBookFromItem("", formattedLore)?.first

	fun enchantedBookMarketId(formattedLine: String): String? {
		val trimmed = formattedLine.trim()
		val clean = DungeonRunState.stripFormatting(trimmed)
		if (clean.isEmpty()) return null
		val parts = clean.split(Regex("\\s+"))
		if (parts.size < 2) return null
		val last = parts.last()
		val level = (last.toIntOrNull() ?: ROMAN_MAP[last.uppercase(Locale.ROOT)])?.takeIf { it in 1..10 } ?: return null
		val rawName = parts.dropLast(1).joinToString(" ")
		if (!ENCHANT_NAME_CHARS.matches(rawName)) return null
		val baseName = parts.dropLast(1).joinToString("_").uppercase(Locale.ROOT).replace(Regex("[^A-Z0-9_]"), "")
		if (baseName.isEmpty()) return null
		val isUltimate = (trimmed.startsWith("§9§d§l") || trimmed.startsWith("§d§l") || trimmed.startsWith("§7§l")) &&
			!baseName.contains("ULTIMATE_")
		val idName = if (isUltimate) "ULTIMATE_$baseName" else baseName
		return "ENCHANTMENT_${idName}_$level"
	}

	fun shardIdFromName(rawName: String): String {
		val clean = DungeonRunState.stripFormatting(rawName)
			.uppercase(Locale.ROOT)
			.replace(SHARD_COUNT_SUFFIX, "")
			.removeSuffix(" SHARD")
			.trim()
			.replace(' ', '_')
		return "SHARD_$clean"
	}

	fun resolveCroesusLineId(formattedLine: String, prices: MarketPriceSnapshot): String? {
		val clean = DungeonRunState.stripFormatting(formattedLine)
		if (clean.startsWith("Enchanted Book (")) {
			val inside = formattedLine.substringAfter("(", "").substringBefore(")", "")
			return enchantedBookMarketId(inside)
		}
		if (clean.startsWith("[Lvl 1] ")) {
			val afterLevel = formattedLine.substringAfter("] ", "")
			val colorChar = afterLevel.indexOf('§').takeIf { it >= 0 && it + 1 < afterLevel.length }
				?.let { afterLevel[it + 1].lowercaseChar() }
			val rarity = RARITY_BY_COLOR[colorChar] ?: return null
			val petName = DungeonRunState.stripFormatting(afterLevel).uppercase(Locale.ROOT).replace(' ', '_')
			return "PET-$petName-$rarity"
		}
		val normalized = clean.removePrefix("Shiny ").trim()
		prices.nameToId[normalized]?.let { return it.removePrefix("STARRED_") }
		if (clean.contains("Shard", ignoreCase = true)) {
			val shardId = shardIdFromName(clean)
			if (prices.bazaarSell.containsKey(shardId)) return shardId
		}
		return null
	}

	fun evaluate(
		chestName: String,
		cost: ChestOpenCost,
		drops: List<ChestDropEntry>,
		prices: MarketPriceSnapshot,
		includeEssence: Boolean,
	): ChestEvaluation {
		val keyCost = if (cost.requiresKey) prices.unitPrice("DUNGEON_CHEST_KEY") ?: 0L else 0L
		val totalCost = cost.coins + keyCost
		val pricedItems = mutableListOf<PricedChestDrop>()
		var totalValue = 0L
		for (drop in drops) {
			if (drop.isEssence && !includeEssence) continue
			val unit = prices.unitPrice(drop.marketId)
			val value = (unit ?: 0L) * drop.count
			if (unit != null) totalValue += value
			pricedItems.add(PricedChestDrop(drop, value, unit != null))
		}
		pricedItems.sortByDescending { it.totalValue }
		return ChestEvaluation(
			chestName = chestName,
			totalCost = totalCost,
			totalValue = totalValue,
			profit = totalValue - totalCost,
			items = pricedItems,
		)
	}

	fun shouldBlockReroll(
		profit: Long,
		rerollThresholdMillions: Int,
		ctrlDown: Boolean,
		lastLoreLine: String?,
	): Boolean = shouldBlockReroll(
		profit = profit,
		rerollThresholdMillions = rerollThresholdMillions,
		ctrlDown = ctrlDown,
		loreLines = if (lastLoreLine == null) emptyList() else listOf(lastLoreLine),
	)

	fun shouldBlockReroll(
		profit: Long,
		rerollThresholdMillions: Int,
		ctrlDown: Boolean,
		loreLines: List<String>,
	): Boolean {
		if (rerollThresholdMillions <= 0 || ctrlDown) return false
		if (profit <= rerollThresholdMillions * 1_000_000L) return false
		return loreLines.any { DungeonRunState.stripFormatting(it) == "Click to reroll this chest!" }
	}

	fun formatCoins(value: Long, signed: Boolean = false): String {
		val absVal = abs(value).toDouble()
		val prefix = when {
			value < 0L -> "-"
			signed && value > 0L -> "+"
			else -> ""
		}
		val formatted = when {
			absVal >= 1_000_000_000.0 -> trimZero(absVal / 1_000_000_000.0) + "B"
			absVal >= 1_000_000.0 -> trimZero(absVal / 1_000_000.0) + "M"
			absVal >= 1_000.0 -> trimZero(absVal / 1_000.0) + "K"
			else -> String.format(Locale.ROOT, "%.0f", absVal)
		}
		return prefix + formatted
	}

	private fun trimZero(number: Double): String {
		val s = String.format(Locale.ROOT, "%.1f", number)
		return if (s.endsWith(".0")) s.dropLast(2) else s
	}
}

object ChestProfitPanel {
	fun buildEditorStub(state: ModuleState): HudPanel {
		val position = state.value(ChestProfitModule.POSITION) as HudPosition
		val lines = JsonArray().apply {
			add("Bedrock Chest: +5M")
			add("Obsidian Chest: -624K")
			add("Wood Chest: +75K")
		}
		val json = JsonObject().apply {
			addProperty("id", ChestProfitModule.ID)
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
