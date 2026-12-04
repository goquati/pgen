package de.quati.pgen.plugin.intern.service

import de.quati.pgen.plugin.intern.service.DirectorySyncService.FileSyncType
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.absolute
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText
import kotlin.io.path.relativeToOrNull
import kotlin.io.path.walk
import kotlin.io.path.writeText

/**
 * Where generated files go, by their path relative to an output directory. [DirectorySyncService] itself is kept free
 * of `java.nio`, so that the generator also runs without a file system (e.g. compiled to JavaScript for the browser
 * playground).
 */
internal interface OutputSink {
    fun write(relativePath: String, content: String): FileSyncType

    /** Deletes every file this sink didn't write; returns their paths relative to the output directory. */
    fun deleteUnwritten(): Set<String>
}

internal class FileSystemOutputSink(outDir: Path) : OutputSink {
    private val outDir = outDir.absolute()
    private val written = mutableSetOf<Path>()

    override fun write(relativePath: String, content: String): FileSyncType {
        val path = outDir.resolve(relativePath).absolute()
        if (path.relativeToOrNull(outDir) == null) error("path '$path' is not in output directory '$outDir'")
        written.add(path)
        return if (path.exists()) {
            if (path.readText() == content) {
                FileSyncType.UNCHANGED
            } else {
                path.writeText(content)
                FileSyncType.UPDATED
            }
        } else {
            path.parent.createDirectories()
            path.writeText(content)
            FileSyncType.CREATED
        }
    }

    override fun deleteUnwritten(): Set<String> {
        if (!outDir.exists()) return emptySet()
        @OptIn(ExperimentalPathApi::class)
        val stale = outDir.walk().map { it.absolute() }.filter { it.isRegularFile() && it !in written }.toList()
        stale.forEach { it.deleteExisting() }
        return stale.map { it.relativeToOrNull(outDir).toString() }.toSet()
    }
}

/** Keeps the generated files in memory, keyed by [prefix] and their relative path. */
internal class InMemoryOutputSink(private val prefix: String = "") : OutputSink {
    val files: MutableMap<String, String> = linkedMapOf()

    override fun write(relativePath: String, content: String): FileSyncType {
        val previous = files.put(prefix + relativePath, content)
        return when (previous) {
            null -> FileSyncType.CREATED
            content -> FileSyncType.UNCHANGED
            else -> FileSyncType.UPDATED
        }
    }

    override fun deleteUnwritten(): Set<String> = emptySet()
}
