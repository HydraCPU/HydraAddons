package com.hydraaddons.slayer

class SlayerMechanics(private val boss: String) {
	private val protectedRoots = mutableSetOf<Int>()

	fun wolf(root: Int, baby: Boolean) {
		if (boss == "packmaster soul" || (boss == "sven packmaster" && baby)) protectedRoots.add(root)
	}

	fun guardian(root: Int, targetRoot: Int?) {
		if (boss != "voidgloom seraph" && boss != "inferno demonlord") return
		protectedRoots.add(root)
		if (targetRoot != null) protectedRoots.add(targetRoot)
	}

	fun demonlordSummon(root: Int) {
		if (boss == "inferno demonlord") protectedRoots.add(root)
	}

	fun protects(root: Int): Boolean = root in protectedRoots
}
