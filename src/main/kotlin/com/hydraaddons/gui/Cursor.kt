package com.hydraaddons.gui

fun cursorCoordinate(position: Double, windowSize: Int, targetSize: Int): Float =
	(position * targetSize / windowSize.coerceAtLeast(1)).toFloat()
