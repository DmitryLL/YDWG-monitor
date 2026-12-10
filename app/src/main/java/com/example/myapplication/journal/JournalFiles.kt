package com.example.myapplication.journal

import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Local files are the durable source for history and export, independent of folder permissions. */
object JournalFiles {
    fun create(directory: File, startedAt: Long, zone: TimeZone = TimeZone.getDefault()): File {
        check(directory.isDirectory || directory.mkdirs()) { "Не удалось создать папку журнала" }
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss-SSS", Locale.US).apply { timeZone = zone }
            .format(Date(startedAt))
        val stem = "Судовой журнал_$stamp"
        var suffix = 0
        while (true) {
            val name = stem + (if (suffix == 0) "" else "_$suffix") + ".txt"
            val file = File(directory, name)
            if (file.createNewFile()) return file
            suffix++
        }
    }

    fun readTail(file: File, limit: Int = 200): JournalPreview {
        require(limit > 0)
        val tail = ArrayDeque<String>(limit)
        var count = 0
        file.bufferedReader(Charsets.UTF_8).useLines { lines -> lines.forEach { line ->
            if (line.isNotBlank()) {
                count++
                if (tail.size == limit) tail.removeFirst()
                tail.addLast(line)
            }
        } }
        return JournalPreview(count, tail.toList())
    }
}

data class JournalPreview(val total: Int, val lines: List<String>)

/** All calls are serialized by the repository. A missing remote folder never discards local data. */
class JournalFileWriter(val file: File, private var destination: OutputStream? = null) : AutoCloseable {
    private val local = RandomAccessFile(file, "rw").apply { seek(length()) }
    var destinationError: String? = null
        private set
    private var closed = false

    fun append(json: String) {
        check(!closed)
        require(!json.contains('\n') && !json.contains('\r'))
        val bytes = (json + "\n").toByteArray(Charsets.UTF_8)
        val position = local.length()
        try {
            local.seek(position)
            local.write(bytes)
            local.fd.sync()
        } catch (e: Exception) {
            // Roll back a partially written line before reporting an error.
            runCatching { local.setLength(position) }
            throw e
        }
        destination?.let { output ->
            try { output.write(bytes); output.flush() }
            catch (e: Exception) {
                destinationError = e.message ?: "Папка журнала недоступна"
                runCatching { output.close() }
                destination = null
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { destination?.close() }
        destination = null
        local.close()
    }
}
