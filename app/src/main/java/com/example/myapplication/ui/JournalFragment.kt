package com.example.myapplication.ui

import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication.R
import com.example.myapplication.journal.JournalState
import kotlinx.coroutines.launch

class JournalFragment : Fragment(R.layout.fragment_journal) {
    private lateinit var model: MainViewModel
    private var pendingExport: String? = null
    private var shownIds = emptyList<String>()
    private var shownLines = emptyList<String>()
    private val savePicker = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val id = pendingExport
        pendingExport = null
        if (uri != null && id != null) {
            val viewModel = ViewModelProvider(requireActivity())[MainViewModel::class.java]
            viewModel.exportJournal(id, uri) { result ->
                context?.let { ctx -> Toast.makeText(ctx,
                    if (result.isSuccess) "Журнал сохранён" else "Ошибка сохранения: ${result.exceptionOrNull()?.message.orEmpty()}",
                    Toast.LENGTH_LONG).show() }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        model = ViewModelProvider(requireActivity())[MainViewModel::class.java]
        pendingExport = savedInstanceState?.getString("pending_journal_export")
        shownIds = emptyList(); shownLines = emptyList()
        view.findViewById<Button>(R.id.btnJournalSave).setOnClickListener {
            val id = model.journalState.value.selectedId ?: return@setOnClickListener
            pendingExport = id
            savePicker.launch(id)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.journalState.collect { show(view, it) }
            }
        }
    }

    private fun show(view: View, state: JournalState) {
        val spinner = view.findViewById<Spinner>(R.id.journalSessions)
        val ids = state.sessions.map { it.id }
        if (ids != shownIds) {
            spinner.onItemSelectedListener = null
            spinner.adapter = object : ArrayAdapter<String>(requireContext(), android.R.layout.simple_spinner_item,
                state.sessions.map { it.name }) {
                override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View =
                    style(super.getView(position, convertView, parent))
                override fun getDropDownView(position: Int, convertView: View?, parent: android.view.ViewGroup): View =
                    style(super.getDropDownView(position, convertView, parent))
                private fun style(view: View): View = view.apply {
                    (this as? TextView)?.let {
                        it.textSize = 11f
                        it.typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
                        it.setTextColor(ContextCompat.getColor(context, R.color.instrument_text))
                        it.setBackgroundColor(android.graphics.Color.BLACK)
                        it.minHeight = (48 * resources.displayMetrics.density).toInt()
                        it.maxLines = 2
                    }
                }
            }.apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            shownIds = ids
        }
        val selected = ids.indexOf(state.selectedId)
        if (selected >= 0 && spinner.selectedItemPosition != selected) spinner.setSelection(selected, false)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, v: View?, position: Int, id: Long) {
                val selectedId = shownIds.getOrNull(position) ?: return
                if (selectedId != model.journalState.value.selectedId) model.selectJournal(selectedId)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        view.findViewById<TextView>(R.id.journalStatus).text = when {
            state.loading -> "Открываем журналы…"
            state.selectedId == null -> "Журнал появится после подключения к шлюзу."
            state.selectedId == state.activeId -> "● Запись каждые 10 секунд · строк: ${state.totalLines}"
            else -> "Запись завершена · строк: ${state.totalLines}"
        }
        view.findViewById<TextView>(R.id.journalLocation).text =
            if (state.selectedDestination == null) "Копия в приложении. Для выгрузки нажмите «СОХРАНИТЬ»."
            else "Файл в выбранной папке и копия в приложении."
        view.findViewById<TextView>(R.id.journalError).apply {
            text = state.storageError.orEmpty()
            visibility = if (state.storageError == null) View.GONE else View.VISIBLE
        }
        view.findViewById<Button>(R.id.btnJournalSave).isEnabled = state.selectedId != null
        view.findViewById<TextView>(R.id.journalPreviewNotice).text =
            if (state.totalLines > state.lines.size) "Показаны последние ${state.lines.size} строк. Сохраняется полный журнал."
            else "Каждая строка — JSON. Скорости — узлы, глубина — метры, углы — градусы."
        if (shownLines != state.lines) {
            val scroll = view.findViewById<ScrollView>(R.id.journalScroll)
            val child = scroll.getChildAt(0)
            val wasAtBottom = child == null || child.height - scroll.height - scroll.scrollY < 32
            view.findViewById<TextView>(R.id.journalText).text = state.lines.joinToString("\n")
            shownLines = state.lines
            if (wasAtBottom) scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("pending_journal_export", pendingExport)
    }
}
