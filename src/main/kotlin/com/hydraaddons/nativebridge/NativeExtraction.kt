package com.hydraaddons.nativebridge

import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE

class NativeExtraction private constructor(
	val directory: Path,
	private val channel: FileChannel,
	private val lease: FileLock,
) : AutoCloseable {
	override fun close() {
		try { lease.release() } finally { channel.close() }
	}

	companion object {
		private val logger = LoggerFactory.getLogger("hydraaddons")
		private const val PREFIX = "hydraaddons-native-"
		private const val LEASE = ".hydra-lease"
		private val MAGIC = "hydraaddons-native-v1".toByteArray(Charsets.US_ASCII)
		private val LIBRARIES = setOf("hydraaddons_native.dll", "libhydraaddons_native.so", "libhydraaddons_native.dylib")
		private val FONTS = setOf("Inter-Regular.ttf", "Inter-SemiBold.ttf")

		fun create(temp: Path = Path.of(System.getProperty("java.io.tmpdir"))): NativeExtraction {
			val directory = Files.createTempDirectory(temp, PREFIX)
			directory.toFile().deleteOnExit()
			var marker: Path? = null
			var channel: FileChannel? = null
			try {
				marker = Files.createFile(directory.resolve(LEASE))
				channel = FileChannel.open(marker, READ, WRITE, NOFOLLOW_LINKS)
				val lock = channel.lock()
				channel.write(ByteBuffer.wrap(MAGIC))
				val extraction = NativeExtraction(directory, channel, lock)
				cleanStale(temp, directory)
				return extraction
			} catch (error: Exception) {
				try { channel?.close() } catch (cleanup: IOException) { error.addSuppressed(cleanup) }
				try { marker?.let { Files.deleteIfExists(it) } } catch (cleanup: IOException) { error.addSuppressed(cleanup) }
				try { Files.deleteIfExists(directory) } catch (cleanup: IOException) { error.addSuppressed(cleanup) }
				throw error
			}
		}

		internal fun cleanStale(temp: Path, current: Path? = null) {
			try {
				Files.newDirectoryStream(temp, "$PREFIX*").use { candidates ->
					for (directory in candidates) {
						if (directory == current || !Files.isDirectory(directory, NOFOLLOW_LINKS)) continue
						cleanSafely(directory)
					}
				}
			} catch (error: IOException) {
				logger.debug("Cannot scan HydraAddons native extractions", error)
			} catch (error: DirectoryIteratorException) {
				logger.debug("Cannot scan HydraAddons native extractions", error)
			}
		}

		private fun cleanSafely(directory: Path) {
			try {
				clean(directory)
			} catch (error: IOException) {
				logger.debug("Cannot remove stale HydraAddons native extraction", error)
			} catch (error: DirectoryIteratorException) {
				logger.debug("Cannot inspect stale HydraAddons native extraction", error)
			}
		}

		private fun clean(directory: Path) {
			val marker = directory.resolve(LEASE)
			if (!Files.isRegularFile(marker, NOFOLLOW_LINKS)) return
			FileChannel.open(marker, READ, WRITE, NOFOLLOW_LINKS).use { channel ->
				val lock = try { channel.tryLock() } catch (_: OverlappingFileLockException) { null } ?: return
				lock.use {
					val signature = ByteBuffer.allocate(MAGIC.size + 1)
					channel.read(signature)
					if (signature.position() != MAGIC.size || !signature.array().copyOf(MAGIC.size).contentEquals(MAGIC)) return
					val files = payloadFiles(directory) ?: return
					for (file in files) Files.deleteIfExists(file)
					Files.deleteIfExists(directory.resolve("fonts"))
				}
			}
			Files.deleteIfExists(marker)
			Files.deleteIfExists(directory)
		}

		private fun payloadFiles(directory: Path): List<Path>? {
			val files = mutableListOf<Path>()
			Files.newDirectoryStream(directory).use { children ->
				for (child in children) when (val name = child.fileName.toString()) {
					LEASE -> Unit
					"fonts" -> {
						if (!Files.isDirectory(child, NOFOLLOW_LINKS)) return null
						Files.newDirectoryStream(child).use { fonts ->
							for (font in fonts) {
								if (font.fileName.toString() !in FONTS || !Files.isRegularFile(font, NOFOLLOW_LINKS)) return null
								files.add(font)
							}
						}
					}
					else -> {
						if (name !in LIBRARIES || !Files.isRegularFile(child, NOFOLLOW_LINKS)) return null
						files.add(child)
					}
				}
			}
			return files
		}
	}
}
