package com.hydraaddons.gui

import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

object UiErrors {
	private const val REPORT_INTERVAL_NS = 30_000_000_000L
	private val logger = LoggerFactory.getLogger("hydraaddons")
	private val reported = ConcurrentHashMap<String, Long>()

	@JvmStatic
	fun report(operation: String, error: Throwable) {
		val now = System.nanoTime()
		var shouldLog = false
		reported.compute(operation) { _, last ->
			if (last == null || now - last >= REPORT_INTERVAL_NS) {
				shouldLog = true
				now
			} else {
				last
			}
		}
		if (shouldLog) logger.warn("HydraAddons failed during $operation", error)
	}
}
