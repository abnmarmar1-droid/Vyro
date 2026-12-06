package com.metrolist.shared.crash

import kotlinx.serialization.json.Json
import java.io.File
import java.io.RandomAccessFile

/**
 * Private on-disk crash store. Every operation tolerates damaged, truncated or unreadable files:
 * recovery code must never fail because of the very data it is trying to show.
 */
class FileCrashStore(
    private val directory: File,
) : CrashStore {
    private val json = Json { ignoreUnknownKeys = true }

    override fun save(report: CrashReport) =
        locked {
            require(report.id.matches(ID_PATTERN))
            val destination = File(directory, "${report.id}.json")
            val temporary = File(directory, "${report.id}.tmp")
            try {
                temporary.outputStream().use { stream ->
                    stream.write(json.encodeToString(report.redacted()).toByteArray())
                    stream.fd.sync()
                }
                check(temporary.renameTo(destination)) { "Could not publish crash report" }
                runCatching { prune() }
                val marker = File(directory, "pending.tmp")
                marker.writeText(report.id)
                check(marker.renameTo(File(directory, "pending")))
            } finally {
                temporary.delete()
            }
            Unit
        }

    override fun list(): List<CrashReport> = runCatching { locked { reports() } }.getOrDefault(emptyList())

    /** Number of readable reports. Damaged files are not counted and never throw. */
    fun count(): Int = list().size

    /** Id of the report waiting to be shown, or null when none is pending or the marker/report is damaged. */
    fun pendingReportId(): String? =
        runCatching {
            locked {
                val marker = File(directory, "pending")
                if (!marker.isFile) return@locked null
                val id = marker.readText().trim()
                if (id.matches(ID_PATTERN) && reports().any { it.id == id }) {
                    id
                } else {
                    // Stale or damaged marker: drop it so it cannot block startup again.
                    marker.delete()
                    null
                }
            }
        }.getOrNull()

    fun acknowledge(id: String) {
        runCatching {
            locked {
                val marker = File(directory, "pending")
                if (marker.isFile && marker.readText().trim() == id) marker.delete()
            }
        }
    }

    override fun clear() =
        locked {
            directory
                .listFiles()
                .orEmpty()
                .filter { it.extension == "json" || it.extension == "tmp" || it.extension == "corrupt" || it.name == "pending" }
                .forEach { it.delete() }
        }

    private fun reports(): List<CrashReport> =
        directory
            .listFiles()
            .orEmpty()
            .filter { it.extension == "json" }
            .mapNotNull(::readReport)
            .sortedWith(compareByDescending<CrashReport> { it.timestamp }.thenByDescending { it.id })

    private fun readReport(file: File): CrashReport? =
        runCatching {
            if (file.length() !in 1..MAX_FILE_BYTES) return null
            json.decodeFromString<CrashReport>(file.readText()).redacted()
        }.getOrNull()

    /** Keeps the newest [MAX_REPORTS] readable reports and removes unreadable files and abandoned temp files. */
    private fun prune() {
        val files = directory.listFiles().orEmpty()
        reports().drop(MAX_REPORTS).forEach { File(directory, "${it.id}.json").delete() }
        val now = System.currentTimeMillis()
        files
            .filter { it.extension == "tmp" && it.name != "pending.tmp" && now - it.lastModified() > STALE_TEMP_MS }
            .forEach { it.delete() }
        files
            .filter { it.extension == "json" && readReport(it) == null }
            .forEach { it.delete() }
    }

    private fun <T> locked(block: () -> T): T =
        synchronized(lock) {
            check(directory.isDirectory || directory.mkdirs())
            RandomAccessFile(File(directory, ".lock"), "rw").use { file -> file.channel.lock().use { block() } }
        }

    private companion object {
        val lock = Any()
        val ID_PATTERN = Regex("[0-9]+-[0-9]+")
        const val MAX_REPORTS = 50
        const val MAX_FILE_BYTES = 2L * 1024 * 1024
        const val STALE_TEMP_MS = 24L * 60 * 60 * 1000
    }
}
