package com.chan.bnote.ui.mypage.verseofyear

import com.chan.bnote.ui.common.EmptyStateView
import com.chan.bnote.ui.common.SkeletonGate
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.chan.bnote.R
import com.chan.bnote.data.AppSettings
import com.chan.bnote.data.BibleDatabase
import com.chan.bnote.data.mypage.verseofyear.VerseOfYear
import com.chan.bnote.data.mypage.verseofyear.VerseOfYearRef
import com.chan.bnote.ui.common.InsetDividerDecoration
import kotlinx.coroutines.launch
import java.util.Calendar

class VerseOfYearActivity : AppCompatActivity() {

	private val currentYear = Calendar.getInstance().get(Calendar.YEAR)
	private lateinit var recyclerView: RecyclerView
	private lateinit var emptyText: EmptyStateView

	private var skeletonGate: SkeletonGate? = null

	/** 처음 불러오는 동안만 스켈레톤을 쓴다(다시 불러올 때 목록을 비우면 오히려 깜빡인다). */
	private var listLoadedOnce = false

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		setContentView(R.layout.activity_verse_of_year)

		ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.verse_of_year_root)) { v, insets ->
			val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
			insets
		}

		findViewById<ImageView>(R.id.btn_top_bar_back).setOnClickListener { finish() }
		findViewById<TextView>(R.id.btn_add_entry).setOnClickListener {
			startActivity(VerseOfYearEditActivity.addIntent(this))
		}

		recyclerView = findViewById(R.id.recycler_verse_of_year)
		recyclerView.layoutManager = LinearLayoutManager(this)
		recyclerView.addItemDecoration(InsetDividerDecoration(this))
		emptyText = findViewById(R.id.text_empty)
		emptyText.setOnActionClick { findViewById<View>(R.id.btn_add_entry).performClick() }
		skeletonGate = SkeletonGate(findViewById(R.id.skeleton_verse_of_year))
	}

	override fun onResume() {
		super.onResume()
		loadEntries()
	}

	private fun loadEntries() {
		if (!listLoadedOnce) skeletonGate?.start()
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(applicationContext)
			// DAO가 이미 연도 내림차순(최신 연도 우선)으로 반환한다.
			val entries = db.verseOfYearDao().getAll()
			val rows = entries.map { entry ->
				VerseOfYearRow(entry, db.verseOfYearRefDao().getByYear(entry.year))
			}

			// 첫 결과가 오면 스켈레톤을 걷는다.
			listLoadedOnce = true
			skeletonGate?.stop()
			val isEmpty = rows.isEmpty()
			emptyText.visibility = if (isEmpty) View.VISIBLE else View.GONE
			recyclerView.visibility = if (isEmpty) View.GONE else View.VISIBLE
			recyclerView.adapter = VerseOfYearAdapter(
				rows = rows,
				currentYear = currentYear,
				fontSize = AppSettings.getListPreviewFontSize(this@VerseOfYearActivity),
				onOpen = { row ->
					startActivity(
						VerseOfYearDetailActivity.createIntent(
							this@VerseOfYearActivity,
							row.entry.year
						)
					)
				}
			)
		}
	}
}

private data class VerseOfYearRow(
	val entry: VerseOfYear,
	val refs: List<VerseOfYearRef>
)

private class VerseOfYearAdapter(
	private val rows: List<VerseOfYearRow>,
	private val currentYear: Int,
	private val fontSize: Int,
	private val onOpen: (VerseOfYearRow) -> Unit
) : RecyclerView.Adapter<VerseOfYearAdapter.ViewHolder>() {

	class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
		val year: TextView = view.findViewById(R.id.text_row_year)
		val ref: TextView = view.findViewById(R.id.text_row_ref)
		val verse: TextView = view.findViewById(R.id.text_row_verse)
	}

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
		val view = LayoutInflater.from(parent.context)
			.inflate(R.layout.item_verse_of_year_entry, parent, false)
		return ViewHolder(view)
	}

	override fun getItemCount(): Int = rows.size

	override fun onBindViewHolder(holder: ViewHolder, position: Int) {
		val row = rows[position]
		val entry = row.entry
		holder.year.text =
			if (entry.year == currentYear) "${entry.year}년 (올해)" else "${entry.year}년"
		holder.ref.text = row.refs.joinToString(", ") { it.toDisplayLabel() }
		holder.verse.text = row.refs.joinToString("\n") { it.verseText }
		holder.verse.textSize = fontSize.toFloat()
		holder.itemView.setOnClickListener { onOpen(row) }
	}
}