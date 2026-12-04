package de.quati.pgen.plugin.intern.service

import com.squareup.kotlinpoet.FileSpec
import org.slf4j.Logger


internal open class DirectorySyncService(
    private val sink: OutputSink,
    private val name: String,
    private val logger: Logger,
) {
    private var filesCreated = mutableSetOf<String>()
    private var filesUpdated = mutableSetOf<String>()
    private var filesUnchanged = mutableSetOf<String>()
    private var filesDeleted = mutableSetOf<String>()

    fun sync(relativePath: String, content: String) {
        when (sink.write(relativePath = relativePath, content = content)) {
            FileSyncType.UNCHANGED -> filesUnchanged.add(relativePath)
            FileSyncType.UPDATED -> filesUpdated.add(relativePath)
            FileSyncType.CREATED -> filesCreated.add(relativePath)
        }
    }

    fun sync(
        relativePath: String,
        content: FileSpec,
    ) = sync(relativePath = relativePath, content = content.toString())

    private fun cleanup() {
        filesDeleted += sink.deleteUnwritten()

        fun Set<*>.printSize() = size.toString().padStart(3)
        logger.info("package '$name' synced:")
        logger.info("   #files unchanged = ${filesUnchanged.printSize()}")
        logger.info("   #files created   = ${filesCreated.printSize()}")
        logger.info("   #files updated   = ${filesUpdated.printSize()}")
        logger.info("   #files deleted   = ${filesDeleted.printSize()}")
        logger.info("")
    }

    enum class FileSyncType {
        UNCHANGED, UPDATED, CREATED
    }

    fun <T> useWith(block: DirectorySyncService.() -> T): T {
        val result = block(this)
        cleanup()
        return result
    }

    fun <T> use(block: (DirectorySyncService) -> T): T {
        val result = block(this)
        cleanup()
        return result
    }
}
