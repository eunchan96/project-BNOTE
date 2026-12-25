package com.chan.bnote.ui.knowledge

import android.content.Intent
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.chan.bnote.MainActivity
import com.chan.bnote.R
import com.chan.bnote.ui.common.CardRows
import com.chan.bnote.data.knowledge.TimelineEvent
import com.chan.bnote.data.knowledge.TimelineRepository
import kotlinx.coroutines.launch

class TimelineListActivity : AppCompatActivity() {

	private lateinit var container: LinearLayout

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		setContentView(R.layout.activity_timeline_list)

		ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.timeline_list_root)) { v, insets ->
			val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
			insets
		}

		findViewById<TextView>(R.id.text_top_bar_title).text = "연대표"
		findViewById<ImageView>(R.id.btn_top_bar_back).setOnClickListener { finish() }

		container = findViewById(R.id.container_list)

		lifecycleScope.launch {
			val events = TimelineRepository.getAll(applicationContext)
			renderList(events)
		}
	}

	private fun renderList(events: List<TimelineEvent>) {
		container.removeAllViews()
		var currentEra: String? = null
		var card: LinearLayout? = null
		for (event in events) {
			// 이어지는 같은 시대의 사건을 한 카드로 묶는다.
			if (card == null || event.era != currentEra) {
				currentEra = event.era
				CardRows.addSectionTitle(container, event.era)
				card = CardRows.addCard(container)
			}
			CardRows.addRow(card, event.title, periodAndDescription(event)) {
				navigateToBible(event.keyBookId, event.keyChapter)
			}
		}
	}

	/** 시기(작고 흐리게) 아래에 설명. */
	private fun periodAndDescription(event: TimelineEvent): CharSequence =
		SpannableStringBuilder(event.period).apply {
			val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
			val hint = ContextCompat.getColor(this@TimelineListActivity, R.color.text_hint)
			setSpan(ForegroundColorSpan(hint), 0, length, flags)
			setSpan(RelativeSizeSpan(12f / 13f), 0, length, flags)
			append("\n").append(event.description)
		}

	private fun navigateToBible(bookId: Int, chapter: Int) {
		val intent = Intent(this, MainActivity::class.java).apply {
			putExtra(MainActivity.EXTRA_NAVIGATE_BOOK_ID, bookId)
			putExtra(MainActivity.EXTRA_NAVIGATE_CHAPTER, chapter)
			flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
		}
		startActivity(intent)
	}
}