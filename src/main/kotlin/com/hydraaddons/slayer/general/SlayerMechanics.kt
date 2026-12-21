package com.hydraaddons.slayer.general

import com.hydraaddons.slayer.SlayerNames
import com.hydraaddons.slayer.SlayerRole
import com.hydraaddons.slayer.wolf.SlayerWolves

class SlayerMechanics(private val boss: String, val wolves: SlayerWolves? = null) {
	private val protectedRoots = mutableSetOf<Int>()

	fun wolf(root: Int, baby: Boolean) {
		if (baby && boss == "sven packmaster") protectedRoots.add(root)
	}

	fun guardian(root: Int, targetRoot: Int?) {
		if (boss != "voidgloom seraph" && boss != "inferno demonlord") return
		protectedRoots.add(root)
		if (targetRoot != null) protectedRoots.add(targetRoot)
	}

	fun demonlordSummon(root: Int) {
		if (boss == "inferno demonlord") protectedRoots.add(root)
	}

	fun standaloneRole(name: String): SlayerRole =
		if (boss == "packmaster soul" && SlayerNames.isWolfMinion(name)) SlayerRole.OTHER else SlayerNames.role(name)

	fun protects(root: Int): Boolean = root in protectedRoots
}
