package com.hydraaddons.module

interface Module {
	val id: String
	val name: String
	val description: String
	val category: Category
	val section: String?
	val settingsOnly: Boolean
	val defaultEnabled: Boolean
	val supportsHoldBind: Boolean
	val settings: List<SettingSpec>
}

data class GenericModule(
	override val id: String,
	override val name: String,
	override val description: String,
	override val category: Category,
	override val defaultEnabled: Boolean,
	override val settings: List<SettingSpec>,
	override val section: String? = null,
	override val settingsOnly: Boolean = false,
	override val supportsHoldBind: Boolean = false,
) : Module

class ModuleState(val module: Module) {
	val enabled: Boolean get() = configuredEnabled || held
	internal var held = false
	var configuredEnabled: Boolean = module.defaultEnabled
		private set
	var bindKey = 0
		private set
	var holdBind = false
		private set

	private val values: MutableMap<String, Any> = module.settings.associate { it.id to SpecDefaults.value(it) }.toMutableMap()

	fun value(id: String): Any = values[id] ?: module.settings.firstOrNull { it.id == id }?.let { SpecDefaults.value(it) } ?: false

	fun bool(id: String): Boolean = value(id) as? Boolean ?: false

	fun number(id: String): Double = (value(id) as? Number)?.toDouble() ?: 0.0

	fun range(id: String): IntRange = (value(id) as? IntRange) ?: 0..0

	fun int(id: String): Int = (value(id) as? Number)?.toInt() ?: 0

	fun setEnabled(next: Boolean) {
		configuredEnabled = !module.settingsOnly && next
	}

	fun bind(key: Int, hold: Boolean): Boolean {
		val nextHold = module.supportsHoldBind && hold
		if (module.settingsOnly || key < 0 || (bindKey == key && holdBind == nextHold)) return false
		held = false
		bindKey = key
		holdBind = nextHold
		return true
	}

	fun setValue(id: String, raw: Any): Boolean {
		val spec = module.settings.firstOrNull { it.id == id } ?: return false
		val clamped = SpecDefaults.clamp(spec, raw)
		if (values[id] == clamped) return false
		values[id] = clamped
		return true
	}

	fun load(enabled: Boolean, stored: Map<String, Any>) {
		held = false
		setEnabled(enabled)
		for (spec in module.settings) {
			val raw = stored[spec.id] ?: continue
			values[spec.id] = SpecDefaults.clamp(spec, raw)
		}
	}

	fun snapshot(): Map<String, Any> = values.toMap()
}
