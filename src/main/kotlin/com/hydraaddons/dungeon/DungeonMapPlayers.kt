package com.hydraaddons.dungeon

import java.util.HexFormat

object DungeonMapPlayers {
	fun assignNames(
		markers: List<RawMapMarker>,
		teamOrder: List<String>,
		dead: Set<String>,
		selfName: String,
	): List<RawMapMarker> {
		val living = teamOrder.filterNot { name ->
			name.equals(selfName, ignoreCase = true) || dead.any { it.equals(name, ignoreCase = true) }
		}
		val remaining = living.filterNot { name ->
			markers.any { !it.self && it.name.equals(name, ignoreCase = true) }
		}.iterator()
		return markers.map { marker ->
			val name = when {
				marker.self -> selfName
				marker.name.isNotBlank() -> living.firstOrNull { it.equals(marker.name, ignoreCase = true) } ?: marker.name
				remaining.hasNext() -> remaining.next()
				else -> ""
			}
			marker.copy(name = name)
		}
	}
}

object PlayerHeadPixels {
	val fallback = run {
		val palette = intArrayOf(0x243241, 0x576c80, 0xa2b4c6, 0x101923)
		val rows = listOf("00000000", "01100110", "01211210", "12222221", "12322321", "12222221", "12211221", "01111110")
		encode(IntArray(64) { palette[rows[it / 8][it % 8].digitToInt()] })
	}

	fun compose(width: Int, height: Int, pixel: (Int, Int) -> Int): IntArray {
		if (width < 64 || width % 64 != 0 || (height != width && height != width / 2)) return IntArray(0)
		val scale = width / 64
		return IntArray(64) { index ->
			val x = (8 + index % 8) * scale + scale / 2
			val y = (8 + index / 8) * scale + scale / 2
			val face = pixel(x, y)
			val hat = pixel(x + 32 * scale, y)
			val alpha = hat ushr 24
			fun blend(shift: Int): Int {
				val base = (face ushr shift) and 255
				val overlay = (hat ushr shift) and 255
				return (base * (255 - alpha) + overlay * alpha + 127) / 255
			}
			(blend(16) shl 16) or (blend(8) shl 8) or blend(0)
		}
	}

	fun encode(pixels: IntArray): String = buildString(pixels.size * 6) {
		val hex = HexFormat.of()
		for (pixel in pixels) append(hex.toHexDigits(pixel.toLong(), 6))
	}
}
