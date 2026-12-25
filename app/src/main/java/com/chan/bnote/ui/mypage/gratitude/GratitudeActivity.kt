package com.chan.bnote.ui.mypage.gratitude

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.chan.bnote.R
import com.chan.bnote.data.BibleDatabase
import com.chan.bnote.data.DateUtils
import com.chan.bnote.data.draft.DraftStore
import com.chan.bnote.data.mypage.gratitude.GratitudeNote
import com.chan.bnote.ui.common.DraftNotice
import com.chan.bnote.ui.common.HorizontalSwipeInterceptLayout
import com.chan.bnote.ui.common.SkeletonGate
import com.chan.bnote.ui.sermon.bycalendar.CalendarDayCell
import com.chan.bnote.ui.sermon.bycalendar.CalendarGridAdapter
import com.chan.bnote.ui.sermon.bycalendar.MonthYearPickerBottomSheet
import com.chan.bnote.ui.sermon.bycalendar.yearAndMonth0
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.util.Calendar

class GratitudeActivity : AppCompatActivity() {

	companion object {
		private const val EXTRA_INITIAL_DATE_MILLIS = "extra_initial_date_millis"

		/** 특정 날짜가 선택된 채로 열린다(예: 적용 상세 화면에서 감사 노트를 막 작성하고 돌아왔을 때
		 * 그 날짜를 바로 보여주기 위함). */
		fun intentForDate(
			context: android.content.Context,
			dateMillis: Long
		): android.content.Intent {
			return android.content.Intent(context, GratitudeActivity::class.java).apply {
				putExtra(EXTRA_INITIAL_DATE_MILLIS, dateMillis)
			}
		}
	}

	private lateinit var monthYearText: TextView
	private lateinit var gridRecycler: RecyclerView
	private var skeletonGate: SkeletonGate? = null

	/** 처음 불러오는 동안만 스켈레톤을 쓴다(날짜를 바꿀 때마다 목록을 비우면 오히려 깜빡인다). */
	private var listLoadedOnce = false

	private val addLauncher = registerForActivityResult(
		ActivityResultContracts.StartActivityForResult()
	) { result ->
		if (result.resultCode == Activity.RESULT_OK) {
			loadCalendarGrid()
			loadNotesForSelectedDate()
		}
	}

	private val editLauncher = registerForActivityResult(
		ActivityResultContracts.StartActivityForResult()
	) { result ->
		if (result.resultCode == Activity.RESULT_OK) {
			loadCalendarGrid()
			loadNotesForSelectedDate()
		}
	}

	/** 검색 화면에서 노트를 고치거나 지우고 돌아오면 달력 점과 목록을 다시 불러온다. */
	private val searchLauncher = registerForActivityResult(
		ActivityResultContracts.StartActivityForResult()
	) { result ->
		if (result.resultCode == Activity.RESULT_OK) {
			loadCalendarGrid()
			loadNotesForSelectedDate()
		}
	}

	private var currentYear: Int
	private var currentMonth0: Int
	private var selectedDate: Long

	init {
		val cal = Calendar.getInstance()
		currentYear = cal.get(Calendar.YEAR)
		currentMonth0 = cal.get(Calendar.MONTH)
		selectedDate = DateUtils.normalizeToDayStart(cal.timeInMillis)
	}

	override fun onResume() {
		super.onResume()
		refreshDraftNotice()
	}

	/** 저장하지 않고 나간 감사 노트(초안)를 "이어 쓰기 · 지우기" 줄로 알려 준다. */
	private fun refreshDraftNotice() {
		DraftNotice.render(
			this, findViewById(R.id.container_draft_notice), "gratitude:", "감사 노트",
			intentFor = { key -> AddGratitudeActivity.intentForDraft(this, key) },
			onChanged = { refreshDraftNotice() }
		)
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		setContentView(R.layout.activity_gratitude)

		ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.gratitude_root)) { v, insets ->
			val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
			insets
		}

		findViewById<ImageView>(R.id.btn_top_bar_back).setOnClickListener { finish() }
		findViewById<ImageView>(R.id.btn_gratitude_search).setOnClickListener {
			searchLauncher.launch(
				android.content.Intent(this, GratitudeSearchActivity::class.java)
			)
		}

		val initialDateMillis = intent.getLongExtra(EXTRA_INITIAL_DATE_MILLIS, -1L)
		if (initialDateMillis != -1L) {
			val cal = Calendar.getInstance().apply { timeInMillis = initialDateMillis }
			currentYear = cal.get(Calendar.YEAR)
			currentMonth0 = cal.get(Calendar.MONTH)
			selectedDate = DateUtils.normalizeToDayStart(initialDateMillis)
		}

		monthYearText = findViewById(R.id.text_month_year)
		gridRecycler = findViewById(R.id.recycler_calendar_grid)
		skeletonGate = SkeletonGate(findViewById(R.id.skeleton_gratitude_by_date))
		gridRecycler.layoutManager = GridLayoutManager(this, 7)

		monthYearText.setOnClickListener {
			val picker = MonthYearPickerBottomSheet(currentYear, currentMonth0)
			picker.onSelected = { year, month0 ->
				currentYear = year
				currentMonth0 = month0
				loadCalendarGrid()
			}
			picker.show(supportFragmentManager, "month_year_picker")
		}

		findViewById<View>(R.id.btn_month_prev).setOnClickListener { moveMonth(-1) }
		findViewById<TextView>(R.id.btn_calendar_today).setOnClickListener {
			val cal = Calendar.getInstance()
			currentYear = cal.get(Calendar.YEAR)
			currentMonth0 = cal.get(Calendar.MONTH)
			selectedDate = DateUtils.normalizeToDayStart(cal.timeInMillis)
			loadCalendarGrid()
			loadNotesForSelectedDate()
		}
		findViewById<View>(R.id.btn_month_next).setOnClickListener { moveMonth(1) }

		// 설교 캘린더처럼 달력을 좌우로 밀면 이전 · 다음 달, 아래 목록을 밀면 이전 · 다음 날짜로 이동한다.
		findViewById<HorizontalSwipeInterceptLayout>(R.id.swipe_intercept_calendar).apply {
			onSwipeRight = { moveMonth(-1) }
			onSwipeLeft = { moveMonth(1) }
		}
		findViewById<HorizontalSwipeInterceptLayout>(R.id.swipe_intercept_list).apply {
			onSwipeRight = { moveDay(-1) }
			onSwipeLeft = { moveDay(1) }
		}

		findViewById<TextView>(R.id.fab_add_gratitude).setOnClickListener {
			addLauncher.launch(
				AddGratitudeActivity.createIntent(
					this,
					initialDateMillis = selectedDate
				)
			)
		}

		loadCalendarGrid()
		loadNotesForSelectedDate()
	}

	/** 보고 있는 달을 [delta]만큼 옮긴다(선택한 날짜는 그대로). */
	private fun moveMonth(delta: Int) {
		val cal = Calendar.getInstance().apply {
			clear()
			set(currentYear, currentMonth0, 1)
			add(Calendar.MONTH, delta)
		}
		currentYear = cal.get(Calendar.YEAR)
		currentMonth0 = cal.get(Calendar.MONTH)
		loadCalendarGrid()
	}

	/** 선택한 날짜를 [delta]일만큼 옮기고, 그 날짜가 들어 있는 달을 보여준다. */
	private fun moveDay(delta: Int) {
		val cal = Calendar.getInstance().apply {
			timeInMillis = selectedDate
			add(Calendar.DAY_OF_MONTH, delta)
		}
		selectedDate = DateUtils.normalizeToDayStart(cal.timeInMillis)
		currentYear = cal.get(Calendar.YEAR)
		currentMonth0 = cal.get(Calendar.MONTH)
		loadCalendarGrid()
		loadNotesForSelectedDate()
	}

	private fun loadCalendarGrid() {
		monthYearText.text = DateUtils.formatYearMonth(currentYear, currentMonth0)

		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(applicationContext)
			val (startMillis, endMillis) = DateUtils.getMonthGridRangeMillis(
				currentYear,
				currentMonth0
			)
			val datesWithNotes =
				db.gratitudeNoteDao().getDatesInRange(startMillis, endMillis).toSet()

			val fallbackColorHex = String.format(
				"#%06X", 0xFFFFFF and androidx.core.content.ContextCompat.getColor(
					this@GratitudeActivity, R.color.brown_text
				)
			)
			val colorsByDate = datesWithNotes.associateWith { listOf(fallbackColorHex) }

			val cells = buildMonthCells(currentYear, currentMonth0, colorsByDate)
			gridRecycler.adapter = CalendarGridAdapter(cells, selectedDate) { cell ->
				selectedDate = cell.dateMillis
				if (!cell.isCurrentMonth) {
					// 앞뒤 달의 날짜를 누르면 그 달로 넘어가며 고른다.
					val (y, m) = cell.yearAndMonth0()
					currentYear = y
					currentMonth0 = m
				}
				loadCalendarGrid()
				loadNotesForSelectedDate()
			}
		}
	}

	private fun buildMonthCells(
		year: Int, month0: Int, colorsByDate: Map<Long, List<String>>
	): List<CalendarDayCell> {
		val cal = Calendar.getInstance()
		cal.set(year, month0, 1, 0, 0, 0)
		cal.set(Calendar.MILLISECOND, 0)

		val firstDayOfWeek = cal.get(Calendar.DAY_OF_WEEK) - 1
		val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
		val today = DateUtils.normalizeToDayStart(System.currentTimeMillis())

		val cells = mutableListOf<CalendarDayCell>()

		if (firstDayOfWeek > 0) {
			val prevCal = cal.clone() as Calendar
			prevCal.add(Calendar.MONTH, -1)
			val prevMonthDays = prevCal.getActualMaximum(Calendar.DAY_OF_MONTH)
			for (i in firstDayOfWeek - 1 downTo 0) {
				val dayNum = prevMonthDays - i
				val dateCal = prevCal.clone() as Calendar
				dateCal.set(Calendar.DAY_OF_MONTH, dayNum)
				val millis = DateUtils.normalizeToDayStart(dateCal.timeInMillis)
				cells.add(
					CalendarDayCell(
						millis,
						dayNum,
						false,
						millis == today,
						colorsByDate[millis].orEmpty()
					)
				)
			}
		}

		for (day in 1..daysInMonth) {
			val dateCal = cal.clone() as Calendar
			dateCal.set(Calendar.DAY_OF_MONTH, day)
			val millis = DateUtils.normalizeToDayStart(dateCal.timeInMillis)
			cells.add(
				CalendarDayCell(
					millis,
					day,
					true,
					millis == today,
					colorsByDate[millis].orEmpty()
				)
			)
		}

		val remainder = cells.size % 7
		if (remainder != 0) {
			val nextCal = cal.clone() as Calendar
			nextCal.add(Calendar.MONTH, 1)
			for (day in 1..(7 - remainder)) {
				val dateCal = nextCal.clone() as Calendar
				dateCal.set(Calendar.DAY_OF_MONTH, day)
				val millis = DateUtils.normalizeToDayStart(dateCal.timeInMillis)
				cells.add(
					CalendarDayCell(
						millis,
						day,
						false,
						millis == today,
						colorsByDate[millis].orEmpty()
					)
				)
			}
		}

		return cells
	}

	/** 목록의 노트를 길게 누르면 삭제를 묻는다. */
	private fun confirmDelete(note: GratitudeNote) {
		MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_BNOTE_Dialog)
			.setTitle("감사 노트 삭제")
			.setMessage("이 감사 노트를 삭제할까요?")
			.setPositiveButton("삭제") { _, _ ->
				lifecycleScope.launch {
					val db = BibleDatabase.getInstance(applicationContext)
					db.gratitudeEntryDao().deleteByNote(note.id)
					db.gratitudeNoteDao().delete(note)
					// 고치다 만 초안이 남아 있으면 지운 노트를 "이어 쓰기"로 띄우게 되므로 함께 지운다.
					DraftStore.delete(applicationContext, "gratitude:${note.id}")
					loadCalendarGrid()
					loadNotesForSelectedDate()
					refreshDraftNotice()
				}
			}
			.setNegativeButton("취소", null)
			.show()
	}

	private fun loadNotesForSelectedDate() {
		if (!listLoadedOnce) skeletonGate?.start()
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(applicationContext)
			val notes = db.gratitudeNoteDao().getByDate(selectedDate)
			renderList(notes)
		}
	}

	private fun renderList(notes: List<GratitudeNote>) {
		// 첫 결과가 오면 스켈레톤을 걷는다(이후 날짜를 바꿀 때는 기존 목록을 그대로 두고 바꾼다).
		listLoadedOnce = true
		skeletonGate?.stop()
		val recyclerView = findViewById<RecyclerView>(R.id.recycler_gratitude_by_date)
		val emptyText = findViewById<TextView>(R.id.text_empty_gratitude_calendar)

		if (notes.isEmpty()) {
			emptyText.visibility = View.VISIBLE
			recyclerView.visibility = View.GONE
			return
		}

		emptyText.visibility = View.GONE
		recyclerView.visibility = View.VISIBLE
		recyclerView.layoutManager = LinearLayoutManager(this)

		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(applicationContext)
			val rows = GratitudeRowBuilder.build(applicationContext, db, notes)
			recyclerView.adapter = GratitudeRowAdapter(rows, onLongClick = ::confirmDelete) { note ->
				editLauncher.launch(
					AddGratitudeActivity.editIntent(
						this@GratitudeActivity,
						note.id
					)
				)
			}
		}
	}
}