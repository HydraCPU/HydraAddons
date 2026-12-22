package com.hydraaddons.slayer.general

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerFamily
import com.hydraaddons.slayer.SlayerNames
import com.hydraaddons.slayer.SlayerRole
import com.hydraaddons.slayer.SlayerSection
import com.hydraaddons.slayer.SlayerTarget

object SlayerTracersModule {
	const val ID = "slayer_tracers"
	private val minibossFamilies = SlayerFamily.entries.filter(SlayerNames::hasMinibosses).toSet()

	private fun bossId(family: SlayerFamily) = "${family.name.lowercase()}_boss"
	private fun minibossId(family: SlayerFamily) = "${family.name.lowercase()}_minibosses"

	fun build() = GenericModule(
		id = ID,
		name = "Slayer Tracers",
		description = "Lines to visible bosses and minibosses.",
		category = Category.SLAYERS,
		section = SlayerSection.GENERAL.name,
		defaultEnabled = false,
		settings = SlayerFamily.entries.flatMap { family ->
			buildList {
				add(SettingSpec.Toggle(bossId(family), "${family.displayName} Boss", true))
				if (family in minibossFamilies) add(SettingSpec.Toggle(minibossId(family), "${family.displayName} Minibosses", true))
			}
		},
	)

	fun selection(state: ModuleState): SlayerTracerSelection? = if (state.enabled) filters(state) else null

	internal fun filters(state: ModuleState): SlayerTracerSelection? {
		val bosses = SlayerFamily.entries.filterTo(mutableSetOf()) { state.bool(bossId(it)) }
		val minibosses = minibossFamilies.filterTo(mutableSetOf()) { state.bool(minibossId(it)) }
		return if (bosses.isEmpty() && minibosses.isEmpty()) null else SlayerTracerSelection(bosses, minibosses)
	}
}

class SlayerTracerSelectionCache(private val state: ModuleState) {
	private var cachedVersion = -1L
	private var cached: SlayerTracerSelection? = null

	fun selection(version: Long): SlayerTracerSelection? {
		if (!state.enabled) return null
		if (cachedVersion != version) {
			cached = SlayerTracersModule.filters(state)
			cachedVersion = version
		}
		return cached
	}
}

class SlayerTracerSelection(private val bosses: Set<SlayerFamily>, private val minibosses: Set<SlayerFamily>) {
	fun includes(target: SlayerTarget): Boolean {
		val family = target.family ?: return false
		return when (target.role) {
			SlayerRole.BOSS -> family in bosses
			SlayerRole.MINIBOSS -> family in minibosses
			else -> false
		}
	}
}
