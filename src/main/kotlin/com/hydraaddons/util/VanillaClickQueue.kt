package com.hydraaddons.util

enum class VanillaClickButton {
	LEFT,
	RIGHT,
}

enum class VanillaClickSource(val priority: Int) {
	AUTO_GYRO(100),
	BLOOD_CAMP(80),
	AUTO_CLICKER(20),
}

data class VanillaClickRequest(
	val source: VanillaClickSource,
	val button: VanillaClickButton,
	val deadlineMs: Long,
)

class VanillaClickQueue {
	private val pending = LinkedHashMap<VanillaClickSource, VanillaClickRequest>()

	fun hasPending(source: VanillaClickSource? = null): Boolean =
		if (source == null) pending.isNotEmpty() else source in pending

	fun enqueue(
		source: VanillaClickSource,
		button: VanillaClickButton,
		nowMs: Long,
		ttlMs: Long = 350L,
	): Boolean {
		expire(nowMs)
		if (source in pending) return false
		pending[source] = VanillaClickRequest(source, button, nowMs + ttlMs.coerceAtLeast(1L))
		return true
	}

	fun cancel(source: VanillaClickSource): Boolean = pending.remove(source) != null

	fun clear() {
		pending.clear()
	}

	fun expire(nowMs: Long): List<VanillaClickSource> {
		if (pending.isEmpty()) return emptyList()
		val expired = ArrayList<VanillaClickSource>()
		val it = pending.entries.iterator()
		while (it.hasNext()) {
			val entry = it.next()
			if (nowMs > entry.value.deadlineMs) {
				expired.add(entry.key)
				it.remove()
			}
		}
		return expired
	}

	fun peekHighest(nowMs: Long): VanillaClickRequest? {
		expire(nowMs)
		return pending.values.maxByOrNull { it.source.priority }
	}

	fun consume(source: VanillaClickSource): VanillaClickRequest? = pending.remove(source)
}
