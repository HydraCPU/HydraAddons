package com.hydraaddons.module

enum class SettingType {
	TOGGLE,
	SLIDER,
	RANGE,
	DROPDOWN,
	KEYBIND,
	POSITION,
	COLOR,
}

sealed class SettingSpec(
	val id: String,
	val label: String,
	val type: SettingType,
) {
	class Position(id: String, label: String, val default: HudPosition) : SettingSpec(id, label, SettingType.POSITION)

	class Color(id: String, label: String, val default: Int) : SettingSpec(id, label, SettingType.COLOR)

	class Toggle(id: String, label: String, val default: Boolean) : SettingSpec(id, label, SettingType.TOGGLE)

	class Slider(
		id: String,
		label: String,
		val min: Double,
		val max: Double,
		val step: Double,
		val default: Double,
		val unit: String = "",
	) : SettingSpec(id, label, SettingType.SLIDER)

	class Range(
		id: String,
		label: String,
		val bounds: IntRange,
		val default: IntRange,
		val step: Int = 1,
		val quadratic: Boolean = false,
		val unit: String = "",
	) : SettingSpec(id, label, SettingType.RANGE) {
		fun normalize(raw: IntRange): IntRange {
			fun snap(value: Int): Int {
				val clamped = value.coerceIn(bounds).toLong()
				if (step <= 0) return clamped.toInt()
				val offset = clamped - bounds.first.toLong()
				val stepL = step.toLong()
				return (bounds.first.toLong() + (offset + stepL / 2L) / stepL * stepL)
					.coerceIn(bounds.first.toLong(), bounds.last.toLong()).toInt()
			}
			val a = snap(raw.first)
			val b = snap(raw.last)
			return minOf(a, b)..maxOf(a, b)
		}
	}

	class Dropdown(
		id: String,
		label: String,
		val options: List<String>,
		val defaultIndex: Int,
	) : SettingSpec(id, label, SettingType.DROPDOWN) {
		fun defaultLabel(): String = options.getOrElse(defaultIndex) { "" }
	}

	class Keybind(id: String, label: String, val defaultKey: Int, val defaultModifiers: Int = 0) :
		SettingSpec(id, label, SettingType.KEYBIND)
}

object SpecDefaults {
	fun value(spec: SettingSpec): Any = when (spec) {
		is SettingSpec.Position -> spec.default
		is SettingSpec.Color -> spec.default
		is SettingSpec.Toggle -> spec.default
		is SettingSpec.Slider -> spec.default
		is SettingSpec.Range -> spec.default
		is SettingSpec.Dropdown -> spec.defaultIndex
		is SettingSpec.Keybind -> spec.defaultKey
	}

	fun clamp(spec: SettingSpec, raw: Any): Any = when (spec) {
		is SettingSpec.Position -> (raw as? HudPosition)?.bounded() ?: spec.default
		is SettingSpec.Color -> {
			val number = (raw as? Number)?.toDouble() ?: return spec.default
			if (!number.isFinite()) spec.default else number.toLong().coerceIn(0L, 0xFFFFFFL).toInt()
		}
		is SettingSpec.Toggle -> raw as? Boolean ?: spec.default
		is SettingSpec.Range -> spec.normalize(raw as? IntRange ?: spec.default)
		is SettingSpec.Slider -> {
			val number = (raw as? Number)?.toDouble() ?: return spec.default
			if (!number.isFinite()) return spec.default
			val snapped = if (spec.step > 0.0) Math.round((number - spec.min) / spec.step) * spec.step + spec.min else number
			(Math.round(snapped * 1_000_000.0) / 1_000_000.0).coerceIn(spec.min, spec.max)
		}
		is SettingSpec.Dropdown -> ((raw as? Number)?.toInt() ?: spec.defaultIndex).coerceIn(0, (spec.options.size - 1).coerceAtLeast(0))
		is SettingSpec.Keybind -> {
			val key = (raw as? Number)?.toInt() ?: return spec.defaultKey
			if (key < 0) spec.defaultKey else key
		}
	}
}
