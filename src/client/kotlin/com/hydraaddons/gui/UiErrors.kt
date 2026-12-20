package com.hydraaddons.gui

import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

object UiErrors {
	private val logger = LoggerFactory.getLogger("hydraaddons")
	private val reported = ConcurrentHashMap.newKeySet<String>()

	@JvmStatic
	fun report(operation: String, error: Throwable) {
		if (reported.add(operation)) logger.warn("HydraAddons failed during $operation", error)
	}
}
