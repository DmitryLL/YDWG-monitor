package com.example.myapplication.journal

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream

data class JournalInfo(val id: String, val name: String)

data class JournalState(
    val sessions: List<JournalInfo> = emptyList(),
    val selectedId: String? = null, val activeId: String? = null,
    val lines: List<String> = emptyList(), val totalLines: Int = 0,
    val folderLabel: String = "Копия в приложении — выберите папку для файлов",
    val selectedDestination: String? = null,
    val storageError: String? = null,
    val loading: Boolean = true
)

/** IO never runs on the UI thread. Session writers belong to their own connection coroutine. */
object JournalRepository {
    private const val TREE = "journal_folder_uri"
    private const val LABEL = "journal_folder_label"
    private val mutex = Mutex()
    private val _state = MutableStateFlow(JournalState())
    val state = _state.asStateFlow()
    private var initialized = false
    private fun directory(context: Context) = File(context.filesDir, "ship_journals")
    private fun preferences(context: Context) = context.getSharedPreferences("ydwg_settings", Context.MODE_PRIVATE)

    suspend fun initialize(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock { initializeLocked(context.applicationContext) }
    }

    private fun initializeLocked(context: Context) {
        if (initialized) return
        val folder = directory(context)
        check(folder.isDirectory || folder.mkdirs()) { "Не удалось открыть судовой журнал" }
        val files = listFiles(context)
        val selected = files.firstOrNull()?.id
        val preview = selected?.let { JournalFiles.readTail(File(folder, it)) }
        val prefs = preferences(context)
        _state.value = JournalState(sessions = files, selectedId = selected,
            lines = preview?.lines.orEmpty(), totalLines = preview?.total ?: 0,
            folderLabel = prefs.getString(LABEL, null) ?: "Копия в приложении — выберите папку для файлов",
            selectedDestination = selected?.let { prefs.getString("journal_destination_$it", null) }, loading = false)
        initialized = true
    }

    private fun listFiles(context: Context): List<JournalInfo> = directory(context).listFiles().orEmpty()
        .filter { it.isFile && it.name.startsWith("Судовой журнал_") && it.extension == "txt" }
        .sortedByDescending { it.name }.map { JournalInfo(it.name, it.name) }

    suspend fun chooseFolder(context: Context, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            mutex.withLock {
                val app = context.applicationContext
                initializeLocked(app)
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                app.contentResolver.takePersistableUriPermission(uri, flags)
                val document = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
                val info = app.contentResolver.query(document, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_FLAGS), null, null, null)?.use { cursor ->
                    if (!cursor.moveToFirst()) throw IOException("Не удалось открыть выбранную папку")
                    cursor.getString(0) to cursor.getInt(1)
                } ?: throw IOException("Выбранная папка недоступна")
                if (info.second and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE == 0)
                    throw IOException("В выбранной папке нельзя создавать файлы")
                val label = info.first ?: "Выбранная папка"
                preferences(app).edit().putString(TREE, uri.toString()).putString(LABEL, label).apply()
                _state.value = _state.value.copy(folderLabel = label)
            }
        }
    }

    suspend fun start(context: Context, connectedAt: Long): JournalFileWriter = withContext(Dispatchers.IO) {
        mutex.withLock {
            val app = context.applicationContext
            initializeLocked(app)
            val file = JournalFiles.create(directory(app), connectedAt)
            var output: OutputStream? = null
            var destinationUri: Uri? = null
            var error: String? = null
            val prefs = preferences(app)
            prefs.getString(TREE, null)?.let { raw ->
                try {
                    val tree = Uri.parse(raw)
                    val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                    destinationUri = DocumentsContract.createDocument(app.contentResolver, parent, "text/plain", file.name)
                        ?: throw IOException("Не удалось создать файл в выбранной папке")
                    output = app.contentResolver.openOutputStream(destinationUri!!, "w")
                        ?: throw IOException("Не удалось открыть файл для записи")
                    prefs.edit().putString("journal_destination_${file.name}", destinationUri.toString()).apply()
                } catch (e: Exception) {
                    runCatching { output?.close() }; output = null
                    error = "Не удалось записать в выбранную папку. Журнал сохраняется в приложении: ${e.message.orEmpty()}"
                }
            }
            val writer = try { JournalFileWriter(file, output) } catch (e: Exception) {
                runCatching { output?.close() }
                throw e
            }
            _state.value = _state.value.copy(sessions = listFiles(app), selectedId = file.name,
                activeId = file.name, lines = emptyList(), totalLines = 0,
                selectedDestination = destinationUri?.toString(), storageError = error, loading = false)
            writer
        }
    }

    suspend fun append(writer: JournalFileWriter, entry: JournalEntry) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val json = entry.toJson()
            try {
                writer.append(json)
                val state = _state.value
                val selected = state.selectedId == writer.file.name
                _state.value = state.copy(
                    lines = if (selected) (state.lines + json).takeLast(200) else state.lines,
                    totalLines = if (selected) state.totalLines + 1 else state.totalLines,
                    storageError = writer.destinationError?.let {
                        "Папка недоступна. Журнал сохраняется в приложении: $it"
                    } ?: state.storageError)
            } catch (e: Exception) {
                _state.value = _state.value.copy(storageError = "Ошибка записи журнала: ${e.message.orEmpty()}")
            }
        }
    }

    suspend fun finish(writer: JournalFileWriter) = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching { writer.close() }.onFailure {
                _state.value = _state.value.copy(storageError = "Не удалось закрыть журнал: ${it.message.orEmpty()}")
            }
            if (_state.value.activeId == writer.file.name) _state.value = _state.value.copy(activeId = null)
        }
    }

    suspend fun select(context: Context, id: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            mutex.withLock {
                initializeLocked(context.applicationContext)
                val file = findFile(context, id)
                val preview = JournalFiles.readTail(file)
                _state.value = _state.value.copy(selectedId = id, lines = preview.lines, totalLines = preview.total,
                    selectedDestination = preferences(context).getString("journal_destination_$id", null))
            }
        }
    }

    suspend fun export(context: Context, id: String, destination: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            mutex.withLock {
                val file = findFile(context, id)
                context.contentResolver.openOutputStream(destination, "wt")?.use { output ->
                    file.inputStream().use { it.copyTo(output) }
                    output.flush()
                } ?: throw IOException("Не удалось открыть файл для сохранения")
            }
        }
    }

    suspend fun reportError(message: String) = mutex.withLock {
        _state.value = _state.value.copy(storageError = message, loading = false)
    }

    private fun findFile(context: Context, id: String): File {
        require(_state.value.sessions.any { it.id == id }) { "Журнал не найден" }
        val file = File(directory(context), id)
        require(file.parentFile?.canonicalFile == directory(context).canonicalFile && file.isFile) { "Журнал не найден" }
        return file
    }
}
