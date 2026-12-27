package com.hydraaddons.dungeon

class DungeonMapMesh(val data: IntArray) {
	val atlasWidth: Int
	val atlasHeight: Int
	val indexOffset: Int
	val atlasOffset: Int

	init {
		require(data.size >= 4)
		atlasWidth = data[0]
		atlasHeight = data[1]
		val vertices = data[2]
		val indices = data[3]
		require(vertices in 1..data.size / 5 && indices in 3..data.size && indices % 3 == 0)
		require(atlasWidth >= 0 && atlasHeight >= 0 && (atlasWidth == 0) == (atlasHeight == 0))
		require(4L + vertices * 5L + indices + atlasWidth.toLong() * atlasHeight == data.size.toLong())
		indexOffset = 4 + vertices * 5
		atlasOffset = indexOffset + indices
		for (i in indexOffset until atlasOffset) require(data[i] in 0 until vertices)
	}

	inline fun forEachVertex(guiScale: Int, emit: (Float, Float, Float, Float, Int) -> Unit) {
		val scale = 1f / guiScale.coerceAtLeast(1)
		for (i in indexOffset until atlasOffset step 3) {
			for (corner in 0..3) {
				val index = when (corner) {
					0 -> i
					1 -> i + 2
					else -> i + 1
				}
				val v = 4 + data[index] * 5
				val abgr = data[v + 4]
				val argb = (abgr and 0xff00ff00.toInt()) or ((abgr and 255) shl 16) or ((abgr ushr 16) and 255)
				emit(Float.fromBits(data[v]) * scale, Float.fromBits(data[v + 1]) * scale,
					Float.fromBits(data[v + 2]), Float.fromBits(data[v + 3]), argb)
			}
		}
	}
}
