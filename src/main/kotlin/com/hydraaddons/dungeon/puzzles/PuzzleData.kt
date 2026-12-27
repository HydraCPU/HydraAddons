package com.hydraaddons.dungeon.puzzles

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.InputStreamReader
import java.lang.reflect.Type
import java.nio.charset.StandardCharsets

object PuzzleData {
	private val gson = Gson()

	val boulderSolutions: Map<String, List<List<Double>>> by lazy {
		load("boulderSolutions.json", object : TypeToken<Map<String, List<List<Double>>>>() {}.type) ?: emptyMap()
	}

	val creeperBeamSolutions: List<List<List<Int>>> by lazy {
		load("creeperBeamSolutions.json", object : TypeToken<List<List<List<Int>>>>() {}.type) ?: emptyList()
	}

	val quizSolutions: Map<String, List<String>> by lazy {
		load("quizSolutions.json", object : TypeToken<Map<String, List<String>>>() {}.type) ?: emptyMap()
	}

	private val waterSolutionsByMode: Map<String, Map<String, Map<String, Map<String, List<Double>>>>> by lazy {
		load(
			"waterSolutions.json",
			object : TypeToken<Map<String, Map<String, Map<String, Map<String, List<Double>>>>>>() {}.type,
		) ?: emptyMap()
	}

	fun waterSolutions(optimised: Boolean): Map<String, Map<String, Map<String, List<Double>>>> =
		waterSolutionsByMode[optimised.toString()].orEmpty()

	private fun <T> load(fileName: String, type: Type): T? {
		val stream = PuzzleData::class.java.getResourceAsStream("/assets/hydraaddons/dungeon/puzzles/$fileName")
			?: return null
		return InputStreamReader(stream, StandardCharsets.UTF_8).use { reader ->
			gson.fromJson(reader, type)
		}
	}
}
