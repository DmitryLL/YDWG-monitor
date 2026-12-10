package com.example.myapplication

import com.example.myapplication.journal.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.TimeZone

class JournalFilesTest {
    @get:Rule val temporary = TemporaryFolder()
    private val zone = TimeZone.getTimeZone("UTC")
    private fun newFile() = JournalFiles.create(temporary.root, 0, zone)

    @Test fun fileNameIncludesConnectionDateAndTime() {
        assertEquals("Судовой журнал_1970-01-01_00-00-00-000.txt", newFile().name)
    }
    @Test fun reconnectionNeverOverwritesAnExistingFileEvenInTheSameMillisecond() {
        val first = newFile(); first.writeText("previous journal\n")
        val second = newFile()
        assertNotEquals(first.name, second.name)
        assertEquals("previous journal\n", first.readText())
        assertEquals(0, second.length())
    }
    @Test fun recordsAreFlushedToBothFilesWhileWriterIsOpen() {
        val file = newFile()
        val external = ByteArrayOutputStream()
        JournalFileWriter(file, external).use { writer ->
            writer.append("{\"speed\":5.4}")
            assertEquals("{\"speed\":5.4}\n", file.readText(Charsets.UTF_8))
            assertEquals(file.readText(), external.toString("UTF-8"))
            writer.append("{\"speed\":5.5}")
            assertEquals(2, file.readLines().size)
        }
    }
    @Test fun lostFolderPermissionKeepsEveryRecordInTheLocalJournal() {
        val file = newFile()
        var attempts = 0
        val failing = object : OutputStream() {
            override fun write(byte: Int) { attempts++; throw IOException("Permission revoked") }
        }
        JournalFileWriter(file, failing).use { writer ->
            writer.append("{\"row\":1}")
            assertEquals("Permission revoked", writer.destinationError)
            writer.append("{\"row\":2}")
            assertEquals(listOf("{\"row\":1}", "{\"row\":2}"), file.readLines())
            assertEquals(1, attempts)
        }
    }
    @Test fun boundedPreviewDoesNotTruncateTheExportSource() {
        val file = newFile()
        JournalFileWriter(file).use { writer -> (1..360).forEach { writer.append("{\"row\":$it}") } }
        val preview = JournalFiles.readTail(file, 200)
        assertEquals(360, preview.total)
        assertEquals(200, preview.lines.size)
        assertEquals("{\"row\":161}", preview.lines.first())
        assertEquals("{\"row\":360}", preview.lines.last())
        assertEquals(360, file.readLines().size)
    }
    @Test fun previousSessionIsReadableAfterOpeningAnotherOne() {
        val first = newFile()
        JournalFileWriter(first).use { it.append("{\"session\":1}") }
        val second = newFile()
        JournalFileWriter(second).use { it.append("{\"session\":2}") }
        assertEquals(listOf("{\"session\":1}"), JournalFiles.readTail(first).lines)
        assertEquals(listOf("{\"session\":2}"), JournalFiles.readTail(second).lines)
    }
    @Test fun closeIsIdempotentAndRejectsFurtherWrites() {
        val file = newFile(); val writer = JournalFileWriter(file)
        writer.append("{}")
        writer.close(); writer.close()
        try { writer.append("{}"); fail("Closed writer accepted data") } catch (_: IllegalStateException) {}
        assertEquals(listOf("{}"), file.readLines())
    }
    @Test fun multiLinePayloadCannotBreakJsonLines() {
        val file = newFile()
        JournalFileWriter(file).use { writer ->
            try { writer.append("{}\n{}"); fail("Accepted embedded newline") } catch (_: IllegalArgumentException) {}
        }
        assertEquals(0, file.length())
    }
}
