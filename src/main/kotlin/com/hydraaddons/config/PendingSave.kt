package com.hydraaddons.config

class PendingSave(private val save: () -> Boolean) {
	private var dirty = false
	private var deadline = 0L

	fun changed(now: Long = System.nanoTime()) {
		dirty = true
		deadline = now + 250_000_000L
	}

	fun tick(now: Long = System.nanoTime()) {
		if (dirty && now - deadline >= 0) flush(now)
	}

	fun flush(now: Long = System.nanoTime()) {
		if (!dirty) return
		dirty = !save()
		if (dirty) deadline = now + 5_000_000_000L
	}
}
