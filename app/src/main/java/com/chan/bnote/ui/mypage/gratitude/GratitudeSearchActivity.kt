package com.chan.bnote.ui.mypage.gratitude

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.chan.bnote.R
import com.chan.bnote.data.AppSettings
import com.chan.bnote.data.BibleDatabase
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 감사 노트 검색: 감사 항목("✓ ____")에 적은 글로 찾는다. 설교 검색 화면과 같은 모양. */
class GratitudeSearchActivity : AppCompatActivity() {

	private lateinit var editSearch: EditText
	private lateinit var recyclerView: RecyclerView
	private lateinit var emptyText: TextView
	private lateinit var historyContainer: View
	private lateinit var historyItemsContainer: LinearLayout
	private var searchJob: Job? = null

	/** 결과에서 노트를 열어 고치거나 지우고 돌아오면 결과를 다시 불러온다. */
	private val editLauncher = registerForActivityResult(
		ActivityResultContracts.StartActivityForResult()
	) { result ->
		if (result.resultCode == Activity.RESULT_OK) {
			setResult(Activity.RESULT_OK)
			onQueryChanged(editSearch.text.toString(), debounce = false)
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		setContentView(R.layout.activity_gratitude_search)

		ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.gratitude_search_root)) { v, insets ->
			val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
			v.setPadding(
				systemBars.left,
				systemBars.top,
				systemBars.right,
				maxOf(systemBars.bottom, ime.bottom)
			)
			insets
		}

		findViewById<TextView>(R.id.text_top_bar_title).text = "감사 노트 검색"
		findViewById<ImageView>(R.id.btn_top_bar_back).setOnClickListener { finish() }

		editSearch = findViewById(R.id.edit_gratitude_search)
		recyclerView = findViewById(R.id.recycler_gratitude_search_results)
		emptyText = findViewById(R.id.text_gratitude_search_empty)
		historyContainer = findViewById(R.id.container_gratitude_search_history)
		historyItemsContainer = findViewById(R.id.container_gratitude_search_history_items)
		recyclerView.layoutManager = LinearLayoutManager(this)

		findViewById<TextView>(R.id.btn_clear_gratitude_search_history).setOnClickListener {
			com.google.android.material.dialog.MaterialAlertDialogBuilder(
				this, R.style.ThemeOverlay_BNOTE_Dialog
			)
				.setTitle("최근 검색어 전체 삭제")
				.setMessage("최근 검색어를 전부 지울까요?")
				.setPositiveButton("삭제") { _, _ ->
					AppSettings.clearGratitudeSearchHistory(this)
					showSearchHistory()
				}
				.setNegativeButton("취소", null)
				.show()
		}

		editSearch.addTextChangedListener(object : TextWatcher {
			override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
			override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
			override fun afterTextChanged(s: Editable?) {
				onQueryChanged(s?.toString().orEmpty())
			}
		})
		editSearch.setOnEditorActionListener { _, actionId, _ ->
			if (actionId == EditorInfo.IME_ACTION_SEARCH) {
				commitSearchHistory(editSearch.text.toString())
				true
			} else {
				false
			}
		}

		showSearchHistory()

		editSearch.requestFocus()
		editSearch.postDelayed({
			val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
			imm.showSoftInput(editSearch, InputMethodManager.SHOW_IMPLICIT)
		}, 150)
	}

	private fun onQueryChanged(keyword: String, debounce: Boolean = true) {
		searchJob?.cancel()

		if (keyword.isBlank()) {
			showSearchHistory()
			return
		}

		historyContainer.visibility = View.GONE

		searchJob = lifecycleScope.launch {
			if (debounce) delay(300)
			val db = BibleDatabase.getInstance(applicationContext)
			val trimmedKeyword = keyword.trim()
			val notes = db.gratitudeNoteDao().search(trimmedKeyword)

			if (notes.isEmpty()) {
				emptyText.text = "검색 결과가 없어요"
				emptyText.visibility = View.VISIBLE
				recyclerView.visibility = View.GONE
				return@launch
			}

			val rows = GratitudeRowBuilder.build(applicationContext, db, notes, trimmedKeyword)

			if (rows.isEmpty()) {
				emptyText.text = "검색 결과가 없어요"
				emptyText.visibility = View.VISIBLE
				recyclerView.visibility = View.GONE
				return@launch
			}

			emptyText.visibility = View.GONE
			recyclerView.visibility = View.VISIBLE
			recyclerView.adapter = GratitudeRowAdapter(rows) { note ->
				// 실제로 결과를 골라 열었을 때만 "완료된 검색"으로 보고 기록한다.
				commitSearchHistory(trimmedKeyword)
				editLauncher.launch(AddGratitudeActivity.editIntent(this@GratitudeSearchActivity, note.id))
			}
		}
	}

	/** 키보드의 "검색" 버튼을 눌렀거나, 검색 결과를 골랐을 때만 최근 검색어에 기록한다. */
	private fun commitSearchHistory(keyword: String) {
		val trimmed = keyword.trim()
		if (trimmed.isEmpty()) return
		AppSettings.addGratitudeSearchHistory(this, trimmed)
	}

	/** 검색 전 상태: 결과/안내 문구는 숨기고, 검색 기록이 있으면 보여준다. */
	private fun showSearchHistory() {
		searchJob?.cancel()
		recyclerView.visibility = View.GONE

		val history = AppSettings.getGratitudeSearchHistory(this)
		if (history.isEmpty()) {
			emptyText.text = "검색어를 입력해주세요"
			emptyText.visibility = View.VISIBLE
			historyContainer.visibility = View.GONE
			return
		}

		emptyText.visibility = View.GONE
		historyContainer.visibility = View.VISIBLE
		renderSearchHistory(history)
	}

	private fun renderSearchHistory(history: List<String>) {
		historyItemsContainer.removeAllViews()
		for (keyword in history) {
			val row = LayoutInflater.from(this)
				.inflate(R.layout.item_search_history_row, historyItemsContainer, false)
			row.findViewById<TextView>(R.id.text_history_keyword).text = keyword
			row.setOnClickListener {
				editSearch.setText(keyword)
				editSearch.setSelection(keyword.length)
			}
			row.findViewById<ImageView>(R.id.btn_remove_history).setOnClickListener {
				AppSettings.removeGratitudeSearchHistory(this, keyword)
				showSearchHistory()
			}
			historyItemsContainer.addView(row)
		}
	}
}
