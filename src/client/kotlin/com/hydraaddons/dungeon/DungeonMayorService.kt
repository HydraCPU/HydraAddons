package com.hydraaddons.dungeon

import com.hydraaddons.gui.UiErrors
import com.hydraaddons.util.monotonicMillis
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean

object DungeonMayorService {
	private const val ELECTION_URL = "https://api.hypixel.net/v2/resources/skyblock/election"
	private const val REFRESH_INTERVAL_MS = 5 * 60_000L

	private val httpClient: HttpClient = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(5))
		.build()
	private val inFlight = AtomicBoolean(false)
	@Volatile private var lastFetchMs = 0L
	@Volatile var paulActive: Boolean = false
		private set

	fun refreshIfNeeded() {
		val now = monotonicMillis()
		if (lastFetchMs != 0L && now - lastFetchMs < REFRESH_INTERVAL_MS) return
		if (!inFlight.compareAndSet(false, true)) return
		lastFetchMs = now
		val thread = Thread({
			try {
				val request = HttpRequest.newBuilder(URI.create(ELECTION_URL))
					.timeout(Duration.ofSeconds(5))
					.header("User-Agent", "HydraAddons")
					.GET()
					.build()
				val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
				if (response.statusCode() == 200) {
					paulActive = PaulElectionParser.hasPaulEzpz(response.body())
				}
			} catch (error: Exception) {
				UiErrors.report("paul election check", error)
			} finally {
				inFlight.set(false)
			}
		}, "hydraaddons-mayor-check")
		thread.isDaemon = true
		thread.start()
	}
}
